/*
 * cpnav - CarPlay turn-by-turn route guidance for the MIB2 High (MHI2) iAP2 stack.
 *
 * Asks the iPhone for route guidance, logs what it sends, and publishes the current turn for
 * the cluster add-on (cpnav-cluster.jar, which reads it in the HMI).
 *
 * Loaded into mm-ipod with LD_PRELOAD by the /eso/bin/apps/mm-ipod launcher. When mm-ipod
 * dlopen()s ipod-drvr-iap2.so, we:
 *   1. check that the driver is the exact build we analysed (MU1427, 740 KB, offsets below);
 *   2. hook the driver's incoming control-message dispatch (two instructions, see tramp.S);
 *   3. wrap three IdentificationInformation builders so the accessory declares a
 *      RouteGuidanceDisplayComponent (param 30) and the route guidance messages;
 *   4. once identification is accepted and authentication succeeded, send
 *      StartRouteGuidanceUpdates (0x5200);
 *   5. decode RouteGuidanceUpdate (0x5201), RouteGuidanceManeuverUpdate (0x5202) and
 *      LaneGuidanceInformation (0x5204), log them, and publish the current turn to PPS
 *      (/ramdisk/pps/cpnav/rg) for the cluster add-on (stage 2).
 *
 * Safety: any mismatch means we change nothing. If the iPhone rejects the identification
 * (0x1D03), our additions are switched off before the driver retries, so CarPlay falls back
 * to the stock identification.
 *
 * Wire format and values: DiPlay (GPL-3.0, github.com/shihabal3amri/DiPlay), see
 * iap2-route-guidance-spec.md.
 */
#include "qnx.h"

#define HIDDEN __attribute__((visibility("hidden")))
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
#define OFF_HOOK 0x13470u /* movw r2,#0x5702 ; cmp r3,r2 */
#define OFF_CONT 0x13478u
#define OFF_DONE 0x1401cu
#define HOOK_WORD0 0xe3052702u
#define HOOK_WORD1 0xe1530002u

/* In RAM (cleared when the unit restarts): the dispatch hook is in, not yet proven. */
#define UNPROVEN "/dev/shmem/cpnav.hook-unproven"
#define HOOK_PROVEN_MSGS 20u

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

/* used by tramp.S */
HIDDEN u32 g_cpnav_cont;
HIDDEN u32 g_cpnav_done;
extern void cpnav_tramp(void) HIDDEN;
int cpnav_on_msg(void *ctx, u32 id, const u8 *p, u32 len) HIDDEN;

static blob_fn f_blob;
static nodata_fn f_nodata;
static send_fn f_send;
static pop_fn f_pop;
static push_fn f_push;
static ident_fn orig_sendmsgs, orig_recvmsgs, orig_last;

static int g_installed;
static int g_install_pid;
static u32 g_hook_msgs; /* messages through the hook, counted up to HOOK_PROVEN_MSGS */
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

/* RouteGuidanceDisplayComponent (IdentificationInformation param 30), as DiPlay declares it */
static const u8 rg_component[] = {
    0x00, 0x06, 0x00, 0x00, 0x00, 0x2a,                         /* 0 Identifier = 42 */
    0x00, 0x12, 0x00, 0x01, 'R', 'o', 'u', 't', 'e', 'G', 'u', 'i', 'd', 'a', 'n', 'c', 'e', 0x00,
    0x00, 0x06, 0x00, 0x02, 0x00, 0x40,                         /* 2 MaxCurrentRoadNameLength 64 */
    0x00, 0x06, 0x00, 0x04, 0x00, 0x40,                         /* 4 MaxAfterManeuverRoadNameLength 64 */
    0x00, 0x06, 0x00, 0x06, 0x00, 0x08,                         /* 6 MaxGuidanceManeuverStorageCapacity 8 */
    0x00, 0x06, 0x00, 0x07, 0x00, 0x40,                         /* 7 MaxLaneGuidanceDescriptionLength 64 */
    0x00, 0x06, 0x00, 0x08, 0x00, 0x08,                         /* 8 MaxLaneGuidanceStorageCapacity 8 */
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
    static const u8 comp_id[] = {0x00, 0x2a};
    void *pkt;
    int r;
    g_sent_start = 1;
    pkt = f_pop(ctx);
    if (!pkt) {
        cplog_sd("start: no free packet");
        return;
    }
    if (f_blob(ctx, pkt, 0, comp_id, 2) || f_nodata(ctx, pkt, 1) || f_nodata(ctx, pkt, 2)) {
        cplog_sd("start: could not build 0x5200");
        f_push(ctx, pkt);
        return;
    }
    r = f_send(ctx, pkt, 0x5200);
    f_push(ctx, pkt);
    cplog_sd("tx 5200 StartRouteGuidanceUpdates -> %d", r);
}

static void maybe_start(void *ctx)
{
    if (g_seen_accept && g_seen_auth && !g_sent_start && g_ident_added && !g_disable_ident)
        send_start(ctx);
}

/* ------------------------------------------------------------------ route guidance state */

struct maneuver {
    int valid;
    u32 index;
    u32 type;
    int side; /* 0 right-hand traffic, 1 left-hand, -1 not sent */
    char road[96];
};
static struct maneuver g_man[16];

static struct {
    int state;       /* RouteGuidanceState, -1 unknown */
    u32 dist_next;   /* metres to next maneuver */
    u32 dist_dest;   /* metres to destination */
    u64 time_dest;   /* seconds to destination */
    u64 eta;         /* unix seconds */
    int cur_index;   /* first entry of current maneuver list, -1 none */
    char road[96];   /* current road */
    char source[64]; /* navigation app */
    u32 seq;
    int have_next;   /* dist_next was sent for this route */
} g_rg = {-1, 0, 0, 0, 0, -1, "", "", 0, 0};

/* the process that published last: only it may publish "route over" when it exits */
static int g_owner_pid;

static struct maneuver *find_man(u32 index)
{
    struct maneuver *m = &g_man[index & 15];
    return (m->valid && m->index == index) ? m : 0;
}

static void publish(void)
{
    char buf[512];
    struct maneuver *m = g_rg.cur_index >= 0 ? find_man((u32)g_rg.cur_index) : 0;
    int fd, n;
    g_rg.seq++;
    g_owner_pid = getpid();
    n = snprintf(buf, sizeof(buf),
                 "seq:n:%u\npid:n:%d\nstate:n:%d\nactive:n:%d\nman_index:n:%d\nman_type:n:%d\nside:n:%d\n"
                 "dist_next:n:%lld\ndist_dest:n:%u\ntime_dest:n:%llu\neta:n:%llu\n"
                 "road::%s\nnext_road::%s\nsource::%s\n",
                 g_rg.seq, g_owner_pid, g_rg.state,
                 (g_rg.state == 1 || g_rg.state >= 3) ? 1 : 0,
                 g_rg.cur_index, m ? (int)m->type : -1, m ? m->side : -1,
                 g_rg.have_next ? (long long)g_rg.dist_next : -1LL, g_rg.dist_dest, g_rg.time_dest, g_rg.eta,
                 g_rg.road, m ? m->road : "", g_rg.source);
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
    int xe = 0, was = g_rg.state;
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
        case 0x06: if (n >= 8) g_rg.time_dest = be64(v); break;
        case 0x07: if (n >= 4) g_rg.dist_dest = be32(v); break;
        case 0x0a: if (n >= 4) { g_rg.dist_next = be32(v); g_rg.have_next = 1; } break;
        case 0x0d: g_rg.cur_index = n >= 2 ? (int)be16(v) : -1; break;
        case 0x13: getstr(g_rg.source, sizeof(g_rg.source), v, n); break;
        default:
            if (xe < (int)sizeof(extra) - 16)
                xe += snprintf(extra + xe, sizeof(extra) - xe, " %x:%u", pid, n);
        }
        off += plen;
    }
    if (g_rg.state == 0 || g_rg.state == 2) {
        /* route over: nothing of it may show when the next one starts */
        g_rg.cur_index = -1;
        g_rg.have_next = 0;
        /* its maneuvers neither, in case the next route reuses their indexes; only when the
         * route ends here, since the next route's maneuvers may arrive before its first 0x5201 */
        if (was != 0 && was != 2)
            memset(g_man, 0, sizeof(g_man));
    }
    (g_rg_updates <= SD_RG_LINES ? cplog_sd : cplog)("rx 5201 RG state=%d next=%um dest=%um t=%llus man=%d road='%s' app='%s' other:%s",
         g_rg.state, g_rg.dist_next, g_rg.dist_dest, g_rg.time_dest, g_rg.cur_index,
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
        default:
            if (xe < (int)sizeof(extra) - 16)
                xe += snprintf(extra + xe, sizeof(extra) - xe, " %x:%u", pid, n);
        }
        off += plen;
    }
    (g_man_updates <= SD_RG_LINES ? cplog_sd : cplog)("rx 5202 maneuver idx=%u type=%u side=%d road='%s' other:%s",
         m.index, m.type, m.side, m.road, extra);
    if (g_man_updates <= 40)
        hexdump(g_man_updates <= SD_RG_LINES, "    5202 raw", p, len);
    if (have_index && have_type) {
        m.valid = 1;
        g_man[m.index & 15] = m;
        publish();
    }
}

/* ------------------------------------------------------------------ dispatch hook */

/*
 * The hook is unproven from the patch until HOOK_PROVEN_MSGS messages went through it, or until
 * mm-ipod exits normally. A marker in RAM says so. If an mm-ipod dies while it is there, the next
 * one does not patch, until the unit restarts: a faulty hook costs CarPlay one connection.
 */
static int file_exists(const char *path)
{
    int fd = open(path, O_RDONLY);
    if (fd < 0)
        return 0;
    close(fd);
    return 1;
}

static int hook_mark(void)
{
    char buf[16];
    int fd = open(UNPROVEN, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    int n;
    if (fd < 0)
        return -1;
    n = snprintf(buf, sizeof(buf), "%d\n", getpid());
    write(fd, buf, n > 0 ? (size_t)n : 0);
    close(fd);
    return 0;
}

static void hook_seen(u32 id)
{
    if (g_hook_msgs >= HOOK_PROVEN_MSGS)
        return;
    if (++g_hook_msgs == 1)
        cplog_sd("hook: first message %04x through the dispatch hook", id);
    if (g_hook_msgs == HOOK_PROVEN_MSGS) {
        unlink(UNPROVEN);
        cplog_sd("hook: proven (%u messages)", g_hook_msgs);
    }
}

int cpnav_on_msg(void *ctx, u32 id, const u8 *p, u32 len)
{
    id &= 0xffff;
    hook_seen(id);
    if ((id >> 8) != 0x52 && id != 0x1d03)
        cplog("rx %04x (%u bytes)", id, len);
    switch (id) {
    case 0x1d00: /* StartIdentification: a new identification round */
        g_seen_accept = 0;
        break;
    case 0x1d02: /* IdentificationAccepted */
        g_seen_accept = 1;
        cplog_sd("identification accepted%s", g_ident_added ? " (with route guidance)" : " (stock)");
        maybe_start(ctx);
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
        maybe_start(ctx);
        break;
    case 0x5201:
        on_rg_update(p, len);
        return 1;
    case 0x5202:
        on_maneuver(p, len);
        return 1;
    case 0x5204:
        g_lane_updates++;
        if (g_lane_updates <= 40)
            hexdump(g_lane_updates <= 10, "rx 5204 lane guidance", p, len);
        return 1;
    default:
        if ((id >> 8) == 0x52) {
            hexdump(1, "rx 52xx other", p, len);
            return 1;
        }
    }
    return 0;
}

/* ------------------------------------------------------------------ code patch */

#define CODE_PAGE 4096u

/*
 * Writes n words of code at addr, the way CarPlay Maps patches the unit's memory: the page is made
 * writable (the process gets its own copy of it), written, its data cache written back so that
 * instruction fetches read the new words, and made read+execute again. The Cortex-A9 instruction
 * cache is physically tagged, so lines cached from the shared page cannot hit the new copy; words
 * in one 32-byte line reach memory together, so a fetch sees all old or all new words.
 *
 * Returns 0 when the words read back, -1 if the page could not be made writable (nothing
 * written), -2 if they do not read back. *warn: bit 1 the cache write-back failed (the line
 * reaches memory when it is evicted), bit 2 the page stayed writable. *err: errno of the first
 * failing call.
 */
static int patch_code(u32 addr, const u32 *words, int n, int *err, int *warn)
{
    u32 page = addr & ~(CODE_PAGE - 1);
    u32 len = ((addr + (u32)n * 4 + CODE_PAGE - 1) & ~(CODE_PAGE - 1)) - page;
    volatile u32 *dst = (volatile u32 *)addr;
    int i;
    *err = 0;
    *warn = 0;
    if (mprotect((void *)page, len, PROT_READ | PROT_WRITE | PROT_EXEC) != 0) {
        *err = errno;
        return -1;
    }
    for (i = 0; i < n; i++)
        dst[i] = words[i];
    if (msync((void *)page, len, MS_SYNC) != 0) {
        *err = errno;
        *warn |= 1;
    }
    if (mprotect((void *)page, len, PROT_READ | PROT_EXEC) != 0) {
        if (!*err)
            *err = errno;
        *warn |= 2;
    }
    return memcmp((const void *)addr, words, (size_t)n * 4) == 0 ? 0 : -2;
}

/* ------------------------------------------------------------------ install */

#ifndef CPNAV_TEST
/* the first way tried on the unit (cpnav 2): procfs refused it; kept as the fallback */
static int write_text(u32 addr, const u32 *words, int n, int *err)
{
    int fd = open("/proc/self/as", O_RDWR);
    int w;
    *err = 0;
    if (fd < 0) {
        *err = errno;
        return -1;
    }
    if (lseek64(fd, (off64_t)addr, SEEK_SET) != (off64_t)addr) {
        *err = errno;
        close(fd);
        return -2;
    }
    w = write(fd, words, n * 4);
    if (w != n * 4)
        *err = errno;
    close(fd);
    if (w != n * 4)
        return -3;
    if (memcmp((const void *)addr, words, n * 4) != 0)
        return -4;
    return 0;
}

static void install(void *h)
{
    u32 base, *funcs, words[2];
    void *lh = dlsym(h, "link_handle_iap2pkt");
    const char *how;
    int e, err = 0, warn = 0;
    if (!lh) {
        cplog_sd("install: link_handle_iap2pkt not found");
        return;
    }
    base = (u32)lh - OFF_LINK_HANDLE_IAP2PKT;
    cplog_sd("install: driver base 0x%08x", base);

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
    if (((u32 *)(base + OFF_HOOK))[0] != HOOK_WORD0 || ((u32 *)(base + OFF_HOOK))[1] != HOOK_WORD1) {
        cplog_sd("install: hook site differs, not touching this driver");
        return;
    }

    f_blob = (blob_fn)(base + OFF_ADDPARAM_BLOB);
    f_nodata = (nodata_fn)(base + OFF_ADDPARAM_NODATA);
    f_send = (send_fn)(base + OFF_LINK_SEND_MESSAGE);
    f_pop = (pop_fn)(base + OFF_SENDLIST_POP);
    f_push = (push_fn)(base + OFF_SENDLIST_PUSH);
    g_cpnav_cont = base + OFF_CONT;
    g_cpnav_done = base + OFF_DONE;

    if (file_exists(UNPROVEN)) {
        cplog_sd("install: an earlier mm-ipod ended before the hook was proven;"
                 " not patching until the unit restarts");
        return;
    }
    if (hook_mark() != 0) {
        cplog_sd("install: cannot write %s; not patching without it", UNPROVEN);
        return;
    }

    words[0] = 0xe51ff004u; /* ldr pc, [pc, #-4] */
    words[1] = (u32)&cpnav_tramp;
    how = "mprotect";
    e = patch_code(base + OFF_HOOK, words, 2, &err, &warn);
    if (e == -1) {
        cplog_sd("install: mprotect refused (errno %d); trying /proc/self/as", err);
        how = "/proc/self/as";
        e = write_text(base + OFF_HOOK, words, 2, &err);
        if (e) {
            cplog_sd("install: could not patch the dispatch (/proc/self/as %d, errno %d); nothing changed",
                     e, err);
            unlink(UNPROVEN);
            return;
        }
    } else if (e == -2) {
        u32 orig[2];
        int err2, warn2;
        orig[0] = HOOK_WORD0;
        orig[1] = HOOK_WORD1;
        cplog_sd("install: the patched words do not read back (errno %d); putting the original back", err);
        if (patch_code(base + OFF_HOOK, orig, 2, &err2, &warn2) == 0) {
            unlink(UNPROVEN);
            cplog_sd("install: original back; nothing changed");
        } else {
            cplog_sd("install: could not put the original back (errno %d)", err2);
        }
        return;
    }
    if (warn & 1)
        cplog_sd("install: cache write-back failed (errno %d); the hook starts when the line is evicted", err);
    if (warn & 2)
        cplog_sd("install: the page stayed writable (errno %d)", err);

    orig_sendmsgs = (ident_fn)funcs[13];
    orig_recvmsgs = (ident_fn)funcs[15];
    orig_last = (ident_fn)funcs[47];
    funcs[13] = (u32)&my_sendmsgs;
    funcs[15] = (u32)&my_recvmsgs;
    funcs[47] = (u32)&my_last;
    g_installed = 1;
    g_install_pid = getpid();
    cplog_sd("install: ok (dispatch hook via %s, identification wrappers); hook unproven until %u messages",
             how, HOOK_PROVEN_MSGS);
}

/* ------------------------------------------------------------------ entry points */

EXPORT void *dlopen(const char *name, int mode)
{
    static void *(*real)(const char *, int);
    void *h;
    if (!real)
        real = (void *(*)(const char *, int))dlsym(RTLD_NEXT, "dlopen");
    if (!real)
        return 0;
    h = real(name, mode);
    if (h && name && !g_installed && strstr(name, "ipod-drvr-iap2"))
        install(h);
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
    cplog_sd("cpnav 3 loaded into pid %d (uptime %lds)", getpid(), s);
}

/* mm-ipod exits (iPhone unplugged): tell the cluster the route is over. Not in a forked child:
 * it inherits the route but is not the process talking to the iPhone. */
__attribute__((destructor)) static void cpnav_fini(void)
{
    /* a normal exit: the hook did not crash this mm-ipod */
    if (g_installed && g_hook_msgs < HOOK_PROVEN_MSGS && getpid() == g_install_pid) {
        unlink(UNPROVEN);
        cplog_sd("exit: normal exit after %u hook messages; marker removed", g_hook_msgs);
    }
    if (!g_rg.seq || getpid() != g_owner_pid)
        return;
    g_rg.state = 0;
    g_rg.cur_index = -1;
    g_rg.have_next = 0;
    publish();
    cplog("exit: published route over");
}
