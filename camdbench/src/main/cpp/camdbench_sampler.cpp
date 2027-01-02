// Root CPU and memory sampler for the HU load A/B benchmark. Started by mb_daemon through run.sh.
//
// Usage: camdbench_sampler <raw> <ctl> <nonce> <max_sec> <interval_ms>
//
// Writes text records, one per line (see BenchAccumulator on the app side):
//   K <clk_tck>                  header
//   N <cpus>                     header
//   ZT <zone> <type>             header, thermal zone names
//   MT <kb> <swap_kb>            header, MemTotal and SwapTotal
//   GX <khz>                     header, GPU clock ceiling
//   GN <busy> <clock> <ceiling>  header, kgsl node paths or "-" when the file cannot be read
//   T <uptime_ms> <wall_ms>      sample start
//   C <total_ticks> <idle_ticks> aggregate /proc/stat (idle includes iowait)
//   CC <cpu> <total> <idle>      the same for one core
//   F <cpu> <khz>                scaling_cur_freq
//   Z <zone> <millideg>          thermal zone temperature
//   M <kb> <swap_kb>             MemAvailable, swap in use
//   P <pid> <ticks> <name>       process utime+stime, only when changed
//   H <pid> <tid> <ticks> <name> thread of our apps (vad.dashing.* and their root helpers,
//                                DCL ras.dashing.*, camd_grab, dclwm), only when changed
//   A <pid> <cpus> <cpuset>      allowed cores and cpuset of our process, when changed
//   Q <tid> <cpu> <ticks>        ticks of our thread on that core since the last sample
//   U <pid> <pss> <rss> <swap> <gpu> <name>
//                                memory of our process in kB: before the first sample, about
//                                every 10 s and after the last sample. gpu is what the page
//                                tables do not show; pss or gpu is -1 when the kernel does
//                                not tell
//   UK <pid> <java> <native> <code> <gpu> <other>
//                                what pss + gpu of that U consists of, first and last U only
//   GB <pct>                     GPU busy percent of the driver's last accounting window,
//                                every sample, when the kernel tells it
//   GF <khz>                     GPU clock, every sample, when the kernel tells it
//   E                            end of run
// Stops when <ctl> no longer reads "run <nonce>" or after <max_sec>.

#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/resource.h>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>

#define MAX_ID 65536
#define MAX_ZONES 64
#define NAME_LEN 96
#define MAX_CPUS 16
#define MAX_ACTIVE 1024
// Between full samples the threads that ran in the last interval are re-read this often,
// so their CPU time is put on the core they actually ran on.
#define CORE_POLL_MS 200
// Memory of our processes is read less often than CPU: the kernel walks their page tables for
// it. If that is slow, the readings get rarer, so they never take over 1/100 of the time.
#define MEMORY_INTERVAL_MS 10000
#define MEMORY_COST_SHARE 100
#define KGSL_DEV "/sys/class/kgsl/kgsl"
#define KGSL_3D0 "/sys/class/kgsl/kgsl-3d0"
#define KGSL_PROC "/sys/class/kgsl/kgsl/proc"

struct History {
    long long ticks[MAX_ID];
    long long start[MAX_ID];
};

// Main thread tid equals the pid, so threads keep a history of their own.
static History proc_history;
static History thread_history;
static char* proc_names[MAX_ID];
static long long proc_name_start[MAX_ID];
static char* proc_placement[MAX_ID];

// Core attribution of our threads: ticks seen last, ticks per core since the last full
// sample, and the threads to re-read between full samples.
static long long core_seen_ticks[MAX_ID];
static long long core_seen_start[MAX_ID];
static int core_ticks[MAX_ID][MAX_CPUS];
static int core_dirty[MAX_ID];
static int dirty_tids[MAX_ACTIVE];
static int dirty_count = 0;
struct Active {
    int pid;
    int tid;
};
static Active active[MAX_ACTIVE];
static int active_count = 0;
static Active next_active[MAX_ACTIVE];
static int next_active_count = 0;

static long long now_ms(clockid_t clock) {
    struct timespec ts;
    clock_gettime(clock, &ts);
    return (long long)ts.tv_sec * 1000 + ts.tv_nsec / 1000000;
}

static int read_small(const char* path, char* buf, int size) {
    int fd = open(path, O_RDONLY | O_CLOEXEC);
    if (fd < 0) return -1;
    int total = 0;
    while (total < size - 1) {
        int n = (int)read(fd, buf + total, (size_t)(size - 1 - total));
        if (n <= 0) break;
        total += n;
    }
    close(fd);
    buf[total] = 0;
    return total;
}

static void sanitize(char* s) {
    for (char* p = s; *p; p++) {
        if (*p == ' ' || *p == '\t' || *p == '\n' || *p == '\r') *p = '_';
    }
}

// Parses /proc/<pid>/stat or /proc/<pid>/task/<tid>/stat: comm, utime+stime, starttime.
static int parse_stat(const char* path, char* comm, int comm_size, long long* ticks, long long* start,
                      int* processor = nullptr) {
    char buf[1024];
    if (read_small(path, buf, sizeof(buf)) <= 0) return 0;
    char* open_paren = strchr(buf, '(');
    char* close_paren = strrchr(buf, ')');
    if (!open_paren || !close_paren || close_paren < open_paren) return 0;
    int len = (int)(close_paren - open_paren - 1);
    if (len >= comm_size) len = comm_size - 1;
    memcpy(comm, open_paren + 1, (size_t)len);
    comm[len] = 0;
    sanitize(comm);
    // Fields after ')': state(0) ppid(1) ... utime(11) stime(12) ... starttime(19) ... processor(36).
    char* p = close_paren + 2;
    long long utime = 0, stime = 0, starttime = 0;
    int last_field = processor ? 36 : 19;
    for (int field = 0; field <= last_field && *p; field++) {
        char* end = strchr(p, ' ');
        if (field == 11) utime = atoll(p);
        if (field == 12) stime = atoll(p);
        if (field == 19) starttime = atoll(p);
        if (field == 36 && processor) *processor = atoi(p);
        if (!end) break;
        p = end + 1;
    }
    *ticks = utime + stime;
    *start = starttime;
    return 1;
}

// Main class of "app_process [-vm options] <dir> [--options] <class> [arguments]". Only that
// place counts: am and pm are app_process too and get our package names as arguments.
static const char* main_class(const char* cmd, int n) {
    int plain = 0;
    for (int i = (int)strlen(cmd) + 1; i < n; i += (int)strlen(cmd + i) + 1) {
        if (cmd[i] != '-' && ++plain == 2) return cmd + i;
    }
    return "";
}

static const char* process_name(int pid, const char* comm, long long start) {
    if (pid < MAX_ID && proc_names[pid] && proc_name_start[pid] == start) return proc_names[pid];
    char path[64];
    char cmd[256];
    snprintf(path, sizeof(path), "/proc/%d/cmdline", pid);
    int n = read_small(path, cmd, sizeof(cmd));
    const char* name = comm;
    if (n > 0 && cmd[0]) {
        const char* base = strrchr(cmd, '/');
        name = base ? base + 1 : cmd;
    }
    // Our root helpers are bare app_process; only the class name tells them apart. The DCL
    // window helper goes by the short name of its socket.
    if (strncmp(name, "app_process", 11) == 0) {
        const char* helper = main_class(cmd, n);
        if (strncmp(helper, "vad.dashing.dclwm", 17) == 0) name = "dclwm";
        else if (strncmp(helper, "vad.dashing.", 12) == 0) name = helper;
    }
    // An app just forked from zygote gets its own name a moment later, so look again next time.
    int temporary = name[0] == '<' || strncmp(name, "zygote", 6) == 0;
    char clean[NAME_LEN];
    snprintf(clean, sizeof(clean), "%.*s", NAME_LEN - 1, name[0] ? name : comm);
    sanitize(clean);
    if (pid >= MAX_ID || temporary) {
        static char scratch[NAME_LEN];
        snprintf(scratch, sizeof(scratch), "%s", clean);
        return scratch;
    }
    free(proc_names[pid]);
    proc_names[pid] = strdup(clean);
    proc_name_start[pid] = start;
    return proc_names[pid];
}

static int watched(const char* name) {
    if (strcmp(name, "camd_grab") == 0 || strcmp(name, "dclwm") == 0) return 1;
    return strncmp(name, "vad.dashing.", 12) == 0 || strncmp(name, "ras.dashing.", 12) == 0;
}

// Returns 1 when the id must be printed: first sample, new process/thread, or ticks changed.
static int changed(History* history, int id, long long ticks, long long start, int first) {
    if (id >= MAX_ID) return 1;
    int fresh = first || history->start[id] != start || history->ticks[id] != ticks;
    history->ticks[id] = ticks;
    history->start[id] = start;
    return fresh;
}

// Puts the ticks a thread used since it was last read on the core it last ran on.
// Returns 1 when the thread ran.
static int attribute_core(int tid, long long ticks, long long start, int cpu) {
    if (tid >= MAX_ID) return 0;
    if (core_seen_start[tid] != start) {
        core_seen_start[tid] = start;
        core_seen_ticks[tid] = ticks;
        return 0;
    }
    long long delta = ticks - core_seen_ticks[tid];
    core_seen_ticks[tid] = ticks;
    if (delta <= 0) return 0;
    if (cpu >= 0 && cpu < MAX_CPUS) {
        core_ticks[tid][cpu] += (int)delta;
        if (!core_dirty[tid] && dirty_count < MAX_ACTIVE) {
            core_dirty[tid] = 1;
            dirty_tids[dirty_count++] = tid;
        }
    }
    return 1;
}

static void poll_active_threads(void) {
    for (int i = 0; i < active_count; i++) {
        char path[96];
        char comm[NAME_LEN];
        long long ticks = 0, start = 0;
        int cpu = -1;
        snprintf(path, sizeof(path), "/proc/%d/task/%d/stat", active[i].pid, active[i].tid);
        if (!parse_stat(path, comm, sizeof(comm), &ticks, &start, &cpu)) continue;
        attribute_core(active[i].tid, ticks, start, cpu);
    }
}

static void flush_core_ticks(FILE* out) {
    for (int i = 0; i < dirty_count; i++) {
        int tid = dirty_tids[i];
        for (int cpu = 0; cpu < MAX_CPUS; cpu++) {
            if (core_ticks[tid][cpu] > 0) fprintf(out, "Q %d %d %d\n", tid, cpu, core_ticks[tid][cpu]);
            core_ticks[tid][cpu] = 0;
        }
        core_dirty[tid] = 0;
    }
    dirty_count = 0;
}

static void trim(char* s) {
    int len = (int)strlen(s);
    while (len > 0 && (s[len - 1] == '\n' || s[len - 1] == '\r' || s[len - 1] == ' ')) s[--len] = 0;
}

static void sample_placement(FILE* out, int pid) {
    char path[64];
    char status[4096];
    char cpus[64] = "?";
    char cpuset[96] = "?";
    snprintf(path, sizeof(path), "/proc/%d/status", pid);
    if (read_small(path, status, sizeof(status)) > 0) {
        char* line = strstr(status, "Cpus_allowed_list:");
        if (line) {
            line += 18;
            while (*line == ' ' || *line == '\t') line++;
            snprintf(cpus, sizeof(cpus), "%.*s", (int)strcspn(line, "\n"), line);
        }
    }
    snprintf(path, sizeof(path), "/proc/%d/cpuset", pid);
    if (read_small(path, cpuset, sizeof(cpuset)) > 0) trim(cpuset);
    if (!cpuset[0]) snprintf(cpuset, sizeof(cpuset), "/");
    sanitize(cpus);
    sanitize(cpuset);
    char line[192];
    snprintf(line, sizeof(line), "%s %s", cpus, cpuset);
    if (pid < MAX_ID && proc_placement[pid] && strcmp(proc_placement[pid], line) == 0) return;
    fprintf(out, "A %d %s\n", pid, line);
    if (pid < MAX_ID) {
        free(proc_placement[pid]);
        proc_placement[pid] = strdup(line);
    }
}

static void sample_threads(FILE* out, int pid, int first) {
    char dir_path[64];
    snprintf(dir_path, sizeof(dir_path), "/proc/%d/task", pid);
    DIR* dir = opendir(dir_path);
    if (!dir) return;
    struct dirent* entry;
    while ((entry = readdir(dir)) != nullptr) {
        int tid = atoi(entry->d_name);
        if (tid <= 0) continue;
        char path[96];
        char comm[NAME_LEN];
        long long ticks = 0, start = 0;
        int cpu = -1;
        snprintf(path, sizeof(path), "/proc/%d/task/%d/stat", pid, tid);
        if (!parse_stat(path, comm, sizeof(comm), &ticks, &start, &cpu)) continue;
        if (attribute_core(tid, ticks, start, cpu) && next_active_count < MAX_ACTIVE) {
            next_active[next_active_count].pid = pid;
            next_active[next_active_count].tid = tid;
            next_active_count++;
        }
        if (changed(&thread_history, tid, ticks, start, first)) {
            fprintf(out, "H %d %d %lld %s\n", pid, tid, ticks, comm);
        }
    }
    closedir(dir);
}

static long long placement_start[MAX_ID];

// A reused pid must print its placement again.
static int changed_start_placement(int pid, long long start) {
    if (placement_start[pid] == start) return 0;
    placement_start[pid] = start;
    return 1;
}

static void sample_processes(FILE* out, int first) {
    DIR* dir = opendir("/proc");
    if (!dir) return;
    struct dirent* entry;
    while ((entry = readdir(dir)) != nullptr) {
        int pid = atoi(entry->d_name);
        if (pid <= 0) continue;
        char path[64];
        char comm[NAME_LEN];
        long long ticks = 0, start = 0;
        snprintf(path, sizeof(path), "/proc/%d/stat", pid);
        if (!parse_stat(path, comm, sizeof(comm), &ticks, &start)) continue;
        const char* name = process_name(pid, comm, start);
        if (changed(&proc_history, pid, ticks, start, first)) {
            fprintf(out, "P %d %lld %s\n", pid, ticks, name);
        }
        if (watched(name)) {
            if (pid < MAX_ID && changed_start_placement(pid, start)) {
                free(proc_placement[pid]);
                proc_placement[pid] = nullptr;
            }
            sample_placement(out, pid);
            sample_threads(out, pid, first);
        }
    }
    closedir(dir);
}

// Parses one "cpu..." line of /proc/stat into total and idle ticks.
static void cpu_line(const char* p, long long* total, long long* idle) {
    long long v[10] = {0};
    for (int i = 0; i < 10; i++) {
        while (*p == ' ') p++;
        if (*p < '0' || *p > '9') break;
        v[i] = atoll(p);
        while (*p >= '0' && *p <= '9') p++;
    }
    // user nice system idle iowait irq softirq steal (guest time is already in user).
    *total = v[0] + v[1] + v[2] + v[3] + v[4] + v[5] + v[6] + v[7];
    *idle = v[3] + v[4];
}

static void sample_cpu(FILE* out) {
    static char buf[8192];
    if (read_small("/proc/stat", buf, sizeof(buf)) <= 0) return;
    if (strncmp(buf, "cpu ", 4) != 0) return;
    long long total = 0, idle = 0;
    cpu_line(buf + 4, &total, &idle);
    fprintf(out, "C %lld %lld\n", total, idle);
    for (char* line = strchr(buf, '\n'); line; line = strchr(line, '\n')) {
        line++;
        if (strncmp(line, "cpu", 3) != 0 || line[3] < '0' || line[3] > '9') break;
        int cpu = atoi(line + 3);
        const char* values = strchr(line, ' ');
        if (!values) break;
        cpu_line(values, &total, &idle);
        fprintf(out, "CC %d %lld %lld\n", cpu, total, idle);
    }
}

static void sample_freq(FILE* out, int cpus) {
    for (int cpu = 0; cpu < cpus; cpu++) {
        char path[96];
        char buf[32];
        snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpufreq/scaling_cur_freq", cpu);
        if (read_small(path, buf, sizeof(buf)) > 0) fprintf(out, "F %d %lld\n", cpu, atoll(buf));
    }
}

static int zone_count = 0;

static void header_zones(FILE* out) {
    for (int zone = 0; zone < MAX_ZONES; zone++) {
        char path[96];
        char type[64];
        snprintf(path, sizeof(path), "/sys/class/thermal/thermal_zone%d/type", zone);
        if (read_small(path, type, sizeof(type)) <= 0) break;
        sanitize(type);
        int len = (int)strlen(type);
        while (len > 0 && type[len - 1] == '_') type[--len] = 0;
        fprintf(out, "ZT %d %s\n", zone, type);
        zone_count = zone + 1;
    }
}

static void sample_zones(FILE* out) {
    for (int zone = 0; zone < zone_count; zone++) {
        char path[96];
        char buf[32];
        snprintf(path, sizeof(path), "/sys/class/thermal/thermal_zone%d/temp", zone);
        if (read_small(path, buf, sizeof(buf)) > 0) fprintf(out, "Z %d %lld\n", zone, atoll(buf));
    }
}

// Value of a "Key:   123 kB" line of /proc/meminfo or /proc/<pid>/status.
static long long kb_of(const char* text, const char* key) {
    const char* line = strstr(text, key);
    return line ? atoll(line + strlen(key)) : 0;
}

static void header_meminfo(FILE* out) {
    char buf[2048];
    if (read_small("/proc/meminfo", buf, sizeof(buf)) <= 0) return;
    fprintf(out, "MT %lld %lld\n", kb_of(buf, "MemTotal:"), kb_of(buf, "SwapTotal:"));
}

static int file_readable(const char* path) {
    char buf[8];
    return read_small(path, buf, sizeof(buf)) > 0;
}

static const char* first_readable(const char* a, const char* b, const char* c, const char* d) {
    if (file_readable(a)) return a;
    if (file_readable(b)) return b;
    if (file_readable(c)) return c;
    if (file_readable(d)) return d;
    return "-";
}

// One directory: newer counter name, then the older one. kgsl-3d0 is tried before kgsl.
// The older file is read only when the newer one cannot be read.
static int read_gpu_pair(const char* dir, const char* newer, const char* older, char* buf, int size,
                         int* from_older) {
    char path[128];
    snprintf(path, sizeof(path), "%s/%s", dir, newer);
    if (read_small(path, buf, size) > 0) {
        *from_older = 0;
        return 1;
    }
    snprintf(path, sizeof(path), "%s/%s", dir, older);
    if (read_small(path, buf, size) > 0) {
        *from_older = 1;
        return 1;
    }
    return 0;
}

// kgsl device counters: how busy the GPU was in the window the driver last accounted and
// its clock. Older kernels have gpubusy and gpuclk, newer ones gpu_busy_percentage and
// clock_mhz. Busy and clock are read from `/sys/class/kgsl/kgsl-3d0/` when those files
// can be read, otherwise from `/sys/class/kgsl/kgsl/` (the directory GPU memory already uses).
// `GN` records which of those files could be read, so a missing node is visible in the report.
static void header_gpu_nodes(FILE* out) {
    fprintf(out, "GN %s %s %s\n",
            first_readable(KGSL_3D0 "/gpu_busy_percentage", KGSL_3D0 "/gpubusy",
                           KGSL_DEV "/gpu_busy_percentage", KGSL_DEV "/gpubusy"),
            first_readable(KGSL_3D0 "/clock_mhz", KGSL_3D0 "/gpuclk",
                           KGSL_DEV "/clock_mhz", KGSL_DEV "/gpuclk"),
            first_readable(KGSL_3D0 "/max_clock_mhz", KGSL_3D0 "/max_gpuclk",
                           KGSL_DEV "/max_clock_mhz", KGSL_DEV "/max_gpuclk"));
}

static int read_gpu_busy(char* buf, int size, int* from_gpubusy) {
    if (read_gpu_pair(KGSL_3D0, "gpu_busy_percentage", "gpubusy", buf, size, from_gpubusy)) return 1;
    if (read_gpu_pair(KGSL_DEV, "gpu_busy_percentage", "gpubusy", buf, size, from_gpubusy)) return 1;
    return 0;
}

static void sample_gpu(FILE* out) {
    char buf[128];
    int from_gpubusy = 0;
    if (read_gpu_busy(buf, sizeof(buf), &from_gpubusy)) {
        if (!from_gpubusy) {
            int pct = atoi(buf);
            if (pct >= 0 && pct <= 100) fprintf(out, "GB %d\n", pct);
        } else {
            long long busy = 0, total = 0;
            if (sscanf(buf, "%lld %lld", &busy, &total) == 2) {
                long long pct = total > 0 ? busy * 100 / total : 0;
                if (pct < 0) pct = 0;
                if (pct > 100) pct = 100;
                fprintf(out, "GB %lld\n", pct);
            }
        }
    }
    long long khz = -1;
    if (read_small(KGSL_3D0 "/clock_mhz", buf, sizeof(buf)) > 0) {
        long long mhz = atoll(buf);
        if (mhz > 0) khz = mhz * 1000;
    } else if (read_small(KGSL_3D0 "/gpuclk", buf, sizeof(buf)) > 0) {
        long long hz = atoll(buf);
        if (hz > 0) khz = hz / 1000;
    } else if (read_small(KGSL_DEV "/clock_mhz", buf, sizeof(buf)) > 0) {
        long long mhz = atoll(buf);
        if (mhz > 0) khz = mhz * 1000;
    } else if (read_small(KGSL_DEV "/gpuclk", buf, sizeof(buf)) > 0) {
        long long hz = atoll(buf);
        if (hz > 0) khz = hz / 1000;
    }
    if (khz > 0) fprintf(out, "GF %lld\n", khz);
}

static void header_gpu(FILE* out) {
    char buf[128];
    long long khz = -1;
    if (read_small(KGSL_3D0 "/max_clock_mhz", buf, sizeof(buf)) > 0) {
        long long mhz = atoll(buf);
        if (mhz > 0) khz = mhz * 1000;
    } else if (read_small(KGSL_3D0 "/max_gpuclk", buf, sizeof(buf)) > 0) {
        long long hz = atoll(buf);
        if (hz > 0) khz = hz / 1000;
    } else if (read_small(KGSL_DEV "/max_clock_mhz", buf, sizeof(buf)) > 0) {
        long long mhz = atoll(buf);
        if (mhz > 0) khz = mhz * 1000;
    } else if (read_small(KGSL_DEV "/max_gpuclk", buf, sizeof(buf)) > 0) {
        long long hz = atoll(buf);
        if (hz > 0) khz = hz / 1000;
    }
    if (khz > 0) fprintf(out, "GX %lld\n", khz);
}

static void sample_meminfo(FILE* out) {
    char buf[2048];
    if (read_small("/proc/meminfo", buf, sizeof(buf)) <= 0) return;
    if (!strstr(buf, "MemAvailable:")) return;
    long long swap = kb_of(buf, "SwapTotal:") - kb_of(buf, "SwapFree:");
    fprintf(out, "M %lld %lld\n", kb_of(buf, "MemAvailable:"), swap);
}

enum MemoryKind { KIND_JAVA, KIND_NATIVE, KIND_CODE, KIND_GPU, KIND_OTHER, KINDS };

// All in kB; pss is -1 when the kernel does not tell it, then rss stands for it.
struct Memory {
    long long pss;
    long long rss;
    long long swap;
    long long kinds[KINDS];
};

static int ends_with(const char* s, const char* end) {
    size_t length = strlen(s);
    size_t tail = strlen(end);
    return length >= tail && strcmp(s + length - tail, end) == 0;
}

// Name of a mapping from its smaps header "start-end perms offset dev inode   name".
static const char* mapping_name(char* line) {
    trim(line);
    char* name = line;
    for (int field = 0; field < 5; field++) {
        name += strcspn(name, " ");
        name += strspn(name, " ");
    }
    if (ends_with(name, " (deleted)")) name[strlen(name) - 10] = 0;
    return name;
}

// Same names and order as in dumpsys meminfo (android_os_Debug.cpp), but everything that ART
// keeps for itself counts as Java, not only the heap.
static MemoryKind memory_kind(const char* name) {
    static const char* const code[] = {".so", ".jar", ".apk", ".ttf", ".odex", ".vdex", ".oat"};
    if (strcmp(name, "[heap]") == 0 || strncmp(name, "[anon:libc_malloc]", 18) == 0) return KIND_NATIVE;
    for (unsigned i = 0; i < sizeof(code) / sizeof(code[0]); i++) {
        if (ends_with(name, code[i])) return KIND_CODE;
    }
    if (strstr(name, ".dex")) return KIND_CODE;
    if (ends_with(name, ".art")) return KIND_JAVA;
    if (strncmp(name, "/dev/ashmem/dalvik-", 19) == 0 || strncmp(name, "[anon:dalvik-", 13) == 0) return KIND_JAVA;
    if (strncmp(name, "/dev/kgsl-3d0", 13) == 0) return KIND_GPU;
    return KIND_OTHER;
}

// Sums smaps, or smaps_rollup where the kernel already did that; both have the same fields.
// Returns 0 for a process without memory (gone, zombie).
static int read_process_memory(int pid, const char* file_name, Memory* memory) {
    static char io[16384];
    memset(memory, 0, sizeof(*memory));
    char path[64];
    snprintf(path, sizeof(path), "/proc/%d/%s", pid, file_name);
    FILE* file = fopen(path, "re");
    if (!file) {
        if (errno != EACCES && errno != EPERM) return 0;
        // Not allowed to look at the pages, then the sizes open to everyone are left.
        char status[4096];
        snprintf(path, sizeof(path), "/proc/%d/status", pid);
        if (read_small(path, status, sizeof(status)) <= 0) return 0;
        memory->pss = -1;
        memory->rss = kb_of(status, "VmRSS:");
        memory->swap = kb_of(status, "VmSwap:");
        return memory->rss > 0;
    }
    setvbuf(file, io, _IOFBF, sizeof(io));
    MemoryKind kind = KIND_OTHER;
    int found = 0;
    char line[1024];
    while (fgets(line, sizeof(line), file)) {
        if (line[0] < 'A' || line[0] > 'Z') {
            kind = memory_kind(mapping_name(line));
        } else if (strncmp(line, "Pss:", 4) == 0) {
            long long kb = atoll(line + 4);
            memory->pss += kb;
            memory->kinds[kind] += kb;
            found = 1;
        } else if (strncmp(line, "Rss:", 4) == 0) {
            memory->rss += atoll(line + 4);
        } else if (strncmp(line, "SwapPss:", 8) == 0) {
            memory->swap += atoll(line + 8);
        }
    }
    fclose(file);
    return found;
}

// GPU buffers of a process that are not in its page tables, kB. The same two numbers make
// "GL mtrack" and "EGL mtrack" of dumpsys meminfo. -1 when the driver does not tell.
static long long read_process_gpu(int pid) {
    static const char* const files[] = {"gpumem_unmapped", "imported_mem"};
    char path[96];
    char value[32];
    long long bytes = 0;
    int known = 0;
    for (unsigned i = 0; i < sizeof(files) / sizeof(files[0]); i++) {
        snprintf(path, sizeof(path), KGSL_PROC "/%d/%s", pid, files[i]);
        if (read_small(path, value, sizeof(value)) <= 0) continue;
        bytes += atoll(value);
        known = 1;
    }
    if (known) return bytes / 1024;
    // The driver lists only processes that use the GPU.
    snprintf(path, sizeof(path), KGSL_PROC "/%d", pid);
    return access(KGSL_PROC, F_OK) == 0 && access(path, F_OK) != 0 ? 0 : -1;
}

static void sample_our_memory(FILE* out, int with_kinds) {
    const char* totals = access("/proc/self/smaps_rollup", F_OK) == 0 ? "smaps_rollup" : "smaps";
    DIR* dir = opendir("/proc");
    if (!dir) return;
    struct dirent* entry;
    while ((entry = readdir(dir)) != nullptr) {
        int pid = atoi(entry->d_name);
        if (pid <= 0) continue;
        char path[64];
        char comm[NAME_LEN];
        long long ticks = 0, start = 0;
        snprintf(path, sizeof(path), "/proc/%d/stat", pid);
        if (!parse_stat(path, comm, sizeof(comm), &ticks, &start)) continue;
        const char* name = process_name(pid, comm, start);
        Memory memory;
        if (!watched(name) || !read_process_memory(pid, totals, &memory)) continue;
        long long gpu = read_process_gpu(pid);
        fprintf(out, "U %d %lld %lld %lld %lld %s\n", pid, memory.pss, memory.rss, memory.swap, gpu, name);
        Memory maps;
        if (!with_kinds || memory.pss < 0 || !read_process_memory(pid, "smaps", &maps) || maps.pss < 0) continue;
        // smaps rounds every mapping down, so the kinds are completed to the exact total.
        long long* kinds = maps.kinds;
        long long other = memory.pss - kinds[KIND_JAVA] - kinds[KIND_NATIVE] - kinds[KIND_CODE] - kinds[KIND_GPU];
        fprintf(out, "UK %d %lld %lld %lld %lld %lld\n", pid, kinds[KIND_JAVA], kinds[KIND_NATIVE], kinds[KIND_CODE],
                kinds[KIND_GPU] + (gpu > 0 ? gpu : 0), other > 0 ? other : 0);
    }
    closedir(dir);
}

static int keep_running(const char* ctl, const char* expected) {
    char buf[128];
    if (read_small(ctl, buf, sizeof(buf)) <= 0) return 0;
    int len = (int)strlen(buf);
    while (len > 0 && (buf[len - 1] == '\n' || buf[len - 1] == '\r' || buf[len - 1] == ' ')) buf[--len] = 0;
    return strcmp(buf, expected) == 0;
}

int main(int argc, char** argv) {
    if (argc < 6) {
        fprintf(stderr, "usage: camdbench_sampler <raw> <ctl> <nonce> <max_sec> <interval_ms>\n");
        return 2;
    }
    signal(SIGHUP, SIG_IGN);
    // The sampler must not compete with the code it measures.
    setpriority(PRIO_PROCESS, 0, 10);
    const char* raw = argv[1];
    const char* ctl = argv[2];
    char expected[128];
    snprintf(expected, sizeof(expected), "run %s", argv[3]);
    long long max_ms = atoll(argv[4]) * 1000;
    long long interval_ms = atoll(argv[5]);
    if (interval_ms < 500) interval_ms = 500;

    int fd = open(raw, O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0644);
    if (fd < 0) {
        fprintf(stderr, "open %s failed\n", raw);
        return 1;
    }
    fchmod(fd, 0644);
    FILE* out = fdopen(fd, "w");
    int cpus = (int)sysconf(_SC_NPROCESSORS_CONF);
    fprintf(out, "K %ld\n", sysconf(_SC_CLK_TCK));
    fprintf(out, "N %d\n", cpus);
    header_zones(out);
    header_meminfo(out);
    header_gpu_nodes(out);
    header_gpu(out);
    // The kinds take a longer read, so they stay outside the measured time.
    sample_our_memory(out, 1);
    fflush(out);

    long long started = now_ms(CLOCK_MONOTONIC);
    long long next_memory = started + MEMORY_INTERVAL_MS;
    int first = 1;
    while (1) {
        long long tick_start = now_ms(CLOCK_MONOTONIC);
        fprintf(out, "T %lld %lld\n", tick_start, now_ms(CLOCK_REALTIME));
        sample_cpu(out);
        sample_freq(out, cpus);
        sample_zones(out);
        sample_meminfo(out);
        sample_gpu(out);
        next_active_count = 0;
        sample_processes(out, first);
        flush_core_ticks(out);
        memcpy(active, next_active, sizeof(Active) * (size_t)next_active_count);
        active_count = next_active_count;
        if (tick_start >= next_memory) {
            long long memory_start = now_ms(CLOCK_MONOTONIC);
            sample_our_memory(out, 0);
            long long pause = (now_ms(CLOCK_MONOTONIC) - memory_start) * MEMORY_COST_SHARE;
            next_memory = tick_start + (pause > MEMORY_INTERVAL_MS ? pause : MEMORY_INTERVAL_MS);
        }
        fflush(out);
        first = 0;
        if (!keep_running(ctl, expected)) break;
        if (now_ms(CLOCK_MONOTONIC) - started >= max_ms) break;
        while (1) {
            long long wait_ms = interval_ms - (now_ms(CLOCK_MONOTONIC) - tick_start);
            if (wait_ms <= 0) break;
            usleep((useconds_t)((wait_ms < CORE_POLL_MS ? wait_ms : CORE_POLL_MS) * 1000));
            if (now_ms(CLOCK_MONOTONIC) - tick_start < interval_ms) poll_active_threads();
        }
    }
    sample_our_memory(out, 1);
    fprintf(out, "E\n");
    fclose(out);
    return 0;
}
