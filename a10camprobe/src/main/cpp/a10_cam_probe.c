#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <linux/videodev2.h>
#include <poll.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>

#define MAX_NODES 32
#define MAX_BUFS 4

static FILE *report;

static void say(const char *fmt, ...) {
    va_list ap;
    va_start(ap, fmt);
    vfprintf(report, fmt, ap);
    va_end(ap);
    fputc('\n', report);
    fflush(report);
}

static void fourcc(unsigned f, char out[5]) {
    out[0] = (char)(f & 0xff);
    out[1] = (char)((f >> 8) & 0xff);
    out[2] = (char)((f >> 16) & 0xff);
    out[3] = (char)((f >> 24) & 0xff);
    out[4] = 0;
}

static void list_holders(void) {
    DIR *proc = opendir("/proc");
    if (!proc) {
        say("holders: cannot open /proc: %s", strerror(errno));
        return;
    }
    say("holders:");
    struct dirent *ent;
    int found = 0;
    while ((ent = readdir(proc)) != NULL) {
        if (ent->d_name[0] < '0' || ent->d_name[0] > '9') continue;
        char fd_dir[64];
        snprintf(fd_dir, sizeof(fd_dir), "/proc/%s/fd", ent->d_name);
        DIR *fds = opendir(fd_dir);
        if (!fds) continue;
        struct dirent *fd;
        while ((fd = readdir(fds)) != NULL) {
            char link[80];
            char target[128];
            snprintf(link, sizeof(link), "%s/%s", fd_dir, fd->d_name);
            ssize_t n = readlink(link, target, sizeof(target) - 1);
            if (n <= 0) continue;
            target[n] = 0;
            if (strncmp(target, "/dev/video", 10) != 0) continue;
            char cmd_path[64];
            char cmd[128];
            snprintf(cmd_path, sizeof(cmd_path), "/proc/%s/cmdline", ent->d_name);
            int cfd = open(cmd_path, O_RDONLY);
            ssize_t cn = cfd >= 0 ? read(cfd, cmd, sizeof(cmd) - 1) : -1;
            if (cfd >= 0) close(cfd);
            if (cn <= 0) strcpy(cmd, "?");
            else cmd[cn] = 0;
            say("  pid %s %s -> %s", ent->d_name, cmd, target);
            found = 1;
        }
        closedir(fds);
    }
    closedir(proc);
    if (!found) say("  none");
}

static int node_held(int node) {
    DIR *proc = opendir("/proc");
    if (!proc) return 0;
    char needle[32];
    snprintf(needle, sizeof(needle), "/dev/video%d", node);
    struct dirent *ent;
    int held = 0;
    while (!held && (ent = readdir(proc)) != NULL) {
        if (ent->d_name[0] < '0' || ent->d_name[0] > '9') continue;
        char fd_dir[64];
        snprintf(fd_dir, sizeof(fd_dir), "/proc/%s/fd", ent->d_name);
        DIR *fds = opendir(fd_dir);
        if (!fds) continue;
        struct dirent *fd;
        while ((fd = readdir(fds)) != NULL) {
            char link[80];
            char target[128];
            snprintf(link, sizeof(link), "%s/%s", fd_dir, fd->d_name);
            ssize_t n = readlink(link, target, sizeof(target) - 1);
            if (n <= 0) continue;
            target[n] = 0;
            if (strcmp(target, needle) == 0) {
                held = 1;
                break;
            }
        }
        closedir(fds);
    }
    closedir(proc);
    return held;
}

static uint8_t clamp8(int v) {
    if (v < 0) return 0;
    if (v > 255) return 255;
    return (uint8_t)v;
}

static void write_bmp(const char *path, const uint8_t *uyvy, int w, int h, int stride) {
    int row = w * 3;
    int pad = (4 - (row % 4)) % 4;
    int img = (row + pad) * h;
    FILE *f = fopen(path, "wb");
    if (!f) {
        say("  bmp open failed %s: %s", path, strerror(errno));
        return;
    }
    uint8_t hdr[54];
    memset(hdr, 0, sizeof(hdr));
    hdr[0] = 'B';
    hdr[1] = 'M';
    uint32_t size = 54 + (uint32_t)img;
    memcpy(hdr + 2, &size, 4);
    hdr[10] = 54;
    hdr[14] = 40;
    memcpy(hdr + 18, &w, 4);
    int neg_h = -h;
    memcpy(hdr + 22, &neg_h, 4);
    hdr[26] = 1;
    hdr[28] = 24;
    fwrite(hdr, 1, 54, f);
    uint8_t *line = malloc((size_t)(row + pad));
    if (!line) {
        fclose(f);
        return;
    }
    for (int y = 0; y < h; y++) {
        const uint8_t *src = uyvy + y * stride;
        for (int x = 0; x < w; x += 2) {
            int u = src[0] - 128;
            int y0 = src[1];
            int v = src[2] - 128;
            int y1 = src[3];
            src += 4;
            int r0 = y0 + ((359 * v) >> 8);
            int g0 = y0 - ((88 * u + 183 * v) >> 8);
            int b0 = y0 + ((454 * u) >> 8);
            int r1 = y1 + ((359 * v) >> 8);
            int g1 = y1 - ((88 * u + 183 * v) >> 8);
            int b1 = y1 + ((454 * u) >> 8);
            line[x * 3 + 0] = clamp8(b0);
            line[x * 3 + 1] = clamp8(g0);
            line[x * 3 + 2] = clamp8(r0);
            line[x * 3 + 3] = clamp8(b1);
            line[x * 3 + 4] = clamp8(g1);
            line[x * 3 + 5] = clamp8(r1);
        }
        memset(line + row, 0, (size_t)pad);
        fwrite(line, 1, (size_t)(row + pad), f);
    }
    free(line);
    fclose(f);
}

struct grab_result {
    int ok;
    int width;
    int height;
    int stride;
    unsigned format;
    size_t bytes;
};

static int try_capture(int node, unsigned pixfmt, int width, int height, const char *dir, struct grab_result *out) {
    char path[32];
    snprintf(path, sizeof(path), "/dev/video%d", node);
    int fd = open(path, O_RDWR | O_NONBLOCK);
    if (fd < 0) {
        say("  video%d open %s: %s", node, path, strerror(errno));
        return -1;
    }
    struct v4l2_format fmt;
    memset(&fmt, 0, sizeof(fmt));
    fmt.type = V4L2_BUF_TYPE_VIDEO_CAPTURE;
    fmt.fmt.pix.width = (unsigned)width;
    fmt.fmt.pix.height = (unsigned)height;
    fmt.fmt.pix.pixelformat = pixfmt;
    fmt.fmt.pix.field = V4L2_FIELD_NONE;
    if (ioctl(fd, VIDIOC_S_FMT, &fmt) < 0) {
        close(fd);
        return -1;
    }
    if (fmt.fmt.pix.pixelformat != pixfmt || fmt.fmt.pix.width == 0 || fmt.fmt.pix.height == 0) {
        close(fd);
        return -1;
    }
    struct v4l2_requestbuffers req;
    memset(&req, 0, sizeof(req));
    req.count = MAX_BUFS;
    req.type = V4L2_BUF_TYPE_VIDEO_CAPTURE;
    req.memory = V4L2_MEMORY_MMAP;
    if (ioctl(fd, VIDIOC_REQBUFS, &req) < 0 || req.count < 1) {
        say("  video%d REQBUFS %dx%d: %s", node, width, height, strerror(errno));
        close(fd);
        return -1;
    }
    void *maps[MAX_BUFS];
    size_t lens[MAX_BUFS];
    memset(maps, 0, sizeof(maps));
    for (unsigned i = 0; i < req.count && i < MAX_BUFS; i++) {
        struct v4l2_buffer buf;
        memset(&buf, 0, sizeof(buf));
        buf.type = V4L2_BUF_TYPE_VIDEO_CAPTURE;
        buf.memory = V4L2_MEMORY_MMAP;
        buf.index = i;
        if (ioctl(fd, VIDIOC_QUERYBUF, &buf) < 0) {
            say("  video%d QUERYBUF: %s", node, strerror(errno));
            close(fd);
            return -1;
        }
        maps[i] = mmap(NULL, buf.length, PROT_READ | PROT_WRITE, MAP_SHARED, fd, buf.m.offset);
        lens[i] = buf.length;
        if (maps[i] == MAP_FAILED) {
            say("  video%d mmap: %s", node, strerror(errno));
            close(fd);
            return -1;
        }
        if (ioctl(fd, VIDIOC_QBUF, &buf) < 0) {
            say("  video%d QBUF: %s", node, strerror(errno));
            close(fd);
            return -1;
        }
    }
    int type = V4L2_BUF_TYPE_VIDEO_CAPTURE;
    if (ioctl(fd, VIDIOC_STREAMON, &type) < 0) {
        say("  video%d STREAMON %ux%u: %s", node, fmt.fmt.pix.width, fmt.fmt.pix.height, strerror(errno));
        close(fd);
        return -1;
    }
    struct pollfd pfd = { .fd = fd, .events = POLLIN };
    int pr = poll(&pfd, 1, 800);
    struct v4l2_buffer buf;
    memset(&buf, 0, sizeof(buf));
    buf.type = V4L2_BUF_TYPE_VIDEO_CAPTURE;
    buf.memory = V4L2_MEMORY_MMAP;
    int got = pr > 0 && ioctl(fd, VIDIOC_DQBUF, &buf) == 0;
    if (!got) {
        say("  video%d no frame %ux%u poll=%d: %s", node, fmt.fmt.pix.width, fmt.fmt.pix.height, pr, strerror(errno));
    } else {
        char raw_path[256];
        char bmp_path[256];
        snprintf(raw_path, sizeof(raw_path), "%s/video%d.uyvy", dir, node);
        snprintf(bmp_path, sizeof(bmp_path), "%s/video%d.bmp", dir, node);
        FILE *raw = fopen(raw_path, "wb");
        if (raw) {
            fwrite(maps[buf.index], 1, buf.bytesused ? buf.bytesused : lens[buf.index], raw);
            fclose(raw);
        }
        int stride = (int)fmt.fmt.pix.bytesperline;
        if (stride <= 0) stride = (int)fmt.fmt.pix.width * 2;
        if (pixfmt == V4L2_PIX_FMT_UYVY) {
            write_bmp(bmp_path, maps[buf.index], (int)fmt.fmt.pix.width, (int)fmt.fmt.pix.height, stride);
        }
        out->ok = 1;
        out->width = (int)fmt.fmt.pix.width;
        out->height = (int)fmt.fmt.pix.height;
        out->stride = stride;
        out->format = fmt.fmt.pix.pixelformat;
        out->bytes = buf.bytesused ? buf.bytesused : lens[buf.index];
        say("  video%d FRAME %dx%d stride=%d bytes=%zu file=%s", node, out->width, out->height, stride, out->bytes, raw_path);
    }
    ioctl(fd, VIDIOC_STREAMOFF, &type);
    for (unsigned i = 0; i < req.count && i < MAX_BUFS; i++) {
        if (maps[i] && maps[i] != MAP_FAILED) munmap(maps[i], lens[i]);
    }
    close(fd);
    return got ? 0 : -1;
}

static void probe_node(int node, const char *dir) {
    char path[32];
    snprintf(path, sizeof(path), "/dev/video%d", node);
    int fd = open(path, O_RDWR | O_NONBLOCK);
    if (fd < 0) {
        say("video%d open: %s", node, strerror(errno));
        return;
    }
    struct v4l2_capability cap;
    memset(&cap, 0, sizeof(cap));
    if (ioctl(fd, VIDIOC_QUERYCAP, &cap) < 0) {
        say("video%d QUERYCAP: %s", node, strerror(errno));
        close(fd);
        return;
    }
    say("video%d driver=%s card=%s", node, cap.driver, cap.card);
    int sizes[16][2];
    int size_count = 0;
    for (int i = 0; i < 16; i++) {
        struct v4l2_frmsizeenum fs;
        memset(&fs, 0, sizeof(fs));
        fs.index = (unsigned)i;
        fs.pixel_format = V4L2_PIX_FMT_UYVY;
        if (ioctl(fd, VIDIOC_ENUM_FRAMESIZES, &fs) < 0) break;
        if (fs.type == V4L2_FRMSIZE_TYPE_DISCRETE && fs.discrete.width > 0 && fs.discrete.height > 0) {
            sizes[size_count][0] = (int)fs.discrete.width;
            sizes[size_count][1] = (int)fs.discrete.height;
            say("  size %dx%d", sizes[size_count][0], sizes[size_count][1]);
            size_count++;
        }
    }
    close(fd);
    if (node_held(node)) {
        say("  video%d skip capture, node is held", node);
        return;
    }
    static const int fallback[][2] = {
        {1280, 720}, {1280, 800}, {1280, 960}, {1920, 1080},
        {2560, 720}, {2560, 960}, {5120, 720}, {5120, 960}, {5120, 1440},
    };
    if (size_count == 0) {
        for (int i = 0; i < (int)(sizeof(fallback) / sizeof(fallback[0])); i++) {
            sizes[size_count][0] = fallback[i][0];
            sizes[size_count][1] = fallback[i][1];
            size_count++;
        }
    }
    unsigned formats[] = { V4L2_PIX_FMT_UYVY, V4L2_PIX_FMT_YUYV };
    for (unsigned fi = 0; fi < 2; fi++) {
        for (int si = 0; si < size_count; si++) {
            struct grab_result result;
            memset(&result, 0, sizeof(result));
            if (try_capture(node, formats[fi], sizes[si][0], sizes[si][1], dir, &result) == 0) return;
        }
    }
    say("  video%d no frame", node);
}

static void run_cmd(const char *cmd) {
    say("cmd %s", cmd);
    int rc = system(cmd);
    say("  exit %d", rc);
}

int main(int argc, char **argv) {
    if (argc < 3) {
        fprintf(stderr, "usage: a10_cam_probe <report.txt> <frame-dir>\n");
        return 2;
    }
    mkdir(argv[2], 0777);
    report = fopen(argv[1], "w");
    if (!report) {
        fprintf(stderr, "report: %s\n", strerror(errno));
        return 1;
    }
    time_t now = time(NULL);
    say("a10 camera probe");
    say("time %ld", (long)now);
    say("uid %d", getuid());
    list_holders();

    int held_before = node_held(28) || node_held(29);
    say("pass 1, avm nodes held=%d", held_before);
    for (int node = 20; node <= 29; node++) probe_node(node, argv[2]);

    say("stop stock AVM app");
    run_cmd("am force-stop com.adayo.app.avm");
    sleep(2);
    list_holders();
    say("pass 2, after force-stop");
    for (int node = 20; node <= 29; node++) probe_node(node, argv[2]);

    say("restore stock AVM app");
    run_cmd("am start -n com.adayo.app.avm/com.adayo.avm.ui.AvmActivity");
    say("done");
    fclose(report);
    return 0;
}
