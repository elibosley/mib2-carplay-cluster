/*
 * cpnav - CarPlay turn-by-turn route guidance for the MIB2 High (MHI2) iAP2 stack.
 *
 * Asks the iPhone for route guidance, logs what it sends, and publishes the current turn for
 * the cluster add-on (cpnav-cluster.jar, which reads it in the HMI).
 *
 * Loaded into mm-ipod with LD_PRELOAD by the /eso/bin/apps/mm-ipod launcher. mm-ipod dlopen()s
 * ipod-drvr-iap2.so (the iAP2 driver) and ipod-transport-usbdevice.so (the USB link under it).
 * When both are loaded, we:
 *   1. check that the driver is the exact build we analysed (MU1427, 740 KB, offsets below);
 *   2. put our function in the transport's "receive" slot. The driver reads that pointer from
 *      the transport's interface table for every read, so we see each byte the iPhone sends
 *      after the stock function has returned it, and change none of them;
 *   3. wrap three IdentificationInformation builders so the accessory declares a
 *      RouteGuidanceDisplayComponent (param 30) and the route guidance messages;
 *   4. add the route guidance messages to the driver's table of known messages. The driver
 *      ignores a known message it has no use for, but loses one of its 3 receive buffers for
 *      each unknown one, so without this the link to the iPhone stops after a few turns;
 *   5. once identification is accepted and authentication succeeded, send
 *      StartRouteGuidanceUpdates (0x5200);
 *   6. decode RouteGuidanceUpdate (0x5201), RouteGuidanceManeuverUpdate (0x5202) and
 *      LaneGuidanceInformation (0x5204), log them, and publish the current turn to PPS
 *      (/ramdisk/pps/cpnav/rg) for the cluster add-on (stage 2).
 *
 * Steps 2 to 4 only write pointers in writable data (.data of the two modules). The unit
 * refuses to make a module's code writable, and no file of the unit is changed.
 *
 * Safety: any mismatch means we change nothing. If the iPhone rejects the identification
 * (0x1D03), our additions are switched off before the driver retries, so CarPlay falls back
 * to the stock identification. If mm-ipod keeps dying soon after the hook goes in, the hook
 * stays out until the unit restarts (MARKER).
 *
 * Wire format and values: DiPlay (GPL-3.0, github.com/shihabal3amri/DiPlay), see
 * iap2-route-guidance-spec.md.
 */
#include "qnx.h"

#define EXPORT __attribute__((visibility("default")))

/* ---- driver build fingerprint (ipod-drvr-iap2.so from MU1427 app.img) ---- */
#define OFF_LINK_HANDLE_IAP2PKT 0x12e00u
#define OFF_IDENT_INFO_FUNCS 0xa9af0u
#define OFF_CTRL_MSG_TABLE 0xace80u
#define OFF_ADDPARAM_BLOB 0x1e2c4u
#define OFF_ADDPARAM_NODATA 0x1e13cu
#define OFF_LINK_SEND_MESSAGE 0x1165cu
#define OFF_SENDLIST_POP 0x1f198u
#define OFF_SENDLIST_PUSH 0x1ee00u
#define OFF_IDENT_SENDMSGS 0xc454u
#define OFF_IDENT_RECVMSGS 0xbd48u
#define OFF_IDENT_TSPWIFI 0xabf8u

/* ---- transport module (ipod-transport-*.so): ipod_module[8] -> interface table ---- */
#define MOD_IFACE 8
#define IF_SEND 10
#define IF_RECV 11

/* ---- driver packet layout (from packet_addparam_blob / link_send_message) ---- */
#define PKT_BASE(p) (*(u8 **)((u8 *)(p) + 24))
#define PKT_TOTAL(p) (*(u32 *)((u8 *)(p) + 28))
#define PKT_CAP(p) (*(u32 *)((u8 *)(p) + 32))
#define PKT_MSG(p) (*(u8 **)((u8 *)(p) + 36))
#define PKT_PLEN(p) (*(u16 *)((u8 *)(p) + 40))

typedef int (*ident_fn)(void *ctx, void *pkt);
typedef int (*blob_fn)(void *ctx, void *pkt, int id, const void *data, int len);
typedef int (*nodata_fn)(void *ctx, void *pkt, int id);
typedef int (*send_fn)(void *ctx, void *pkt, int msgid);
typedef void *(*pop_fn)(void *ctx);
typedef int (*push_fn)(void *ctx, void *pkt);

typedef int (*recv_fn)(void *dev, u8 *buf, int len, int timeout);

static void cpnav_on_msg(u32 id, const u8 *p, u32 len);

static recv_fn orig_recv;
static blob_fn f_blob;
static nodata_fn f_nodata;
static send_fn f_send;
static pop_fn f_pop;
static push_fn f_push;
static ident_fn orig_sendmsgs, orig_recvmsgs, orig_last;

static void *g_ctx;       /* the driver's context, from the identification builders */
static volatile u32 g_link_gen; /* counts link set-ups (SYN) */
static volatile int g_answered; /* a route guidance message came in on this link */
static u32 g_hook_msgs;   /* control messages seen, counted up to HOOK_PROVEN_MSGS */
static int g_disable_ident; /* set after IdentificationRejected */
static int g_ident_added;   /* our additions were in the last IdentificationInformation */
static int g_add_fail;
static int g_seen_accept, g_seen_auth, g_sent_start;
static u32 g_rg_updates, g_man_updates, g_lane_updates;

/* ------------------------------------------------------------------ logging */

static char g_logpath[160];
static u32 g_logbytes;
#define LOG_LIMIT (2u * 1024u * 1024u)
/* route guidance lines also written to the SD card: few, the SD write blocks the iAP2 receive
 * thread. The RAM log has them all and the log collector copies it. */
#define SD_RG_LINES 3u

static void ts(long *s, long *ms)
{
    struct timespec t;
    t.tv_sec = 0;
    t.tv_nsec = 0;
    clock_gettime(CLOCK_MONOTONIC, &t);
    *s = t.tv_sec;
    /* nsec -> ms without a division helper: (ns * 4295) >> 32 ~= ns / 1e6 */
    *ms = (long)(((u64)(u32)t.tv_nsec * 4295u) >> 32);
}

static void append(const char *path, const char *buf, int n)
{
    int fd = open(path, O_WRONLY | O_CREAT | O_APPEND, 0644);
    if (fd >= 0) {
        write(fd, buf, n);
        close(fd);
    }
}

static void vlog(int to_sd, const char *fmt, va_list ap)
{
    char buf[768];
    long s, ms;
    int n, m;
    if (g_logbytes > LOG_LIMIT)
        return;
    ts(&s, &ms);
    n = snprintf(buf, sizeof(buf), "[%5ld.%03ld] ", s, ms);
    if (n < 0)
        return;
    m = vsnprintf(buf + n, sizeof(buf) - n - 1, fmt, ap);
    if (m < 0)
        return;
    n += m;
    if (n > (int)sizeof(buf) - 2)
        n = sizeof(buf) - 2;
    buf[n++] = '\n';
    g_logbytes += n;
    append("/dev/shmem/cpnav.log", buf, n);
    if (to_sd && g_logpath[0])
        append(g_logpath, buf, n);
}

/* RAM log only: safe on the iAP2 receive path */
static void cplog(const char *fmt, ...)
{
    va_list ap;
    va_start(ap, fmt);
    vlog(0, fmt, ap);
    va_end(ap);
}

/* RAM + SD card: rare events only (install, identification, first route guidance lines) */
static void cplog_sd(const char *fmt, ...)
{
    va_list ap;
    va_start(ap, fmt);
    vlog(1, fmt, ap);
    va_end(ap);
}

static void hexdump(int to_sd, const char *tag, const u8 *p, u32 len)
{
    static const char hx[] = "0123456789abcdef";
    char buf[3 * 160 + 1];
    u32 i, n = len > 160 ? 160 : len;
    for (i = 0; i < n; i++) {
        buf[3 * i] = hx[p[i] >> 4];
        buf[3 * i + 1] = hx[p[i] & 15];
        buf[3 * i + 2] = ' ';
    }
    buf[3 * n] = 0;
    if (to_sd)
        cplog_sd("%s (%u bytes)%s %s", tag, len, len > n ? " [cut]" : "", buf);
    else
        cplog("%s (%u bytes)%s %s", tag, len, len > n ? " [cut]" : "", buf);
}

/* ------------------------------------------------------------------ helpers */

static u32 be16(const u8 *p) { return ((u32)p[0] << 8) | p[1]; }
static u32 be32(const u8 *p) { return ((u32)p[0] << 24) | ((u32)p[1] << 16) | ((u32)p[2] << 8) | p[3]; }
static u64 be64(const u8 *p) { return ((u64)be32(p) << 32) | be32(p + 4); }

/* copy a UTF-8 param into dst, dropping control characters (keeps PPS lines intact); a name
 * longer than dst is cut at a character boundary, never inside a multi-byte character */
static void getstr(char *dst, u32 cap, const u8 *p, u32 n)
{
    u32 i, j = 0, k, need;
    u8 lead;
    for (i = 0; i < n && j + 1 < cap; i++) {
        if (p[i] == 0)
            break;
        dst[j++] = (p[i] < 0x20 || p[i] == 0x7f) ? ' ' : (char)p[i];
    }
    if (i < n && p[i] != 0 && j > 0) {
        /* cut: drop the last character if it is incomplete */
        k = j - 1;
        while (k > 0 && ((u8)dst[k] & 0xc0) == 0x80)
            k--;
        lead = (u8)dst[k];
        need = lead >= 0xf0 ? 4 : lead >= 0xe0 ? 3 : lead >= 0xc0 ? 2 : 1;
        if (j - k < need)
            j = k;
    }
    dst[j] = 0;
}

/* ------------------------------------------------------------------ identification */

/* RouteGuidanceDisplayComponent (IdentificationInformation param 30). The values are those of
 * MHI2-Carplay-Maps for MU1427 (github.com/tomasz-twardzicki/MHI2-Carplay-Maps): an iPhone
 * accepted them through this same driver. */
#define COMPONENT_ID 0x00, 0x10
static const u8 rg_component[] = {
    0x00, 0x06, 0x00, 0x00, COMPONENT_ID,                       /* 0 Identifier */
    0x00, 0x22, 0x00, 0x01, 'R', 'o', 'u', 't', 'e', 'G', 'u', 'i', 'd', 'a', 'n', 'c', 'e',
    'D', 'i', 's', 'p', 'l', 'a', 'y', 'C', 'o', 'm', 'p', 'o', 'n', 'e', 'n', 't', 0x00, /* 1 Name */
    0x00, 0x06, 0x00, 0x02, 0x01, 0x00,                         /* 2 MaxCurrentRoadNameLength 256 */
    0x00, 0x06, 0x00, 0x03, 0x01, 0x00,                         /* 3 MaxDestinationNameLength 256 */
    0x00, 0x06, 0x00, 0x04, 0x01, 0x00,                         /* 4 MaxAfterManeuverRoadNameLength 256 */
    0x00, 0x06, 0x00, 0x05, 0x01, 0x00,                         /* 5 MaxManeuverDescriptionLength 256 */
    0x00, 0x06, 0x00, 0x06, 0x00, 0x06,                         /* 6 MaxGuidanceManeuverStorageCapacity 6 */
    0x00, 0x06, 0x00, 0x07, 0x01, 0x00,                         /* 7 MaxLaneGuidanceDescriptionLength 256 */
    0x00, 0x06, 0x00, 0x08, 0x00, 0x06,                         /* 8 MaxLaneGuidanceStorageCapacity 6 */
};
static const u8 ids_sent[] = {0x52, 0x00, 0x52, 0x03};             /* Start/StopRouteGuidanceUpdates */
static const u8 ids_recv[] = {0x52, 0x01, 0x52, 0x02, 0x52, 0x04}; /* RG update, maneuver, lane */

/* Append bytes to the payload of the parameter the original builder just added. */
static int extend_last_param(void *ctx, void *pkt, u32 before, u32 pid, const u8 *add, u32 n)
{
    u32 after = PKT_PLEN(pkt);
    u8 *msg = PKT_MSG(pkt);
    u8 *hp;
    u32 plen;
    if (after == before)
        return f_blob(ctx, pkt, (int)pid, add, (int)n) == 0 ? 0 : -1;
    if (!msg || after < before + 4)
        return -2;
    hp = msg + 6 + before;
    plen = be16(hp);
    if (be16(hp + 2) != pid || before + plen != after)
        return -3;
    if (PKT_CAP(pkt) < 20u + after + n)
        return -4;
    memcpy(msg + 6 + after, add, n);
    plen += n;
    hp[0] = (u8)(plen >> 8);
    hp[1] = (u8)plen;
    PKT_PLEN(pkt) = (u16)(after + n);
    PKT_TOTAL(pkt) += n;
    return 0;
}

static int my_sendmsgs(void *ctx, void *pkt)
{
    u32 before = PKT_PLEN(pkt);
    int r = orig_sendmsgs(ctx, pkt), e;
    g_ctx = ctx;
    g_ident_added = 0;
    g_add_fail = 0;
    if (r == -1 || g_disable_ident)
        return r;
    e = extend_last_param(ctx, pkt, before, 6, ids_sent, sizeof(ids_sent));
    if (e) {
        g_add_fail = 1;
        cplog_sd("ident: could not extend param 6 (%d)", e);
    }
    return r;
}

static int my_recvmsgs(void *ctx, void *pkt)
{
    u32 before = PKT_PLEN(pkt);
    int r = orig_recvmsgs(ctx, pkt), e;
    if (r == -1 || g_disable_ident || g_add_fail)
        return r;
    e = extend_last_param(ctx, pkt, before, 7, ids_recv, sizeof(ids_recv));
    if (e) {
        g_add_fail = 1;
        cplog_sd("ident: could not extend param 7 (%d)", e);
    }
    return r;
}

static int my_last(void *ctx, void *pkt)
{
    int r = orig_last(ctx, pkt);
    if (r == -1 || g_disable_ident || g_add_fail)
        return r;
    if (f_blob(ctx, pkt, 30, rg_component, sizeof(rg_component)) == 0) {
        g_ident_added = 1;
        cplog_sd("ident: declared RouteGuidanceDisplayComponent and messages 5200/5203 out, 5201/5202/5204 in");
    } else {
        cplog_sd("ident: could not add param 30");
    }
    return r;
}

/* ------------------------------------------------------------------ outgoing */

static void send_start(void *ctx)
{
    static const u8 comp_id[] = {COMPONENT_ID};
    void *pkt;
    int r;
    pkt = f_pop(ctx);
    if (!pkt) {
        cplog_sd("start: no free packet");
        return;
    }
    /* with the app's name (1), whether it supports guidance (2) and exit information (3) */
    if (f_blob(ctx, pkt, 0, comp_id, 2) || f_nodata(ctx, pkt, 1) || f_nodata(ctx, pkt, 2) ||
        f_nodata(ctx, pkt, 3)) {
        cplog_sd("start: could not build 0x5200");
        f_push(ctx, pkt);
        return;
    }
    r = f_send(ctx, pkt, 0x5200);
    f_push(ctx, pkt);
    cplog_sd("tx 5200 StartRouteGuidanceUpdates -> %d", r);
}

/* The driver holds its link lock while it reads, and a send takes that lock and then waits for
 * an ACK that the reading thread has to receive. So the start request gets its own thread. The
 * delay lets the driver handle AuthenticationSucceeded first. */
#define START_DELAY_US 500000u
/* The iPhone answers with its route state. A request it gets while it restores a route can go
 * unanswered (seen in github.com/luka-dev/mib2q-carplay-rgi), so ask again until an
 * answer comes: five times quickly, then every half minute for five minutes. */
#ifndef START_QUICK_US
#define START_QUICK_US 2000000u
#endif
#define START_SLOW_US 30000000u
#define START_QUICK 5u
#define START_TRIES 15u

static void *start_thread(void *gen)
{
    u32 i;
    usleep(START_DELAY_US);
    for (i = 0; i < START_TRIES && (u32)gen == g_link_gen && !g_answered; i++) {
        send_start(g_ctx);
        usleep(i < START_QUICK ? START_QUICK_US : START_SLOW_US);
    }
    if (i == START_TRIES && (u32)gen == g_link_gen && !g_answered)
        cplog_sd("start: no answer to %u requests", i);
    return 0;
}

static void maybe_start(void)
{
    pthread_t t;
    int e;
    if (!g_seen_accept || !g_seen_auth || g_sent_start || !g_ident_added || g_disable_ident || !g_ctx)
        return;
    g_sent_start = 1;
    e = pthread_create(&t, 0, start_thread, (void *)g_link_gen);
    if (e)
        cplog_sd("start: no thread (%d)", e);
}

/* ------------------------------------------------------------------ route guidance state */

struct maneuver {
    int valid;
    u32 index;
    u32 type;
    int side;  /* 0 right-hand traffic, 1 left-hand, -1 not sent */
    int angle; /* exit angle: 0 straight on, 90 right, -90 left, +-180 back; NO_ANGLE not sent */
    char road[96];
    char exit[32]; /* exit number or name on the signs */
};
#define NO_ANGLE 1000
static struct maneuver g_man[16];

/* Lane guidance. The iPhone sends lane sets ahead, each under an index (0x5204 parameter 1); the
 * route update says which one to show (0x5201 parameter 16) and whether to (18). A set is kept as
 * the text the cluster add-on reads, lanes separated by ';':
 *   position,status,highlight angle (1000: not sent),exit angles separated by '/'
 * WirelessRoute builds the same text over Wi-Fi. */
#define LANE_SETS 6
#define LANE_TEXT 320
#define LANE_MAX 16
#define LANE_ANGLES 8
static struct {
    int valid;
    u32 index;
    u32 age;
    char text[LANE_TEXT];
} g_lane[LANE_SETS];
static u32 g_lane_serial;
static int g_lane_sel = -1, g_lane_show;

static void forget_lanes(void)
{
    memset(g_lane, 0, sizeof(g_lane));
    g_lane_sel = -1;
    g_lane_show = 0;
}

static const char *lanes_shown(void)
{
    int i;
    if (!g_lane_show || g_lane_sel < 0)
        return "";
    for (i = 0; i < LANE_SETS; i++)
        if (g_lane[i].valid && g_lane[i].index == (u32)g_lane_sel)
            return g_lane[i].text;
    return "";
}

static struct {
    int state;       /* RouteGuidanceState, -1 unknown */
    u32 dist_next;   /* metres to next maneuver */
    u32 dist_dest;   /* metres to destination */
    u64 time_dest;   /* seconds to destination */
    u64 eta;         /* unix seconds */
    int cur_index;   /* first entry of current maneuver list, -1 none */
    int then_index;  /* second entry: the turn right after it, -1 none */
    char road[96];   /* current road */
    char source[64]; /* navigation app */
    u32 seq;
    int have_next, have_dest, have_time; /* dist_next, dist_dest, time_dest were sent */
    int dist_index;  /* maneuver that dist_next belongs to, -1 none yet */
} g_rg = {-1, 0, 0, 0, 0, -1, -1, "", "", 0, 0, 0, 0, -1};

/* nothing of a finished route may show when the next one starts */
static void forget_route(void)
{
    g_rg.cur_index = g_rg.then_index = -1;
    g_rg.dist_index = -1;
    g_rg.have_next = g_rg.have_dest = g_rg.have_time = 0;
}

/* the process that published last: only it may publish "route over" when it exits */
static int g_owner_pid;

static struct maneuver *find_man(u32 index)
{
    struct maneuver *m = &g_man[index & 15];
    return (m->valid && m->index == index) ? m : 0;
}

static void publish(void)
{
    char buf[1200];
    struct maneuver *m = g_rg.cur_index >= 0 ? find_man((u32)g_rg.cur_index) : 0;
    struct maneuver *t = g_rg.then_index >= 0 ? find_man((u32)g_rg.then_index) : 0;
    int fd, n;
    g_rg.seq++;
    g_owner_pid = getpid();
    n = snprintf(buf, sizeof(buf),
                 "seq:n:%u\npid:n:%d\nstate:n:%d\nactive:n:%d\nman_index:n:%d\nman_type:n:%d\nside:n:%d\n"
                 "angle:n:%d\ndist_next:n:%lld\ndist_dest:n:%lld\ntime_dest:n:%lld\neta:n:%llu\n"
                 "then_type:n:%d\nthen_angle:n:%d\n"
                 "road::%s\nnext_road::%s\nexit::%s\nsource::%s\nlanes::%s\n",
                 g_rg.seq, g_owner_pid, g_rg.state,
                 (g_rg.state == 1 || g_rg.state >= 3) ? 1 : 0,
                 g_rg.cur_index, m ? (int)m->type : -1, m ? m->side : -1, m ? m->angle : NO_ANGLE,
                 g_rg.have_next ? (long long)g_rg.dist_next : -1LL,
                 g_rg.have_dest ? (long long)g_rg.dist_dest : -1LL,
                 g_rg.have_time ? (long long)g_rg.time_dest : -1LL, g_rg.eta,
                 t ? (int)t->type : -1, t ? t->angle : NO_ANGLE,
                 g_rg.road, m ? m->road : "", m ? m->exit : "", g_rg.source, lanes_shown());
    if (n <= 0)
        return;
    if (n >= (int)sizeof(buf))
        n = sizeof(buf) - 1; /* snprintf cut it; never write the NUL */
    mkdir("/ramdisk/pps/cpnav", 0777);
    fd = open("/ramdisk/pps/cpnav/rg", O_WRONLY | O_CREAT, 0666);
    if (fd >= 0) {
        write(fd, buf, n);
        close(fd);
    }
}

static void on_rg_update(const u8 *p, u32 len)
{
    u32 off = 0;
    char extra[200];
    int xe = 0, was = g_rg.state, new_dist = 0;
    extra[0] = 0;
    g_rg_updates++;
    while (off + 4 <= len) {
        u32 plen = be16(p + off), pid = be16(p + off + 2), n;
        const u8 *v = p + off + 4;
        if (plen < 4 || off + plen > len)
            break;
        n = plen - 4;
        switch (pid) {
        case 0x01: if (n >= 1) g_rg.state = v[0]; break;
        case 0x03: getstr(g_rg.road, sizeof(g_rg.road), v, n); break;
        case 0x05: if (n >= 8) g_rg.eta = be64(v); break;
        case 0x06: if (n >= 8) { g_rg.time_dest = be64(v); g_rg.have_time = 1; } break;
        case 0x07: if (n >= 4) { g_rg.dist_dest = be32(v); g_rg.have_dest = 1; } break;
        case 0x0a: if (n >= 4) { g_rg.dist_next = be32(v); g_rg.have_next = new_dist = 1; } break;
        case 0x0d:
            g_rg.cur_index = n >= 2 ? (int)be16(v) : -1;
            g_rg.then_index = n >= 4 ? (int)be16(v + 2) : -1;
            break;
        case 0x10: g_lane_sel = n >= 2 ? (int)be16(v) : -1; break;
        case 0x12: if (n >= 1) g_lane_show = v[0] != 0; break;
        case 0x13: getstr(g_rg.source, sizeof(g_rg.source), v, n); break;
        default:
            if (xe < (int)sizeof(extra) - 16)
                xe += snprintf(extra + xe, sizeof(extra) - xe, " %x:%u", pid, n);
        }
        off += plen;
    }
    if (g_rg.cur_index >= 0) {
        /* the distance to the turn just passed says nothing about the next one */
        if (g_rg.dist_index >= 0 && g_rg.cur_index != g_rg.dist_index && !new_dist)
            g_rg.have_next = 0;
        g_rg.dist_index = g_rg.cur_index;
    }
    if (g_rg.state == 0 || g_rg.state == 2) {
        forget_route();
        /* its maneuvers too, in case the next route reuses their indexes; only when the
         * route ends here, since the next route's maneuvers may arrive before its first 0x5201 */
        if (was != 0 && was != 2) {
            memset(g_man, 0, sizeof(g_man));
            forget_lanes();
        }
    }
    (g_rg_updates <= SD_RG_LINES ? cplog_sd : cplog)("rx 5201 RG state=%d next=%um dest=%um t=%llus man=%d,%d road='%s' app='%s' other:%s",
         g_rg.state, g_rg.dist_next, g_rg.dist_dest, g_rg.time_dest, g_rg.cur_index, g_rg.then_index,
         g_rg.road, g_rg.source, extra);
    if (g_rg_updates <= 40)
        hexdump(g_rg_updates <= SD_RG_LINES, "    5201 raw", p, len);
    publish();
}

static void on_maneuver(const u8 *p, u32 len)
{
    u32 off = 0;
    struct maneuver m;
    int have_index = 0, have_type = 0;
    char extra[200];
    int xe = 0;
    memset(&m, 0, sizeof(m));
    m.side = -1;
    m.angle = NO_ANGLE;
    extra[0] = 0;
    g_man_updates++;
    while (off + 4 <= len) {
        u32 plen = be16(p + off), pid = be16(p + off + 2), n;
        const u8 *v = p + off + 4;
        if (plen < 4 || off + plen > len)
            break;
        n = plen - 4;
        switch (pid) {
        case 0x01: if (n >= 2) { m.index = be16(v); have_index = 1; } break;
        case 0x03: if (n >= 1) { m.type = v[0]; have_type = 1; } break;
        case 0x04: getstr(m.road, sizeof(m.road), v, n); break;
        case 0x08: if (n >= 1) m.side = v[0]; break;
        case 0x0b:
            if (n >= 2) {
                int a = (short)be16(v);
                if (a >= -180 && a <= 180)
                    m.angle = a; /* 1000 and -1000 mean none */
            }
            break;
        case 0x0d: getstr(m.exit, sizeof(m.exit), v, n); break;
        default:
            if (xe < (int)sizeof(extra) - 16)
                xe += snprintf(extra + xe, sizeof(extra) - xe, " %x:%u", pid, n);
        }
        off += plen;
    }
    (g_man_updates <= SD_RG_LINES ? cplog_sd : cplog)("rx 5202 maneuver idx=%u type=%u side=%d angle=%d road='%s' exit='%s' other:%s",
         m.index, m.type, m.side, m.angle, m.road, m.exit, extra);
    if (g_man_updates <= 40)
        hexdump(g_man_updates <= SD_RG_LINES, "    5202 raw", p, len);
    if (have_index && have_type) {
        m.valid = 1;
        g_man[m.index & 15] = m;
        publish();
    }
}

/* One lane (a group inside 0x5204 parameter 2) appended to t; 0 if it has no position or t is full. */
static int lane_text(char *t, u32 *at, const u8 *p, u32 len)
{
    u32 off = 0, nang = 0;
    int pos = -1, status = 0, hl = NO_ANGLE, ang[LANE_ANGLES], w, i;
    while (off + 4 <= len) {
        u32 plen = be16(p + off), pid = be16(p + off + 2), n;
        const u8 *v = p + off + 4;
        if (plen < 4 || off + plen > len)
            break;
        n = plen - 4;
        if (pid == 0 && n >= 2)
            pos = (int)be16(v);
        else if (pid == 1 && n >= 1)
            status = v[0];
        else if (pid == 2 && n >= 2 && nang < LANE_ANGLES)
            ang[nang++] = (short)be16(v);
        else if (pid == 3 && n >= 2)
            hl = (short)be16(v);
        off += plen;
    }
    if (pos < 0)
        return 0;
    w = snprintf(t + *at, LANE_TEXT - *at, "%s%d,%d,%d,", *at ? ";" : "", pos, status, hl);
    if (w < 0 || *at + w >= LANE_TEXT)
        return 0;
    *at += w;
    for (i = 0; i < (int)nang; i++) {
        w = snprintf(t + *at, LANE_TEXT - *at, i ? "/%d" : "%d", ang[i]);
        if (w < 0 || *at + w >= LANE_TEXT)
            return 0;
        *at += w;
    }
    return 1;
}

static void on_lanes(const u8 *p, u32 len)
{
    u32 off = 0, at = 0, lanes = 0;
    int index = -1, ok = 1, slot = -1, i;
    char t[LANE_TEXT];
    t[0] = 0;
    while (off + 4 <= len) {
        u32 plen = be16(p + off), pid = be16(p + off + 2), n;
        const u8 *v = p + off + 4;
        if (plen < 4 || off + plen > len)
            break;
        n = plen - 4;
        if (pid == 1 && n >= 2)
            index = (int)be16(v);
        else if (pid == 2 && ok && (++lanes > LANE_MAX || !lane_text(t, &at, v, n)))
            ok = 0;
        off += plen;
    }
    if (!ok)
        t[0] = 0; /* a set that does not fit is not shown at all */
    (g_lane_updates <= SD_RG_LINES ? cplog_sd : cplog)("rx 5204 lanes index=%d count=%u%s", index, lanes, ok ? "" : " (not used)");
    if (index < 0)
        return;
    for (i = 0; i < LANE_SETS && slot < 0; i++)
        if (g_lane[i].valid && g_lane[i].index == (u32)index)
            slot = i;
    for (i = 0; i < LANE_SETS && slot < 0; i++)
        if (!g_lane[i].valid)
            slot = i;
    if (slot < 0) {
        u32 oldest = 0xffffffffu;
        for (i = 0; i < LANE_SETS; i++)
            if (g_lane[i].index != (u32)g_lane_sel && g_lane[i].age < oldest) {
                oldest = g_lane[i].age;
                slot = i;
            }
    }
    if (slot < 0)
        return;
    g_lane[slot].valid = 1;
    g_lane[slot].index = (u32)index;
    g_lane[slot].age = ++g_lane_serial;
    memcpy(g_lane[slot].text, t, sizeof(t));
    publish();
}

/* ------------------------------------------------------------------ incoming messages */

/* One byte is added per hook, and the file goes once HOOK_PROVEN_MSGS messages came through. It
 * is in RAM, so a restart of the unit clears it. */
#define MARKER "/dev/shmem/cpnav.hook-unproven"
#define HOOK_PROVEN_MSGS 20u
#define MAX_UNPROVEN 2

static void hook_seen(u32 id)
{
    if (g_hook_msgs >= HOOK_PROVEN_MSGS)
        return;
    if (++g_hook_msgs == 1)
        cplog_sd("hook: first message %04x", id);
    if (g_hook_msgs == HOOK_PROVEN_MSGS) {
        unlink(MARKER);
        cplog_sd("hook: live (%u messages)", g_hook_msgs);
    }
}

static void cpnav_on_msg(u32 id, const u8 *p, u32 len)
{
    hook_seen(id);
    if ((id >> 8) == 0x52)
        g_answered = 1;
    else if (id != 0x1d03)
        cplog("rx %04x (%u bytes)", id, len);
    switch (id) {
    case 0x1d00: /* StartIdentification: a new identification round */
        g_seen_accept = 0;
        break;
    case 0x1d02: /* IdentificationAccepted */
        g_seen_accept = 1;
        cplog_sd("identification accepted%s", g_ident_added ? " (with route guidance)" : " (stock)");
        maybe_start();
        break;
    case 0x1d03: /* IdentificationRejected */
        cplog_sd("rx 1d03 IdentificationRejected");
        hexdump(1, "    1d03 raw", p, len);
        if (g_ident_added || g_add_fail) {
            g_disable_ident = 1;
            cplog_sd("route guidance additions switched off; the driver will retry with the stock identification");
        }
        break;
    case 0xaa05: /* AuthenticationSucceeded */
        g_seen_auth = 1;
        maybe_start();
        break;
    case 0x5201:
        on_rg_update(p, len);
        break;
    case 0x5202:
        on_maneuver(p, len);
        break;
    case 0x5204:
        g_lane_updates++;
        if (g_lane_updates <= 40)
            hexdump(g_lane_updates <= 10, "rx 5204 lane guidance", p, len);
        on_lanes(p, len);
        break;
    default:
        if ((id >> 8) == 0x52)
            hexdump(1, "rx 52xx other", p, len);
    }
}

/* ------------------------------------------------------------------ incoming bytes */

/* iAP2 link frame: ff 5a, length (2, whole frame), control, sequence, ack, session, header
 * checksum; then, if the frame is longer, the payload and its checksum. Each part sums to 0. */
#define FR_HDR 9u
#define FR_SYN 0x80u

static struct {
    u8 hdr[FR_HDR];
    u32 hn;        /* header bytes held */
    u32 need, got; /* payload bytes with checksum: expected, held */
    u8 body[65536];
} g_fr;

/* Messages on the control session: 40 40, length (2, whole message), id (2), parameters. A long
 * one spans frames. One over 4 KB is skipped; none of ours is near that. */
static struct {
    u8 ctl; /* control session id, 0 until known */
    int have_seq;
    u8 seq;
    u32 got, total;
    u8 msg[4096];
} g_rx;

static void msg_bytes(const u8 *p, u32 n)
{
    while (n) {
        if (g_rx.got < 6) {
            g_rx.msg[g_rx.got++] = *p++;
            n--;
            if (g_rx.got < 6)
                continue;
            g_rx.total = be16(g_rx.msg + 2);
            if (be16(g_rx.msg) != 0x4040 || g_rx.total < 6) {
                g_rx.got = 0; /* not a message: the rest of this frame is not one either */
                return;
            }
        } else {
            u32 take = g_rx.total - g_rx.got;
            if (take > n)
                take = n;
            if (g_rx.total <= sizeof(g_rx.msg))
                memcpy(g_rx.msg + g_rx.got, p, take);
            g_rx.got += take;
            p += take;
            n -= take;
        }
        if (g_rx.got == g_rx.total) {
            g_rx.got = 0;
            if (g_rx.total <= sizeof(g_rx.msg))
                cpnav_on_msg(be16(g_rx.msg + 4), g_rx.msg + 6, g_rx.total - 6);
        }
    }
}

static void on_syn(u8 seq, const u8 *p, u32 n)
{
    u32 i;
    g_rx.ctl = 0;
    g_rx.have_seq = 1;
    g_rx.seq = seq;
    g_rx.got = 0;
    /* 10 bytes of link parameters, then {id, type, version} per session; type 0 is control */
    for (i = 10; i + 3 <= n; i += 3)
        if (p[i + 1] == 0)
            g_rx.ctl = p[i];
    g_link_gen++;
    g_seen_accept = 0;
    g_seen_auth = 0;
    g_sent_start = 0;
    g_answered = 0;
    cplog("link up, control session %u", g_rx.ctl);
}

static void on_frame(void)
{
    u8 seq = g_fr.hdr[5], sess = g_fr.hdr[7], sum = 0, ahead;
    u32 i, n = g_fr.need;
    if (n == 0)
        return; /* an ACK: it does not advance the sequence */
    for (i = 0; i < n; i++)
        sum += g_fr.body[i];
    if (sum)
        return; /* the driver drops it too, and the iPhone sends it again */
    n--;
    if (g_fr.hdr[4] & FR_SYN) {
        on_syn(seq, g_fr.body, n);
        return;
    }
    ahead = (u8)(seq - g_rx.seq);
    if (g_rx.have_seq && (ahead == 0 || ahead >= 0x80))
        return; /* sent again */
    if (g_rx.have_seq && ahead != 1)
        g_rx.got = 0; /* a frame is missing, so is the rest of its message */
    g_rx.have_seq = 1;
    g_rx.seq = seq;
    if (!g_rx.ctl && n >= 6 && be16(g_fr.body) == 0x4040)
        g_rx.ctl = sess;
    if (g_rx.ctl && sess == g_rx.ctl)
        msg_bytes(g_fr.body, n);
}

static int hdr_ok(void)
{
    const u8 *h = g_fr.hdr;
    u32 i;
    u8 sum = 0;
    if (h[0] != 0xff || (g_fr.hn > 1 && h[1] != 0x5a))
        return 0;
    if (g_fr.hn < FR_HDR)
        return 1;
    for (i = 0; i < FR_HDR; i++)
        sum += h[i];
    return sum == 0 && be16(h + 2) >= FR_HDR;
}

static void rx_bytes(const u8 *p, u32 n)
{
    while (n) {
        if (g_fr.hn < FR_HDR) {
            g_fr.hdr[g_fr.hn++] = *p++;
            n--;
            while (g_fr.hn && !hdr_ok()) {
                u32 i;
                for (i = 1; i < g_fr.hn; i++)
                    g_fr.hdr[i - 1] = g_fr.hdr[i];
                g_fr.hn--;
            }
            if (g_fr.hn < FR_HDR)
                continue;
            g_fr.need = be16(g_fr.hdr + 2) - FR_HDR;
            g_fr.got = 0;
        } else {
            u32 take = g_fr.need - g_fr.got;
            if (take > n)
                take = n;
            memcpy(g_fr.body + g_fr.got, p, take);
            g_fr.got += take;
            p += take;
            n -= take;
        }
        if (g_fr.got == g_fr.need) {
            on_frame();
            g_fr.hn = 0;
        }
    }
}

/* in the transport's interface table, in place of its receive function */
static int my_recv(void *dev, u8 *buf, int len, int timeout)
{
    int n = orig_recv(dev, buf, len, timeout);
    if (n > 0)
        rx_bytes(buf, (u32)n);
    return n;
}

/* ------------------------------------------------------------------ install */

static u32 *g_idents; /* the driver's identification table, once the driver is checked */
static u32 *g_msgs;   /* the driver's table of known messages: {name, messages, count} by id >> 8 */

/* the driver's description of one message: id & 0xff is its place in the list */
struct msg_def { const char *name; u16 dir; u16 reply; const void *params; };
enum { TO_IPHONE = 1, FROM_IPHONE = 2 };
static const struct msg_def rg_msgs[] = {
    {"StartRouteGuidanceUpdates", TO_IPHONE, 0, 0},
    {"RouteGuidanceUpdate", FROM_IPHONE, 0, 0},
    {"RouteGuidanceManeuverUpdate", FROM_IPHONE, 0, 0},
    {"StopRouteGuidanceUpdates", TO_IPHONE, 0, 0},
    {"LaneGuidanceInformation", FROM_IPHONE, 0, 0},
};
static u32 *g_iface;  /* the transport's interface table, once it is checked */
static int g_hooked;

static void check_driver(void *h)
{
    u32 base, *funcs, *msgs;
    const struct msg_def *ident;
    void *lh = dlsym(h, "link_handle_iap2pkt");
    if (!lh) {
        cplog_sd("install: link_handle_iap2pkt not found");
        return;
    }
    base = (u32)lh - OFF_LINK_HANDLE_IAP2PKT;

#define CHECK_SYM(name, off)                                                        \
    if ((u32)dlsym(h, name) != base + (off)) {                                      \
        cplog_sd("install: %s at unexpected offset, not touching this driver", name); \
        return;                                                                     \
    }
    CHECK_SYM("ident_info_funcs", OFF_IDENT_INFO_FUNCS);
    CHECK_SYM("iap2_ctrl_msg_table", OFF_CTRL_MSG_TABLE);
    CHECK_SYM("packet_addparam_blob", OFF_ADDPARAM_BLOB);
    CHECK_SYM("packet_addparam_nodata", OFF_ADDPARAM_NODATA);
    CHECK_SYM("link_send_message", OFF_LINK_SEND_MESSAGE);
    CHECK_SYM("packet_sendlist_pop", OFF_SENDLIST_POP);
    CHECK_SYM("packet_sendlist_push", OFF_SENDLIST_PUSH);

    funcs = (u32 *)(base + OFF_IDENT_INFO_FUNCS);
    if (funcs[12] != 6 || funcs[13] != base + OFF_IDENT_SENDMSGS ||
        funcs[14] != 7 || funcs[15] != base + OFF_IDENT_RECVMSGS ||
        funcs[46] != 0x18 || funcs[47] != base + OFF_IDENT_TSPWIFI) {
        cplog_sd("install: identification table differs, not touching this driver");
        return;
    }
    msgs = (u32 *)(base + OFF_CTRL_MSG_TABLE);
    ident = (const struct msg_def *)msgs[3 * 0x1d + 1];
    if (msgs[3 * 0x1d + 2] != 7 || strcmp(ident[2].name, "IdentificationAccepted") ||
        ident[2].dir != FROM_IPHONE || msgs[3 * 0x52 + 1] || msgs[3 * 0x52 + 2]) {
        cplog_sd("install: message table differs, not touching this driver");
        return;
    }
    f_blob = (blob_fn)(base + OFF_ADDPARAM_BLOB);
    f_nodata = (nodata_fn)(base + OFF_ADDPARAM_NODATA);
    f_send = (send_fn)(base + OFF_LINK_SEND_MESSAGE);
    f_pop = (pop_fn)(base + OFF_SENDLIST_POP);
    f_push = (push_fn)(base + OFF_SENDLIST_PUSH);
    g_msgs = msgs;
    g_idents = funcs;
    cplog_sd("install: driver base 0x%08x", base);
}

static void check_transport(void *h)
{
    u32 *mod = (u32 *)dlsym(h, "ipod_module"), *iface = mod ? (u32 *)mod[MOD_IFACE] : 0;
    u32 rx = (u32)dlsym(h, "usbdevice_data_recv"), tx = (u32)dlsym(h, "usbdevice_data_send");
    if (!iface || !rx || !tx || iface[IF_RECV] != rx || iface[IF_SEND] != tx) {
        cplog_sd("install: transport table not as expected, not touching it");
        return;
    }
    g_iface = iface;
}

static int hook_keeps_failing(void)
{
    int fd = open(MARKER, O_WRONLY | O_CREAT | O_APPEND, 0644);
    off64_t tries = 0;
    if (fd >= 0) {
        tries = lseek64(fd, 0, SEEK_END);
        write(fd, "x", 1);
        close(fd);
    }
    return tries >= MAX_UNPROVEN;
}

/* both modules are loaded and checked: no iPhone traffic has passed yet */
static void hook(void)
{
    if (hook_keeps_failing()) {
        cplog_sd("install: the last %d connections ended early with the hook in; staying out until"
                 " the unit restarts", MAX_UNPROVEN);
        return;
    }
    g_hooked = 1;
    orig_sendmsgs = (ident_fn)g_idents[13];
    orig_recvmsgs = (ident_fn)g_idents[15];
    orig_last = (ident_fn)g_idents[47];
    g_msgs[3 * 0x52] = (u32)"RouteGuidance";
    g_msgs[3 * 0x52 + 1] = (u32)rg_msgs;
    g_msgs[3 * 0x52 + 2] = sizeof(rg_msgs) / sizeof(rg_msgs[0]);
    orig_recv = (recv_fn)g_iface[IF_RECV];
    g_iface[IF_RECV] = (u32)&my_recv;
    g_idents[13] = (u32)&my_sendmsgs;
    g_idents[15] = (u32)&my_recvmsgs;
    g_idents[47] = (u32)&my_last;
    cplog_sd("install: hooked (transport receive 0x%08x -> 0x%08x; identification; messages)",
             (u32)orig_recv, (u32)&my_recv);
}

static void module_loaded(void *h, const char *name)
{
    if (!g_idents && strstr(name, "ipod-drvr-iap2"))
        check_driver(h);
    else if (!g_iface && strstr(name, "ipod-transport-usbdevice"))
        check_transport(h);
    else
        return;
    if (g_idents && g_iface && !g_hooked)
        hook();
}

/* ------------------------------------------------------------------ entry points */

#ifndef CPNAV_TEST
EXPORT void *dlopen(const char *name, int mode)
{
    static void *(*real)(const char *, int);
    void *h;
    if (!real)
        real = (void *(*)(const char *, int))dlsym(RTLD_NEXT, "dlopen");
    if (!real)
        return 0;
    h = real(name, mode);
    if (h && name)
        module_loaded(h, name);
    return h;
}

#endif /* CPNAV_TEST */

__attribute__((constructor)) static void cpnav_init(void)
{
    const char *dir = getenv("CPNAV_DIR");
    long s, ms;
    ts(&s, &ms);
    if (dir && dir[0])
        snprintf(g_logpath, sizeof(g_logpath), "%s/cpnav-%ld-%d.log", dir, time(0), getpid());
    cplog_sd("cpnav 6 loaded into pid %d (uptime %lds)", getpid(), s);
}

/* mm-ipod exits (iPhone unplugged): tell the cluster the route is over. Not in a forked child:
 * it inherits the route but is not the process talking to the iPhone. */
__attribute__((destructor)) static void cpnav_fini(void)
{
    g_link_gen++; /* no more start requests: the driver is going away */
    if (!g_rg.seq || getpid() != g_owner_pid)
        return;
    g_rg.state = 0;
    forget_route();
    publish();
    cplog("exit: published route over");
}
