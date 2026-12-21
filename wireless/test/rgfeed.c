/* Route guidance messages through both readers: wlcpd's own writer (wlcp_rg.c, as built into the
 * prebuilt wlcpd) and libcpnav's decoder. After each message it keeps what wlcpd wrote (N.lines,
 * N.bin) and the route object libcpnav would publish over the cable (N.rg); RouteCheck feeds the
 * first two to WirelessRoute and compares the result with the third. 32-bit ARM, under qemu-arm. */
#define CPNAV_TEST
#include "cpnav.c"
#include "wlcp_rg.h"

static const char OUT[] = "/out/", LINES[] = "/ramdisk/wlcp/rg-sample.txt", BOX[] = "/ramdisk/pmcp-wl-rg/latest.bin";
static wlcp_rg rg;
static wlcp_conf conf;
static int step;
static unsigned now = 1000, seed = 20261218;
static u8 m[4096];
static u32 mn;
static u32 rnd(u32 n) { seed = seed * 1103515245u + 12345u; return (seed >> 8) % n; }

static void keep(const char *from, const char *ext)
{
    static char b[70000];
    char to[64];
    int in = open(from, O_RDONLY), out, n;
    if (in < 0)
        return;
    snprintf(to, sizeof to, "%s%d.%s", OUT, step, ext);
    out = open(to, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    while ((n = read(in, b, sizeof b)) > 0)
        write(out, b, n);
    close(in);
    close(out);
    unlink(from);
}
static void add(u32 id, const void *d, u32 n)
{
    m[mn] = (u8)((n + 4) >> 8); m[mn + 1] = (u8)(n + 4); m[mn + 2] = (u8)(id >> 8); m[mn + 3] = (u8)id;
    memcpy(m + mn + 4, d, n);
    mn += n + 4;
}
static void num(u32 id, u64 v, u32 n)
{
    u8 b[8];
    u32 i;
    for (i = 0; i < n; i++)
        b[i] = (u8)(v >> (8 * (n - 1 - i)));
    add(id, b, n);
}
static void str(u32 id, const char *s) { add(id, s, strlen(s) + 1); }
static void begin(void) { static const u8 us[2] = {0, 3}; mn = 0; add(0, us, 2); }
static void send(u32 id)
{
    step++;
    now += 40;
    wlcp_rg_message(&rg, (uint16_t)id, m, mn, now);
    while (wlcp_rg_poll(&rg, now) == 0)
        ;
    if (id == 0x5201)
        on_rg_update(m, mn);
    else if (id == 0x5202)
        on_maneuver(m, mn);
    else if (id == 0x5204)
        on_lanes(m, mn);
    keep("/ramdisk/pps/cpnav/rg", "rg");
    keep(LINES, "lines");
    keep(BOX, "bin");
}
static const char *names[] = {"Main Street", "", "N11", "R\xc3\xa9idhe | hex 00ff", "line\nbreak\ttab", "Sr\xc3\xa1id na gCaorach",
    "0123456789012345678901234567890123456789012345678901234567890123456789012345678901234567890123\xe2\x82\xac end",
    "012345678901234567890123456789012345678901234567890123456789012\xc3\xa9t\xc3\xa9", "\xf0\x9f\x9a\x97 car", "\xff\xfe bad"};
static void any_name(u32 id)
{
    const char *s = names[rnd(sizeof names / sizeof *names)];
    if (rnd(4)) str(id, s); else add(id, s, strlen(s)); /* with and without the closing NUL */
}
static void turn(int i)
{
    begin();
    if (rnd(20)) num(1, i, 2);
    if (rnd(2)) any_name(2);
    if (rnd(20)) num(3, rnd(54), 1);
    any_name(4);
    num(5, rnd(5000), 4);
    if (rnd(5)) num(8, rnd(2), 1);
    if (rnd(3)) num(11, rnd(8) ? (u16)((int)rnd(361) - 180) : 1000, 2);
    if (!rnd(30)) num(9, 7, 1);
    if (rnd(2)) any_name(13); /* the exit; some names are cut to 31 bytes */
    send(0x5202);
}
/* a lane set: up to 20 lanes (16 fit), each with up to 10 angles (8 are kept) */
static void lanes(void)
{
    u8 g[200];
    u32 gn, i, k, na, nl = rnd(8) ? rnd(6) : rnd(21);
    begin();
    if (rnd(15)) num(1, rnd(8), 2);
    for (i = 0; i < nl && mn < 1900; i++) { /* wlcpd takes messages up to 2048 bytes */
        gn = 0;
#define G(id, n) (g[gn] = (u8)(((n) + 4) >> 8), g[gn + 1] = (u8)((n) + 4), g[gn + 2] = 0, g[gn + 3] = (u8)(id), gn += 4)
        if (rnd(25)) { G(0, 2); g[gn++] = 0; g[gn++] = (u8)(rnd(3) ? i : rnd(6)); }
        if (rnd(4)) { G(1, 1); g[gn++] = (u8)rnd(4); }
        na = rnd(4) ? rnd(3) : rnd(11);
        for (k = 0; k < na; k++) { int a = rnd(10) ? (int)rnd(361) - 180 : 1000; G(2, 2); g[gn++] = (u8)((u16)a >> 8); g[gn++] = (u8)a; }
        if (rnd(3)) { int a = (int)rnd(361) - 180; G(3, 2); g[gn++] = (u8)((u16)a >> 8); g[gn++] = (u8)a; }
        if (!rnd(20)) { G(9, 0); }
#undef G
        add(2, g, gn);
    }
    if (!rnd(10)) str(3, "Keep left");
    send(0x5204);
}
static void route(int state, int from)
{
    u8 list[12];
    int i, n = rnd(6);
    begin();
    if (state >= 0) num(1, state, 1);
    if (rnd(2)) any_name(3);
    if (rnd(3)) num(5, 1797500000u + rnd(9000), 8);
    if (rnd(3)) num(6, rnd(90000), 8);
    if (rnd(3)) num(7, rnd(3) ? rnd(400000) : 0xffffffffu - rnd(9), 4);
    if (rnd(3)) num(10, rnd(20000), 4);
    if (rnd(2)) {
        for (i = 0; i < n; i++) { list[2 * i] = (u8)((from + i) >> 8); list[2 * i + 1] = (u8)(from + i); }
        add(13, list, 2 * n);
    }
    if (rnd(2)) num(16, rnd(8), 2);
    if (rnd(3)) num(18, rnd(3) != 0, 1);
    if (rnd(2)) any_name(19);
    if (!rnd(12)) { m[mn] = 0; m[mn + 1] = 99; m[mn + 2] = 0; m[mn + 3] = 1; m[mn + 4] = 0; mn += 5; } /* runs past the end */
    send(0x5201);
}
int main(void)
{
    static const struct maneuver none;
    static const int states[] = {-1, -1, -1, 1, 1, 3, 4, 5, 6, 2, 0};
    int s, i, k;
    mkdir("/ramdisk", 0755); mkdir("/ramdisk/wlcp", 0755); mkdir("/ramdisk/pps", 0755); mkdir("/ramdisk/pps/cpnav", 0755);
    /* the settings that go to the unit, read by wlcpd's own code; what is left out of them is per car or the defaults */
    { char err[300] = "";
      wlcp_conf_defaults(&conf);
      if (wlcp_conf_load(&conf, "/mnt/app/wlcp/bt/wlcpd.conf", err, sizeof err)) { fprintf(stderr, "wlcpd.conf: %s\n", err); return 1; }
      if (!conf.session_port || !conf.ident_route_guidance || !conf.rg_mailbox_path[0]) { fprintf(stderr, "wlcpd.conf: no route messages\n"); return 1; }
      if (access(conf.rg_sample_flag, F_OK)) { fprintf(stderr, "no %s\n", conf.rg_sample_flag); return 1; }
      if (strcmp(conf.rg_mailbox_path, "/ramdisk/pmcp-wl-rg/latest.bin") || strcmp(conf.rg_sample_path, "/ramdisk/wlcp/rg-sample.txt")) { fprintf(stderr, "not the files WirelessRoute reads\n"); return 1; } }
    wlcp_rg_init(&rg, &conf);
    for (s = 0; s < 12; s++) {
        /* a new session; over the cable this is a new mm-ipod */
        for (i = 0; i < 16; i++) g_man[i] = none;
        g_rg.state = -1; g_rg.dist_next = g_rg.dist_dest = 0; g_rg.time_dest = g_rg.eta = 0; g_rg.road[0] = g_rg.source[0] = 0;
        forget_route();
        forget_lanes();
        wlcp_rg_begin(&rg, now);
        for (i = 0; i < 40; i++) turn(i); /* more at once than latest.bin holds */
        k = 0;
        for (i = 0; i < 120; i++) {
            if (!rnd(6)) turn(k + rnd(8));
            else if (!rnd(5)) lanes();
            else { k += !rnd(4); route(states[rnd(sizeof states / sizeof *states)], k); }
        }
        printf("session %d ends after %d\n", s, step);
        wlcp_rg_end(&rg, now);
        now += 2000;
        wlcp_rg_poll(&rg, now);
        if (!access(BOX, F_OK)) { printf("latest.bin is still there\n"); return 1; }
    }
    return 0;
}
