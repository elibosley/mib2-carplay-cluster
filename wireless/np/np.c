/* SPDX-License-Identifier: GPL-3.0-or-later
 *
 * libwlcp_np.so: what a wireless CarPlay phone is playing, for the menus (wireless/look, Live.track).
 *
 * Loaded into wlcpd with LD_PRELOAD by wlcp-guard (port/card.py), which also gives wlcpd "send_subscriptions = yes": wlcpd then
 * asks the phone for now playing (0x5000) and the phone sends NowPlayingUpdate (0x5001) on the session link, the iAP2 link
 * inside the AirPlay session (airplayd -> wlcpd, TCP port 57343). wlcpd logs only the shape of those messages.
 *
 * This library wraps read(): after wlcpd's own read of the session link has returned, it looks at the same bytes, as wlcpd's
 * iap2_link_input() frames them (FF 5A, length, header and payload checksums), and takes title, artist, album, the app's name and
 * the playback status out of each NowPlayingUpdate. It changes no byte and sends nothing: what wlcpd reads is what it got.
 * It writes /ramdisk/wlcp/nowplaying (through .tmp and rename) when something changed, and removes it when the session link
 * closes. Values are never logged.
 *
 * NowPlayingUpdate (as wlcpd asks for it, iap2_carplay.c): parameter 0 the media item's attributes (1 title, 4 duration in ms,
 * 6 album, 12 artist, 26 artwork), parameter 1 the playback's (0 status, 1 elapsed ms, 7 the app's name). An update carries
 * what changed: values not in it stay.
 */
#ifdef NP_TEST
#define _GNU_SOURCE
#include <dlfcn.h>
#include <fcntl.h>
#include <stdio.h>
#include <string.h>
#include <unistd.h>
typedef unsigned char u8;
typedef unsigned int u32;
#else
typedef unsigned char u8;
typedef unsigned int u32;
typedef unsigned int size_t;
typedef int ssize_t;
#define O_WRONLY 1
#define O_APPEND 0x0008
#define O_CREAT 0x0100
#define O_TRUNC 0x0200
#define RTLD_NEXT ((void *)-3)
extern void *dlsym(void *handle, const char *name);
extern int open(const char *path, int flags, ...);
extern ssize_t write(int fd, const void *buf, size_t n);
extern int close(int fd);
extern int rename(const char *from, const char *to);
extern int unlink(const char *path);
extern int snprintf(char *s, size_t n, const char *fmt, ...);
extern void *memmove(void *d, const void *s, size_t n);
extern int getpid(void);
#endif

#define EXPORT __attribute__((visibility("default")))

#define SESSION_PORT 57343 /* wlcpd's session_port, as the card's wlcpd.conf has it */
#define BUF 66000          /* one link packet at most (the length field is 16 bits) */
#define TEXT 256

#ifdef NP_TEST
static const char *out_path = "/tmp/np-test/nowplaying", *tmp_path = "/tmp/np-test/nowplaying.tmp",
                  *log_path = "/tmp/np-test/np.log";
#else
static const char *out_path = "/ramdisk/wlcp/nowplaying", *tmp_path = "/ramdisk/wlcp/nowplaying.tmp",
                  *log_path = "/ramdisk/wlcp/np.log";
#endif

static u8 rx[BUF];
static u32 rx_len, updates, logged;
static char title[TEXT], artist[TEXT], album[TEXT], app[TEXT];
static int status = -1;
static char last[6 * TEXT + 64]; /* what the file says */
static u32 duration;

static u32 be16(const u8 *p) { return ((u32)p[0] << 8) | p[1]; }

static u8 cksum(const u8 *p, u32 n)
{
    u32 s = 0;
    while (n--)
        s += *p++;
    return (u8)(0x100 - (s & 0xFF));
}

static u32 slen(const char *s)
{
    u32 n = 0;
    while (s[n])
        n++;
    return n;
}

static void say(const char *line)
{
    int fd;
    if (logged >= 40)
        return;
    logged++;
    fd = open(log_path, O_WRONLY | O_CREAT | O_APPEND, 0644);
    if (fd >= 0) {
        write(fd, line, slen(line));
        close(fd);
    }
}

/* a text value: at most TEXT-1 bytes, without its closing NUL, line breaks as blanks (the file has one value a line) */
static void text(char *to, const u8 *p, u32 n)
{
    u32 i, k = 0;
    for (i = 0; i < n && k < TEXT - 1 && p[i]; i++)
        to[k++] = p[i] == '\n' || p[i] == '\r' ? ' ' : (char)p[i];
    to[k] = 0;
}

static u32 number(const u8 *p, u32 n)
{
    u32 v = 0, i;
    for (i = 0; i < n && i < 4; i++)
        v = (v << 8) | p[i];
    return v;
}

static void put(char **at, char *end, const char *s)
{
    while (*s && *at < end)
        *(*at)++ = *s++;
}

static void publish(void)
{
    char body[6 * TEXT + 64], num[32], *at = body, *end = body + sizeof body - 1;
    int fd, ok;
    u32 n;
    put(&at, end, "v=1\ntitle=");
    put(&at, end, title);
    put(&at, end, "\nartist=");
    put(&at, end, artist);
    put(&at, end, "\nalbum=");
    put(&at, end, album);
    put(&at, end, "\napp=");
    put(&at, end, app);
    snprintf(num, sizeof num, "\nstatus=%d\nduration=%u\n", status, duration);
    put(&at, end, num);
    *at = 0;
    n = (u32)(at - body);
    for (ok = 0; last[ok] == body[ok] && body[ok]; ok++)
        ;
    if (last[ok] == body[ok])
        return; /* nothing changed */
    fd = open(tmp_path, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (fd < 0)
        return;
    ok = write(fd, body, n) == (ssize_t)n;
    close(fd);
    if (ok && rename(tmp_path, out_path) == 0) {
        for (ok = 0; body[ok]; ok++)
            last[ok] = body[ok];
        last[ok] = 0;
    } else {
        unlink(tmp_path);
    }
}

static void forget(void)
{
    title[0] = artist[0] = album[0] = app[0] = 0;
    status = -1;
    duration = 0;
    rx_len = 0;
    last[0] = 0;
    unlink(out_path);
}

static void now_playing(const u8 *p, u32 n)
{
    char line[96];
    while (n >= 4) {
        u32 len = be16(p), id = be16(p + 2), k;
        const u8 *q = p + 4;
        if (len < 4 || len > n)
            break;
        k = len - 4;
        while ((id == 0 || id == 1) && k >= 4) { /* the two groups */
            u32 il = be16(q), ii = be16(q + 2);
            if (il < 4 || il > k)
                break;
            if (id == 0 && ii == 1)
                text(title, q + 4, il - 4);
            else if (id == 0 && ii == 12)
                text(artist, q + 4, il - 4);
            else if (id == 0 && ii == 6)
                text(album, q + 4, il - 4);
            else if (id == 0 && ii == 4)
                duration = number(q + 4, il - 4);
            else if (id == 1 && ii == 0 && il == 5)
                status = q[4];
            else if (id == 1 && ii == 7)
                text(app, q + 4, il - 4);
            q += il;
            k -= il;
        }
        p += len;
        n -= len;
    }
    updates++;
    if (updates <= 3 || updates % 100 == 0) {
        snprintf(line, sizeof line, "np: NowPlayingUpdate #%u\n", updates);
        say(line);
    }
    publish();
}

/* one packet's payload: control session messages (40 40, length, id) */
static void payload(const u8 *p, u32 n)
{
    while (n >= 6 && p[0] == 0x40 && p[1] == 0x40) {
        u32 len = be16(p + 2);
        if (len < 6 || len > n)
            return;
        if (be16(p + 4) == 0x5001)
            now_playing(p + 6, len - 6);
        p += len;
        n -= len;
    }
}

static void drop(u32 k)
{
    memmove(rx, rx + k, rx_len - k);
    rx_len -= k;
}

/* the bytes of the session link, as wlcpd's iap2_link_input() frames them */
EXPORT void np_input(const u8 *b, u32 n)
{
    while (n > 0) {
        u32 k = n < BUF - rx_len ? n : BUF - rx_len, total;
        memmove(rx + rx_len, b, k);
        rx_len += k;
        b += k;
        n -= k;
        while (rx_len > 0) {
            if (rx[0] != 0xFF || (rx_len >= 2 && rx[1] != 0x5A)) {
                drop(1);
                continue;
            }
            if (rx_len < 9)
                break;
            total = be16(rx + 2);
            if (cksum(rx, 8) != rx[8] || total < 9) {
                drop(1);
                continue;
            }
            if (rx_len < total)
                break;
            if (total > 10 && cksum(rx + 9, total - 10) == rx[total - 1])
                payload(rx + 9, total - 10);
            drop(total);
        }
    }
}

EXPORT void np_closed(void)
{
    say("np: the session link closed\n");
    forget();
}

#ifndef NP_TEST
static ssize_t (*real_read)(int, void *, size_t);
static int (*real_getsockname)(int, void *, u32 *);
static int looked, link_fd = -1;

/* the session link: a TCP socket on wlcpd's side of port SESSION_PORT (QNX's sockaddr_in: length, family, port) */
static int session(int fd)
{
    u8 a[32];
    u32 n = sizeof a;
    if (!real_getsockname)
        return 0;
    if (real_getsockname(fd, a, &n) != 0 || n < 4)
        return 0;
    return a[1] == 2 && be16(a + 2) == SESSION_PORT;
}

EXPORT ssize_t read(int fd, void *buf, size_t cap)
{
    ssize_t r;
    if (!real_read) {
        real_read = (ssize_t(*)(int, void *, size_t))dlsym(RTLD_NEXT, "read");
        if (!real_read)
            return -1;
    }
    r = real_read(fd, buf, cap);
    if (r < 0)
        return r;
    if (!looked) {
        char line[64];
        looked = 1;
        real_getsockname = (int (*)(int, void *, u32 *))dlsym(RTLD_NEXT, "getsockname");
        snprintf(line, sizeof line, "np: in pid %d, getsockname %s\n", getpid(), real_getsockname ? "found" : "missing");
        say(line);
    }
    if (fd == link_fd && r == 0) {
        link_fd = -1;
        np_closed();
        return r;
    }
    if (r > 0 && session(fd)) {
        if (fd != link_fd) {
            if (link_fd >= 0)
                np_closed();
            else
                forget(); /* a file of an earlier wlcpd that ended without the link closing */
            link_fd = fd;
            rx_len = 0;
            say("np: reading the session link\n");
        }
        np_input((const u8 *)buf, (u32)r);
    }
    return r;
}
#endif
