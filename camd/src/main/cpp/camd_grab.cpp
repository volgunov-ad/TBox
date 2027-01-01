#include <android/log.h>
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <sys/mount.h>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>

#define LOG_TAG "CamdQcar"
#define ALOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define ALOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#define QCARCAM_MAX_NUM_PLANES 3
#define QCARCAM_FMT_UYVY_8 0x07080102u
#define QCARCAM_VERSION 0x00000404u
#define FRAME_TIMEOUT_NS 15000000ull
#define MAX_CAMERAS 8
#define STALL_REOPEN_MS 15000
// Frames come every 40 ms; asking ais_server well before that only times out, and each
// timeout is three error lines in logcat.
#define POLL_AFTER_FRAME_MS 25
#define POLL_RETRY_MS 3
#define POLL_SILENT_MS 50
#define COPY_STATS_MS 30000
#define QCARCAM_RET_TIMEOUT 6
// Uniform-frame probe: an 8x8 grid of UYVY pairs; all within this spread = one colour.
#define PROBE_GRID 8
#define PROBE_SPREAD 6

#define DESIRED "/data/data/vad.dashing.camd/files/grab.desired"
#define BEAT "/data/local/tmp/camd-grab.beat"
#define FRAME_RAM "/mnt/camd-ram"
#define UYVY_MAGIC 0x31765955u
#define UYVY_HEADER 64
// hdr[8 + slot]: sensor frame number of that slot; the recorder picks every N-th by it.
#define UYVY_FRAME_NO_WORD 8
#define MAX_DIVISOR 25

typedef void* qcarcam_hndl_t;
typedef int qcarcam_ret_t;

typedef struct {
    unsigned int flags;
    unsigned int version;
    const char* debug_tag;
    unsigned char pad[64];
} qcarcam_init_t;

typedef struct {
    unsigned int width;
    unsigned int height;
    unsigned int stride;
    unsigned int size;
    void* p_buf;
} qcarcam_plane_t;

typedef struct {
    qcarcam_plane_t planes[QCARCAM_MAX_NUM_PLANES];
    unsigned int n_planes;
} qcarcam_buffer_t;

typedef struct {
    unsigned int color_fmt;
    qcarcam_buffer_t* buffers;
    unsigned int n_buffers;
    unsigned int flags;
} qcarcam_buffers_t;

typedef struct {
    unsigned int idx;
    unsigned int flags;
    unsigned int seq_no;
    unsigned long long timestamp;
    unsigned long long timestamp_system;
    unsigned long long sof_qtimestamp;
    unsigned char pad[64];
} qcarcam_frame_info_t;

typedef qcarcam_ret_t (*fn_initialize)(qcarcam_init_t*);
typedef qcarcam_hndl_t (*fn_open)(unsigned int);
typedef qcarcam_ret_t (*fn_close)(qcarcam_hndl_t);
typedef qcarcam_ret_t (*fn_s_buffers)(qcarcam_hndl_t, qcarcam_buffers_t*);
typedef qcarcam_ret_t (*fn_start)(qcarcam_hndl_t);
typedef qcarcam_ret_t (*fn_stop)(qcarcam_hndl_t);
typedef qcarcam_ret_t (*fn_get_frame)(qcarcam_hndl_t, qcarcam_frame_info_t*, unsigned long long, unsigned int);
typedef qcarcam_ret_t (*fn_release_frame)(qcarcam_hndl_t, unsigned int);

struct IonNew {
    uint64_t len;
    uint32_t heap_id_mask;
    uint32_t flags;
    uint32_t fd;
    uint32_t unused;
};
#define ION_IOC_ALLOC_NEW _IOWR('I', 0, struct IonNew)
#define ION_FLAG_CACHED 1u

struct DmaBufSync {
    uint64_t flags;
};
#define DMA_BUF_SYNC_READ 1ull
#define DMA_BUF_SYNC_START 0ull
#define DMA_BUF_SYNC_END 4ull
#define DMA_BUF_IOCTL_SYNC _IOW('b', 0, struct DmaBufSync)

struct Camera {
    int id;
    int width;
    int height;
    int stride;
    int size;
    int seq;
    qcarcam_hndl_t handle;
    int started;
    int fds[5];
    int cached[5];
    void* ptrs[5];
    qcarcam_buffer_t buffers[5];
    qcarcam_buffers_t list;
    void* shared;
    int sharedBytes;
    long long last_frame_ms;
    // Publish every divisor-th sensor frame; the rest are released without the copy.
    int divisor;
    uint32_t frame_no;
    int dropped;
    long long opened_ms;
    int got_first;
    unsigned int last_flags;
    int last_error;
    // Consecutive one-colour frames and the colour of the first of them.
    int uniform_run;
    long long uniform_since_ms;
    int uniform_y;
    int uniform_u;
    int uniform_v;
    // Held open only to keep its AVM group streaming: frames are released uncopied.
    int publish;
    long long next_poll_ms;
    long long copy_ns_sum;
    long long copy_ns_max;
    long long sync_ns_sum;
    int copy_count;
};

static fn_initialize p_initialize = nullptr;
static fn_open p_open = nullptr;
static fn_close p_close = nullptr;
static fn_s_buffers p_s_buffers = nullptr;
static fn_start p_start = nullptr;
static fn_stop p_stop = nullptr;
static fn_get_frame p_get_frame = nullptr;
static fn_release_frame p_release_frame = nullptr;

static Camera* open_cameras[10];
static long long next_try[10];
// Set when the kernel refuses DMA_BUF_IOCTL_SYNC on a cached buffer: without cache
// maintenance the CPU would read stale lines, so that input goes back to uncached ION.
static int uncached_only[10];
static int stall_count[10];
static const long long STALL_RETRY_MS[] = { 1000, 5000, 15000, 30000 };

// Inputs 4, 5, 8 and 9 share one MAX96712 deserializer. Starting any of them makes
// ais_server restart all four links ("starting slave c4" x4), and streams already
// running on the other three often stop until reopened. So the four are opened together
// and kept open while any of them is needed.
static int avm_group(int id) {
    return id == 4 || id == 5 || id == 8 || id == 9;
}

static int map_shared(Camera* camera);
static long long now_ms(void);
static void probe_uniform(Camera* camera, const uint8_t* frame);

// Every grab log line starts with the wall time so it lines up with logcat.
static void grab_log(const char* format, ...) {
    struct timespec ts;
    clock_gettime(CLOCK_REALTIME, &ts);
    struct tm tm;
    localtime_r(&ts.tv_sec, &tm);
    fprintf(stderr, "%02d-%02d %02d:%02d:%02d.%03ld ", tm.tm_mon + 1, tm.tm_mday, tm.tm_hour, tm.tm_min,
            tm.tm_sec, ts.tv_nsec / 1000000);
    va_list args;
    va_start(args, format);
    vfprintf(stderr, format, args);
    va_end(args);
}
static long long now_ns(void);

static int camera_size(int id, int* width, int* height) {
    if (id == 0) { *width = 1488; *height = 616; return 1; }
    if (id == 1) { *width = 1280; *height = 720; return 1; }
    if (id == 3 || id == 4 || id == 5 || id == 8 || id == 9) { *width = 1280; *height = 800; return 1; }
    return 0;
}

// Uncached ION reads at ~200 MB/s on this HU (8-12 ms per 2 MB frame). A cached buffer
// is read through the CPU cache after DMA_BUF_IOCTL_SYNC invalidates it.
static int alloc_dma(int ion, int bytes, int want_cached, int* cached) {
    static const uint32_t heaps[] = { 1u << 25, 1u, 1u << 4, 1u << 1, 1u << 26, 1u << 27 };
    for (int pass = want_cached ? 0 : 1; pass < 2; pass++) {
        uint32_t flags = pass == 0 ? ION_FLAG_CACHED : 0u;
        for (unsigned i = 0; i < sizeof(heaps) / sizeof(heaps[0]); i++) {
            struct IonNew data;
            memset(&data, 0, sizeof(data));
            data.len = (uint64_t)bytes;
            data.heap_id_mask = heaps[i];
            data.flags = flags;
            if (ioctl(ion, ION_IOC_ALLOC_NEW, &data) == 0 && (int)data.fd >= 0) {
                grab_log("ion heap 0x%x flags 0x%x fd %d\n", heaps[i], flags, (int)data.fd);
                *cached = flags != 0u;
                return (int)data.fd;
            }
        }
    }
    grab_log("ion alloc errno=%d\n", errno);
    return -1;
}

static int dma_sync(int fd, uint64_t flags) {
    struct DmaBufSync sync;
    sync.flags = flags;
    return ioctl(fd, DMA_BUF_IOCTL_SYNC, &sync);
}

static void release_camera(Camera* camera) {
    if (!camera) return;
    if (camera->started && camera->handle && p_stop) p_stop(camera->handle);
    if (camera->handle && p_close) p_close(camera->handle);
    for (int i = 0; i < 5; i++) {
        if (camera->ptrs[i] && camera->ptrs[i] != MAP_FAILED) munmap(camera->ptrs[i], camera->size);
        if (camera->fds[i] > 0) close(camera->fds[i]);
    }
    if (camera->shared && camera->shared != MAP_FAILED) {
        munmap(camera->shared, (size_t)camera->sharedBytes);
    }
    char path[128];
    snprintf(path, sizeof(path), FRAME_RAM "/camd-uyvy-%d", camera->id);
    unlink(path);
    snprintf(path, sizeof(path), "/data/local/tmp/camd-uyvy-%d", camera->id);
    unlink(path);
    snprintf(path, sizeof(path), "/data/local/tmp/camd-frame-%d.bin", camera->id);
    unlink(path);
    free(camera);
}

static int init_client(void) {
    void* library = dlopen("/system/lib64/libais_client.so", RTLD_NOW);
    if (!library) {
        grab_log("dlopen libais_client.so: %s\n", dlerror());
        return -1;
    }
    p_initialize = (fn_initialize)dlsym(library, "qcarcam_initialize");
    p_open = (fn_open)dlsym(library, "qcarcam_open");
    p_close = (fn_close)dlsym(library, "qcarcam_close");
    p_s_buffers = (fn_s_buffers)dlsym(library, "qcarcam_s_buffers");
    p_start = (fn_start)dlsym(library, "qcarcam_start");
    p_stop = (fn_stop)dlsym(library, "qcarcam_stop");
    p_get_frame = (fn_get_frame)dlsym(library, "qcarcam_get_frame");
    p_release_frame = (fn_release_frame)dlsym(library, "qcarcam_release_frame");
    if (!p_initialize || !p_open || !p_s_buffers || !p_start || !p_get_frame || !p_release_frame) {
        grab_log("qcarcam symbols missing\n");
        return -2;
    }
    qcarcam_init_t init;
    memset(&init, 0, sizeof(init));
    init.version = QCARCAM_VERSION;
    init.debug_tag = "camd";
    int ret = p_initialize(&init);
    grab_log("qcarcam_initialize -> %d\n", ret);
    ALOGI("qcarcam_initialize -> %d", ret);
    return ret;
}

static Camera* open_camera(int id) {
    int width = 0;
    int height = 0;
    if (!camera_size(id, &width, &height)) return nullptr;
    int ion = open("/dev/ion", O_RDONLY | O_CLOEXEC);
    if (ion < 0) {
        grab_log("open /dev/ion errno=%d\n", errno);
        return nullptr;
    }
    Camera* camera = (Camera*)calloc(1, sizeof(Camera));
    camera->id = id;
    camera->width = width;
    camera->height = height;
    camera->stride = width * 2;
    camera->size = camera->stride * height;
    for (int i = 0; i < 5; i++) {
        int fd = alloc_dma(ion, camera->size, !uncached_only[id], &camera->cached[i]);
        camera->fds[i] = fd;
        if (fd < 0) {
            close(ion);
            release_camera(camera);
            return nullptr;
        }
        camera->ptrs[i] = mmap(nullptr, camera->size, PROT_READ | PROT_WRITE, MAP_SHARED, fd, 0);
        if (camera->ptrs[i] == MAP_FAILED) {
            int mapErrno = errno;
            struct stat st;
            memset(&st, 0, sizeof(st));
            unsigned long long inode = 0;
            long long stSize = -1;
            if (fstat(fd, &st) == 0) {
                inode = (unsigned long long)st.st_ino;
                stSize = (long long)st.st_size;
            }
            grab_log(
                    "mmap ion id=%d slot=%d failed errno=%d inode=%llu st_size=%lld map_size=%d\n",
                    id, i, mapErrno, inode, stSize, camera->size);
            ALOGE("mmap ion id=%d slot=%d failed errno=%d inode=%llu st_size=%lld map_size=%d",
                  id, i, mapErrno, inode, stSize, camera->size);
            camera->ptrs[i] = nullptr;
            close(ion);
            release_camera(camera);
            return nullptr;
        }
        camera->buffers[i].n_planes = 1;
        camera->buffers[i].planes[0].width = (unsigned)width;
        camera->buffers[i].planes[0].height = (unsigned)height;
        camera->buffers[i].planes[0].stride = (unsigned)camera->stride;
        camera->buffers[i].planes[0].size = (unsigned)camera->size;
        camera->buffers[i].planes[0].p_buf = (void*)(uintptr_t)fd;
    }
    close(ion);
    camera->list.color_fmt = QCARCAM_FMT_UYVY_8;
    camera->list.buffers = camera->buffers;
    camera->list.n_buffers = 5;
    camera->handle = p_open((unsigned)id);
    if (!camera->handle) {
        grab_log("qcarcam_open %d failed\n", id);
        release_camera(camera);
        return nullptr;
    }
    int buffers = p_s_buffers(camera->handle, &camera->list);
    grab_log("qcarcam_s_buffers %d -> %d\n", id, buffers);
    if (buffers != 0) {
        release_camera(camera);
        return nullptr;
    }
    int started = p_start(camera->handle);
    grab_log("qcarcam_start %d -> %d\n", id, started);
    if (started != 0) {
        release_camera(camera);
        return nullptr;
    }
    camera->started = 1;
    camera->last_frame_ms = now_ms();
    camera->opened_ms = camera->last_frame_ms;
    if (map_shared(camera) != 0) {
        grab_log("uyvy map %d failed errno=%d\n", id, errno);
        release_camera(camera);
        return nullptr;
    }
    return camera;
}

static int map_shared(Camera* camera) {
    char path[128];
    snprintf(path, sizeof(path), FRAME_RAM "/camd-uyvy-%d", camera->id);
    int mapSize = UYVY_HEADER + camera->size * 2;
    int fd = open(path, O_RDWR | O_CLOEXEC);
    if (fd >= 0) {
        struct stat st;
        if (fstat(fd, &st) != 0 || st.st_size != mapSize) {
            close(fd);
            unlink(path);
            fd = -1;
        }
    }
    if (fd < 0) {
        fd = open(path, O_RDWR | O_CREAT | O_EXCL | O_CLOEXEC, 0666);
        if (fd < 0) return -1;
        if (ftruncate(fd, mapSize) != 0) {
            close(fd);
            unlink(path);
            return -1;
        }
    }
    void* mem = mmap(nullptr, (size_t)mapSize, PROT_READ | PROT_WRITE, MAP_SHARED, fd, 0);
    close(fd);
    if (mem == MAP_FAILED) return -1;
    chmod(path, 0666);
    memset(mem, 0, UYVY_HEADER);
    uint32_t* hdr = (uint32_t*)mem;
    hdr[1] = (uint32_t)camera->width;
    hdr[2] = (uint32_t)camera->height;
    hdr[3] = (uint32_t)camera->stride;
    hdr[6] = (uint32_t)camera->size;
    __sync_synchronize();
    hdr[0] = UYVY_MAGIC;
    camera->shared = mem;
    camera->sharedBytes = mapSize;
    return 0;
}

static int grab(Camera* camera) {
    qcarcam_frame_info_t frame;
    memset(&frame, 0, sizeof(frame));
    long long polled_ms = now_ms();
    if (polled_ms < camera->next_poll_ms) return 0;
    int ret = p_get_frame(camera->handle, &frame, FRAME_TIMEOUT_NS, 0);
    if (ret != 0) {
        long long silent_ms = now_ms() - camera->last_frame_ms;
        camera->next_poll_ms = now_ms() + (silent_ms > 200 ? POLL_SILENT_MS : POLL_RETRY_MS);
        if (ret != QCARCAM_RET_TIMEOUT && ret != camera->last_error) {
            grab_log("get_frame %d -> %d\n", camera->id, ret);
            ALOGE("get_frame %d -> %d", camera->id, ret);
        }
        camera->last_error = ret;
        return 0;
    }
    if (camera->last_error != 0 && camera->last_error != QCARCAM_RET_TIMEOUT) {
        grab_log("get_frame %d ok again after %d\n", camera->id, camera->last_error);
    }
    camera->last_error = 0;
    if (frame.idx >= 5 || !camera->ptrs[frame.idx] || camera->ptrs[frame.idx] == MAP_FAILED || !camera->shared) {
        grab_log("frame %d: bad idx %u\n", camera->id, frame.idx);
        p_release_frame(camera->handle, frame.idx);
        return 0;
    }
    camera->next_poll_ms = now_ms() + POLL_AFTER_FRAME_MS;
    if (!camera->got_first) {
        camera->got_first = 1;
        stall_count[camera->id] = 0;
        grab_log("first frame %d: %lld ms after start\n", camera->id, now_ms() - camera->opened_ms);
    }
    if (frame.flags != camera->last_flags) {
        grab_log("frame %d flags 0x%x -> 0x%x\n", camera->id, camera->last_flags, frame.flags);
        ALOGI("frame %d flags 0x%x -> 0x%x", camera->id, camera->last_flags, frame.flags);
        camera->last_flags = frame.flags;
    }
    camera->frame_no += 1;
    if (camera->frame_no == 0) camera->frame_no = 1;
    if (!camera->publish) {
        p_release_frame(camera->handle, frame.idx);
        camera->last_frame_ms = now_ms();
        return 1;
    }
    if (camera->divisor > 1 && camera->frame_no % (uint32_t)camera->divisor != 0) {
        p_release_frame(camera->handle, frame.idx);
        camera->dropped += 1;
        camera->last_frame_ms = now_ms();
        return 1;
    }
    uint32_t* hdr = (uint32_t*)camera->shared;
    uint32_t slot = hdr[5] ^ 1u;
    uint8_t* dst = (uint8_t*)camera->shared + UYVY_HEADER + (size_t)slot * (size_t)camera->size;
    int fd = camera->fds[frame.idx];
    int cached = camera->cached[frame.idx];
    long long copy_start = now_ns();
    if (cached && dma_sync(fd, DMA_BUF_SYNC_START | DMA_BUF_SYNC_READ) != 0) {
        int syncErrno = errno;
        grab_log("dma sync %d errno=%d, reopen uncached\n", camera->id, syncErrno);
        ALOGE("dma sync %d errno=%d, reopen uncached", camera->id, syncErrno);
        p_release_frame(camera->handle, frame.idx);
        uncached_only[camera->id] = 1;
        return -1;
    }
    long long sync_ns = now_ns() - copy_start;
    memcpy(dst, camera->ptrs[frame.idx], (size_t)camera->size);
    if (cached) {
        long long end_start = now_ns();
        dma_sync(fd, DMA_BUF_SYNC_END | DMA_BUF_SYNC_READ);
        sync_ns += now_ns() - end_start;
    }
    long long copy_ns = now_ns() - copy_start;
    camera->copy_ns_sum += copy_ns;
    camera->sync_ns_sum += sync_ns;
    if (copy_ns > camera->copy_ns_max) camera->copy_ns_max = copy_ns;
    camera->copy_count += 1;
    int released = p_release_frame(camera->handle, frame.idx);
    if (released != 0) grab_log("release_frame %u -> %d\n", frame.idx, released);
    probe_uniform(camera, dst);
    hdr[UYVY_FRAME_NO_WORD + slot] = camera->frame_no;
    __sync_synchronize();
    hdr[5] = slot;
    __sync_synchronize();
    hdr[4] = hdr[4] + 1u;
    camera->seq += 1;
    camera->last_frame_ms = now_ms();
    return 1;
}

// Logs where a run of one-colour frames (no video from the camera side, an unfilled
// buffer) starts and ends, with its Y/U/V: all-zero UYVY paints green, Y41/U240/V110 blue.
static void probe_uniform(Camera* camera, const uint8_t* frame) {
    int min_y = 255, max_y = 0, min_u = 255, max_u = 0, min_v = 255, max_v = 0;
    int pairs_per_row = camera->width / 2;
    for (int gy = 0; gy < PROBE_GRID; gy++) {
        int row = (camera->height * (2 * gy + 1)) / (2 * PROBE_GRID);
        for (int gx = 0; gx < PROBE_GRID; gx++) {
            int pair = (pairs_per_row * (2 * gx + 1)) / (2 * PROBE_GRID);
            const uint8_t* p = frame + (size_t)row * (size_t)camera->stride + (size_t)pair * 4;
            int u = p[0], y = p[1], v = p[2];
            if (y < min_y) min_y = y;
            if (y > max_y) max_y = y;
            if (u < min_u) min_u = u;
            if (u > max_u) max_u = u;
            if (v < min_v) min_v = v;
            if (v > max_v) max_v = v;
        }
    }
    int uniform = max_y - min_y <= PROBE_SPREAD && max_u - min_u <= PROBE_SPREAD && max_v - min_v <= PROBE_SPREAD;
    if (uniform) {
        if (camera->uniform_run == 0) {
            camera->uniform_since_ms = now_ms();
            camera->uniform_y = (min_y + max_y) / 2;
            camera->uniform_u = (min_u + max_u) / 2;
            camera->uniform_v = (min_v + max_v) / 2;
            grab_log("uniform %d start: Y=%d U=%d V=%d frame_no=%u\n", camera->id, camera->uniform_y,
                 camera->uniform_u, camera->uniform_v, camera->frame_no);
            ALOGI("uniform %d start: Y=%d U=%d V=%d", camera->id, camera->uniform_y, camera->uniform_u,
                  camera->uniform_v);
        }
        camera->uniform_run += 1;
    } else if (camera->uniform_run > 0) {
        grab_log("uniform %d end: %d frames, %lld ms, Y=%d U=%d V=%d\n", camera->id, camera->uniform_run,
             now_ms() - camera->uniform_since_ms, camera->uniform_y, camera->uniform_u, camera->uniform_v);
        ALOGI("uniform %d end: %d frames", camera->id, camera->uniform_run);
        camera->uniform_run = 0;
    }
}

static long long now_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (long long)ts.tv_sec * 1000 + ts.tv_nsec / 1000000;
}

static long long now_ns(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (long long)ts.tv_sec * 1000000000LL + ts.tv_nsec;
}

// avg covers the whole read of a frame: cache sync (cached buffers only) plus memcpy.
static int cached_slots(const Camera* camera) {
    int n = 0;
    for (int i = 0; i < 5; i++) n += camera->cached[i] ? 1 : 0;
    return n;
}

static void log_copy_stats(long long period_ms) {
    for (int id = 0; id < 10; id++) {
        Camera* camera = open_cameras[id];
        if (!camera) continue;
        // A window shown for part of the period still reports (and resets) its copies.
        if (!camera->publish && camera->copy_count == 0 && camera->dropped == 0) {
            grab_log("held %d: open for the AVM group, frame_no=%u\n", id, camera->frame_no);
            continue;
        }
        int n = camera->copy_count;
        double avg_ms = n > 0 ? (double)camera->copy_ns_sum / n / 1e6 : 0.0;
        double max_ms = (double)camera->copy_ns_max / 1e6;
        double sync_ms = n > 0 ? (double)camera->sync_ns_sum / n / 1e6 : 0.0;
        double fps = period_ms > 0 ? n * 1000.0 / (double)period_ms : 0.0;
        int cached = cached_slots(camera);
        int divisor = camera->divisor > 1 ? camera->divisor : 1;
        grab_log(
                "copy %d: frames=%d fps=%.1f avg=%.2f ms max=%.2f ms bytes=%d cached=%d/5 sync=%.2f ms "
                "every=%d skipped=%d\n",
                id, n, fps, avg_ms, max_ms, camera->size, cached, sync_ms, divisor, camera->dropped);
        ALOGI("copy %d: frames=%d fps=%.1f avg=%.2f ms max=%.2f ms cached=%d/5 sync=%.2f ms every=%d skipped=%d",
              id, n, fps, avg_ms, max_ms, cached, sync_ms, divisor, camera->dropped);
        camera->dropped = 0;
        camera->copy_ns_sum = 0;
        camera->copy_ns_max = 0;
        camera->sync_ns_sum = 0;
        camera->copy_count = 0;
    }
}

// Line: `<id>` or `<id> <divisor>`.
static int read_desired(int* ids, int* divisors) {
    FILE* file = fopen(DESIRED, "r");
    if (!file) return 0;
    int count = 0;
    char line[32];
    while (count < MAX_CAMERAS && fgets(line, sizeof(line), file)) {
        int id = 0;
        int divisor = 1;
        int fields = sscanf(line, "%d %d", &id, &divisor);
        if (fields < 1) continue;
        if (fields < 2 || divisor < 1 || divisor > MAX_DIVISOR) divisor = 1;
        ids[count] = id;
        divisors[count] = divisor;
        count++;
    }
    fclose(file);
    return count;
}

static int known_id(int id) {
    return id >= 0 && id < 10;
}

static void beat(void) {
    FILE* file = fopen(BEAT, "w");
    if (!file) return;
    fprintf(file, "%lld\n", (long long)(time(nullptr)));
    fclose(file);
    chmod(BEAT, 0666);
}

static int ram_mounted(void) {
    FILE* file = fopen("/proc/mounts", "r");
    if (!file) return 0;
    char line[512];
    int found = 0;
    while (fgets(line, sizeof(line), file)) {
        if (strstr(line, " " FRAME_RAM " ")) found = 1;
    }
    fclose(file);
    return found;
}

static void ensure_ram(void) {
    mkdir(FRAME_RAM, 0777);
    if (ram_mounted()) {
        chmod(FRAME_RAM, 0777);
        return;
    }
    if (mount("tmpfs", FRAME_RAM, "tmpfs", 0, "size=48m,mode=777") != 0) {
        grab_log("tmpfs %s errno=%d\n", FRAME_RAM, errno);
        return;
    }
    chmod(FRAME_RAM, 0777);
    grab_log("tmpfs %s\n", FRAME_RAM);
}

int main(void) {
    signal(SIGHUP, SIG_IGN);
    setvbuf(stderr, nullptr, _IONBF, 0);
    grab_log("camd_grab start\n");
    ensure_ram();
    for (int id = 0; id < 10; id++) {
        char path[128];
        snprintf(path, sizeof(path), "/data/local/tmp/camd-uyvy-%d", id);
        unlink(path);
        snprintf(path, sizeof(path), "/data/local/tmp/camd-frame-%d.bin", id);
        unlink(path);
    }
    if (init_client() != 0) return 1;
    int ids[MAX_CAMERAS];
    int divisors[MAX_CAMERAS];
    int count = 0;
    long long last_beat_ms = -1000000;
    long long last_desired_ms = -1000000;
    long long last_stats_ms = now_ms();
    while (1) {
        long long now = now_ms();
        if (now - last_beat_ms >= 1000) {
            beat();
            last_beat_ms = now;
        }
        if (now - last_stats_ms >= COPY_STATS_MS) {
            log_copy_stats(now - last_stats_ms);
            last_stats_ms = now;
        }
        if (now - last_desired_ms >= 250) {
            count = read_desired(ids, divisors);
            last_desired_ms = now;
        }
        int want[10] = { 0 };
        int want_divisor[10] = { 0 };
        int group_wanted = 0;
        for (int n = 0; n < count; n++) {
            if (!known_id(ids[n])) continue;
            want[ids[n]] = 1;
            want_divisor[ids[n]] = divisors[n];
            if (avm_group(ids[n])) group_wanted = 1;
        }
        int need[10];
        for (int id = 0; id < 10; id++) need[id] = want[id] || (group_wanted && avm_group(id));
        for (int id = 0; id < 10; id++) {
            if (!open_cameras[id] || need[id]) continue;
            char path[128];
            snprintf(path, sizeof(path), FRAME_RAM "/camd-uyvy-%d", id);
            unlink(path);
            release_camera(open_cameras[id]);
            open_cameras[id] = nullptr;
            grab_log("close %d\n", id);
        }
        for (int id = 0; id < 10; id++) {
            if (!need[id] || open_cameras[id] || next_try[id] > now) continue;
            Camera* opened = open_camera(id);
            grab_log("open %d -> %s%s\n", id, opened ? "ok" : "fail", want[id] ? "" : " (held for the AVM group)");
            if (opened) open_cameras[id] = opened;
            else next_try[id] = now + 2000;
        }
        for (int id = 0; id < 10; id++) {
            Camera* camera = open_cameras[id];
            if (!camera) continue;
            camera->publish = want[id];
            camera->divisor = want_divisor[id];
        }
        int got = 0;
        for (int id = 0; id < 10; id++) {
            if (!open_cameras[id] || !open_cameras[id]->handle) continue;
            int grabbed = grab(open_cameras[id]);
            if (grabbed > 0) got = 1;
            if (grabbed < 0) {
                release_camera(open_cameras[id]);
                open_cameras[id] = nullptr;
            }
        }
        // An input that went silent (stock AVM grabbed it back, ais_server restart) is
        // reopened instead of leaving the window on its last frame forever. A held AVM
        // input does not count; a shown one takes its whole group down and back up, since
        // reopening one of them alone would restart the links of the other three.
        now = now_ms();
        for (int id = 0; id < 10; id++) {
            Camera* camera = open_cameras[id];
            if (!camera || !camera->publish || now - camera->last_frame_ms < STALL_REOPEN_MS) continue;
            int stalls = stall_count[id] < 4 ? stall_count[id] : 3;
            long long retry_ms = STALL_RETRY_MS[stalls];
            stall_count[id] += 1;
            grab_log("stall %d: no frames for %lld ms (frame_no=%u, uniform run %d), reopen%s in %lld ms\n", id,
                     now - camera->last_frame_ms, camera->frame_no, camera->uniform_run,
                     avm_group(id) ? " AVM group" : "", retry_ms);
            ALOGI("stall %d: reopen", id);
            for (int other = 0; other < 10; other++) {
                if (other != id && !(avm_group(id) && avm_group(other))) continue;
                if (!open_cameras[other]) continue;
                release_camera(open_cameras[other]);
                open_cameras[other] = nullptr;
                next_try[other] = now + retry_ms;
            }
        }
        long long idle_us = (got || count > 0) ? 4000 : 200000;
        usleep((useconds_t)idle_us);
    }
}
