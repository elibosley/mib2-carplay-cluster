/*
 * Host test for cpnav.c: runs the real identification wrappers, start request and route guidance
 * decoding against fakes that copy the driver's packet code byte for byte (from the disassembly of
 * packet_addparam_blob / packet_addparam_nodata in ipod-drvr-iap2.so). Build as 32-bit ARM so the
 * packet struct offsets match; run under qemu-arm.
 */
#include "cpnav.c"

static int fails;
#define EXPECT(c, ...) do { if (!(c)) { fails++; printf("FAIL %s:%d: ", __FILE__, __LINE__); printf(__VA_ARGS__); printf("\n"); } } while (0)

/* driver packet: fields at +24 base, +28 total, +32 cap, +36 msg, +40 plen */
struct fakepkt { u8 pad[24]; u8 *base; u32 total; u32 cap; u8 *msg; u16 plen; u8 pad2[22]; };
static u8 pktbuf[1024];

static int fake_blob(void *ctx, void *pkt, int id, const void *data, int len)
{
    struct fakepkt *p = pkt;
    u8 *w;
    if (!data) return -1;
    if (!p->msg) { p->msg = p->base + 9; p->plen = 0; }
    if (p->cap - 20 - p->plen < (u32)len) return -1;
    w = p->msg + p->plen + 6;
    w[0] = (u8)((len + 4) >> 8); w[1] = (u8)(len + 4); w[2] = (u8)(id >> 8); w[3] = (u8)id;
    memcpy(w + 4, data, len);
    p->plen += len + 4;
    p->total += len + 4;
    return 0;
}

static int fake_nodata(void *ctx, void *pkt, int id)
{
    struct fakepkt *p = pkt;
    u8 *w;
    if (!p->msg) { p->msg = p->base + 9; p->plen = 0; }
    if (p->cap - 20 - p->plen <= 3) return -1;
    w = p->msg + p->plen + 6;
    w[0] = 0; w[1] = 4; w[2] = (u8)(id >> 8); w[3] = (u8)id;
    p->plen += 4;
    p->total += 4;
    return 0;
}

static struct fakepkt g_pkt;
static int sent_id;
static u8 sent_params[256];
static u32 sent_len;
static void *fake_pop(void *ctx) { memset(&g_pkt, 0, sizeof(g_pkt)); memset(pktbuf, 0, sizeof(pktbuf)); g_pkt.base = pktbuf; g_pkt.cap = sizeof(pktbuf); return &g_pkt; }
static int fake_push(void *ctx, void *pkt) { return 0; }
static int fake_send(void *ctx, void *pkt, int id)
{
    struct fakepkt *p = pkt;
    sent_id = id;
    sent_len = p->plen;
    memcpy(sent_params, p->msg + 6, p->plen);
    return 0;
}

/* stock builders like the driver's (lists taken from a typical wired setup) */
static const u8 stock6[] = {0xaa, 0x01, 0xaa, 0x03, 0xae, 0x00, 0xae, 0x02, 0x41, 0x57};
static const u8 stock7[] = {0xaa, 0x00, 0xaa, 0x02, 0xaa, 0x04, 0xaa, 0x05, 0xae, 0x01, 0x41, 0x58};
static int stock_send(void *ctx, void *pkt) { return fake_blob(ctx, pkt, 6, stock6, sizeof(stock6)) == 0; }
static int stock_recv(void *ctx, void *pkt) { return fake_blob(ctx, pkt, 7, stock7, sizeof(stock7)) == 0; }
static int last_adds;
static int stock_last(void *ctx, void *pkt) { static const u8 w[] = {1, 2, 3}; return last_adds ? fake_blob(ctx, pkt, 0x18, w, 3) == 0 : 1; }

/* find parameter id in the params area, return payload and length */
static const u8 *findp(const u8 *p, u32 len, u32 id, u32 *n)
{
    u32 off = 0;
    while (off + 4 <= len) {
        u32 pl = be16(p + off);
        if (pl < 4) return 0;
        if (be16(p + off + 2) == id) { *n = pl - 4; return p + off + 4; }
        off += pl;
    }
    return 0;
}

static void build_ident(void)
{
    static const u8 name[] = "VOLKSWAGEN";
    fake_pop(0);
    fake_blob(0, &g_pkt, 0, name, sizeof(name));
    my_sendmsgs(0, &g_pkt);
    my_recvmsgs(0, &g_pkt);
    { static const u8 cur[] = {0x03, 0xe8}; fake_blob(0, &g_pkt, 9, cur, 2); }
    my_last(0, &g_pkt);
}

static void check_ident(int expect_added)
{
    const u8 *p = g_pkt.msg + 6, *v;
    u32 n, total = 0, off = 0;
    static const u8 want6[] = {0xaa, 0x01, 0xaa, 0x03, 0xae, 0x00, 0xae, 0x02, 0x41, 0x57, 0x52, 0x00, 0x52, 0x03};
    static const u8 want7[] = {0xaa, 0x00, 0xaa, 0x02, 0xaa, 0x04, 0xaa, 0x05, 0xae, 0x01, 0x41, 0x58, 0x52, 0x01, 0x52, 0x02, 0x52, 0x04};
    /* spec: complete parameter 30 is 58 bytes */
    static const u8 want30[] = {0x00, 0x3a, 0x00, 0x1e,
        0x00, 0x06, 0x00, 0x00, 0x00, 0x2a,
        0x00, 0x12, 0x00, 0x01, 0x52, 0x6f, 0x75, 0x74, 0x65, 0x47, 0x75, 0x69, 0x64, 0x61, 0x6e, 0x63, 0x65, 0x00,
        0x00, 0x06, 0x00, 0x02, 0x00, 0x40, 0x00, 0x06, 0x00, 0x04, 0x00, 0x40, 0x00, 0x06, 0x00, 0x06, 0x00, 0x08,
        0x00, 0x06, 0x00, 0x07, 0x00, 0x40, 0x00, 0x06, 0x00, 0x08, 0x00, 0x08};
    /* params walk cleanly to the end and plen/total agree */
    while (off + 4 <= g_pkt.plen) { u32 pl = be16(p + off); if (pl < 4) break; off += pl; }
    EXPECT(off == g_pkt.plen, "param walk ends at %u, plen %u", off, g_pkt.plen);
    total = g_pkt.total;
    EXPECT(total == g_pkt.plen, "total %u != plen %u", total, g_pkt.plen);
    v = findp(p, g_pkt.plen, 6, &n);
    if (expect_added) EXPECT(v && n == sizeof(want6) && !memcmp(v, want6, n), "param 6 wrong (n=%u)", n);
    else EXPECT(v && n == sizeof(stock6) && !memcmp(v, stock6, n), "param 6 should be stock (n=%u)", n);
    v = findp(p, g_pkt.plen, 7, &n);
    if (expect_added) EXPECT(v && n == sizeof(want7) && !memcmp(v, want7, n), "param 7 wrong (n=%u)", n);
    else EXPECT(v && n == sizeof(stock7) && !memcmp(v, stock7, n), "param 7 should be stock (n=%u)", n);
    v = findp(p, g_pkt.plen, 30, &n);
    if (expect_added) EXPECT(v && n == 54 && !memcmp(v - 4, want30, 58), "param 30 wrong (n=%u)", n);
    else EXPECT(!v, "param 30 present in stock identification");
    EXPECT(g_ident_added == expect_added, "g_ident_added=%d", g_ident_added);
}

static char g_pps[512];
static const char *read_pps(void)
{
    FILE *f = fopen("/ramdisk/pps/cpnav/rg", "r");
    size_t r = 0;
    g_pps[0] = 0;
    if (f) {
        r = fread(g_pps, 1, sizeof(g_pps) - 1, f);
        g_pps[r] = 0;
        fclose(f);
    }
    return g_pps;
}

static void feed(const char *hex)
{
    u8 b[256];
    u32 n = 0;
    while (*hex) {
        unsigned x;
        while (*hex == ' ') hex++;
        if (!*hex) break;
        sscanf(hex, "%2x", &x);
        b[n++] = (u8)x;
        hex += 2;
    }
    /* b = 40 40 len len id id params... */
    cpnav_on_msg(0, be16(b + 4), b + 6, be16(b + 2) - 6);
}

int main(void)
{
    char pps[512];
    FILE *f;
    size_t r;

    f_blob = fake_blob; f_nodata = fake_nodata; f_send = fake_send; f_pop = fake_pop; f_push = fake_push;
    orig_sendmsgs = stock_send; orig_recvmsgs = stock_recv; orig_last = stock_last;
    mkdir("/ramdisk", 0777); mkdir("/ramdisk/pps", 0777);

    /* 1. identification with additions, both with and without a param after the last builder */
    last_adds = 0; build_ident(); check_ident(1);
    last_adds = 1; build_ident(); check_ident(1);

    /* 2. start request goes out once, after both accept and auth, with DiPlay's exact body */
    sent_id = 0;
    cpnav_on_msg(0, 0x1d02, (const u8 *)"", 0);
    EXPECT(sent_id == 0, "sent before auth");
    cpnav_on_msg(0, 0xaa05, (const u8 *)"", 0);
    {
        static const u8 want[] = {0x00, 0x06, 0x00, 0x00, 0x00, 0x2a, 0x00, 0x04, 0x00, 0x01, 0x00, 0x04, 0x00, 0x02};
        EXPECT(sent_id == 0x5200, "start not sent (id %x)", sent_id);
        EXPECT(sent_len == sizeof(want) && !memcmp(sent_params, want, sizeof(want)), "start body wrong (len %u)", sent_len);
    }
    sent_id = 0;
    cpnav_on_msg(0, 0xaa05, (const u8 *)"", 0);
    EXPECT(sent_id == 0, "start sent twice");

    /* 3. route guidance frames from the spec */
    feed("40 40 00 21 52 02  00 06 00 01 00 07  00 05 00 03 02  00 10 00 04 4d 61 69 6e 20 53 74 72 65 65 74 00");
    feed("40 40 00 19 52 01  00 05 00 01 01  00 08 00 0a 00 00 01 5e  00 06 00 0d 00 07");
    EXPECT(g_rg.state == 1 && g_rg.dist_next == 350 && g_rg.cur_index == 7, "rg state %d dist %u idx %d", g_rg.state, g_rg.dist_next, g_rg.cur_index);
    EXPECT(find_man(7) && find_man(7)->type == 2 && !strcmp(find_man(7)->road, "Main Street"), "maneuver 7 not stored");
    f = fopen("/ramdisk/pps/cpnav/rg", "r");
    EXPECT(f != 0, "pps object missing");
    if (f) {
        r = fread(pps, 1, sizeof(pps) - 1, f); pps[r] = 0; fclose(f);
        EXPECT(strstr(pps, "man_type:n:2\n") && strstr(pps, "dist_next:n:350\n") && strstr(pps, "next_road::Main Street\n") && strstr(pps, "active:n:1\n"),
               "pps content:\n%s", pps);
        {
            char want[32];
            snprintf(want, sizeof(want), "pid:n:%d\n", (int)getpid());
            EXPECT(strstr(pps, want) != 0, "pid line missing:\n%s", pps);
        }
        EXPECT(strstr(pps, "side:n:-1\n") != 0, "driving side not sent should publish -1:\n%s", pps);
        printf("--- PPS object after the two frames:\n%s", pps);
    }
    feed("40 40 00 1b 52 01  00 05 00 01 01  00 10 00 13 47 6f 6f 67 6c 65 20 4d 61 70 73 00");
    EXPECT(!strcmp(g_rg.source, "Google Maps"), "source '%s'", g_rg.source);

    /* 3b. a left-hand-traffic roundabout maneuver becomes current */
    feed("40 40 00 16 52 02  00 06 00 01 00 08  00 05 00 03 21  00 05 00 08 01");
    feed("40 40 00 0c 52 01  00 06 00 0d 00 08");
    read_pps();
    EXPECT(strstr(g_pps, "man_index:n:8\n") && strstr(g_pps, "man_type:n:33\n") && strstr(g_pps, "side:n:1\n") &&
           strstr(g_pps, "dist_next:n:350\n"), "roundabout:\n%s", g_pps);
    /* 3c. arrived: the route's turn and distance are cleared */
    feed("40 40 00 0b 52 01  00 05 00 01 02");
    read_pps();
    EXPECT(strstr(g_pps, "state:n:2\n") && strstr(g_pps, "active:n:0\n") && strstr(g_pps, "man_index:n:-1\n") &&
           strstr(g_pps, "man_type:n:-1\n") && strstr(g_pps, "dist_next:n:-1\n"), "after arrival:\n%s", g_pps);
    /* 3d. a new route: no distance until the iPhone sends one */
    feed("40 40 00 0b 52 01  00 05 00 01 01");
    read_pps();
    EXPECT(strstr(g_pps, "state:n:1\n") && strstr(g_pps, "dist_next:n:-1\n"), "new route:\n%s", g_pps);
    feed("40 40 00 0e 52 01  00 08 00 0a 00 00 00 64");
    read_pps();
    EXPECT(strstr(g_pps, "dist_next:n:100\n") != 0, "new distance:\n%s", g_pps);
    /* 3d2. the arrival above cleared the old route's maneuvers */
    EXPECT(find_man(7) == 0 && find_man(8) == 0, "maneuvers of the ended route still cached");
    /* 3d3. a maneuver sent before its route's first 0x5201 survives the next 0x5201 */
    feed("40 40 00 21 52 02  00 06 00 01 00 07  00 05 00 03 02  00 10 00 04 4d 61 69 6e 20 53 74 72 65 65 74 00");
    feed("40 40 00 0b 52 01  00 05 00 01 01");
    EXPECT(find_man(7) != 0, "a new route's maneuver was dropped");
    /* 3d4. a road name longer than the buffer is cut at a character boundary */
    {
        u8 v[200];
        char d[8];
        memset(v, 'a', sizeof(v));
        v[5] = 0xc3; v[6] = 0xa9;               /* e-acute at bytes 5-6, cut after byte 6 of 7 */
        getstr(d, sizeof(d), v, sizeof(v));
        EXPECT(!strcmp(d, "aaaaa\xc3\xa9"), "complete 2-byte char kept: '%s'", d);
        v[5] = 'a'; v[6] = 0xe2; v[7] = 0x82; v[8] = 0xac; /* euro sign at 6-8, cut after byte 6 */
        getstr(d, sizeof(d), v, sizeof(v));
        EXPECT(!strcmp(d, "aaaaaa"), "partial 3-byte char dropped: '%s'", d);
        v[6] = 0xf0; v[7] = 0x9f; v[8] = 0x9a; v[9] = 0x97;
        getstr(d, sizeof(d), v, sizeof(v));
        EXPECT(!strcmp(d, "aaaaaa"), "partial 4-byte char dropped: '%s'", d);
        getstr(d, sizeof(d), (const u8 *)"short", 6);
        EXPECT(!strcmp(d, "short"), "short name: '%s'", d);
    }

    /* 3e. mm-ipod exits: route over */
    cpnav_fini();
    read_pps();
    EXPECT(strstr(g_pps, "state:n:0\n") && strstr(g_pps, "active:n:0\n") && strstr(g_pps, "dist_next:n:-1\n"), "after exit:\n%s", g_pps);
    /* 3f. a forked child (another pid) must not publish at its exit */
    g_owner_pid = getpid() + 1;
    feed("40 40 00 0b 52 01  00 05 00 01 01"); /* publishes as this pid again */
    g_owner_pid = getpid() + 1;
    {
        u32 before = g_rg.seq;
        cpnav_fini();
        EXPECT(g_rg.seq == before, "exit hook published from a process that is not the owner");
    }
    g_owner_pid = getpid();
    EXPECT(cpnav_on_msg(0, 0x4e09, (const u8 *)"", 0) == 0, "non-52xx message consumed");
    EXPECT(cpnav_on_msg(0, 0x5204, (const u8 *)"\0\6\0\0\0\x2a", 6) == 1, "5204 not consumed");

    /* 4. rejection switches the additions off for the retry */
    cpnav_on_msg(0, 0x1d03, (const u8 *)"\0\4\0\x1e", 4);
    EXPECT(g_disable_ident == 1, "rejection did not disable additions");
    build_ident(); check_ident(0);

    /* 5. a malformed frame (param length past the end) must not crash or loop */
    cpnav_on_msg(0, 0x5201, (const u8 *)"\0\xff\0\1\1", 5);
    cpnav_on_msg(0, 0x5202, (const u8 *)"\0\2\0\1", 4);

    /* 6. patch_code on a live function: the new instruction runs, the page is read+execute again */
    {
        u32 *code = mmap(0, 4096, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
        int (*fn)(void) = (int (*)(void))code;
        u32 w2[2] = {0xe3a00002u, 0xe12fff1eu}; /* mov r0, #2 ; bx lr */
        int err = -1, warn = -1, r;
        char maps[256], line[256];
        FILE *f;
        code[0] = 0xe3a00001u;                  /* mov r0, #1 */
        code[1] = 0xe12fff1eu;                  /* bx lr */
        mprotect(code, 4096, PROT_READ | PROT_EXEC);
        __builtin___clear_cache((char *)code, (char *)(code + 2));
        EXPECT(fn() == 1, "test function before the patch");
        r = patch_code((u32)code + 0, w2, 1, &err, &warn);
        EXPECT(r == 0 && warn == 0 && err == 0, "patch_code: r %d warn %d err %d", r, warn, err);
        EXPECT(fn() == 2, "the patched instruction runs");
        snprintf(maps, sizeof(maps), "%08x-", (u32)code);
        f = fopen("/proc/self/maps", "r");
        r = 0;
        while (f && fgets(line, sizeof(line), f))
            if (!strncmp(line, maps, strlen(maps)))
                r = !strncmp(line + strlen(maps) + 9, "r-x", 3);
        if (f)
            fclose(f);
        EXPECT(r, "the page is read+execute after the patch");
        munmap(code, 4096);
    }

    /* 6b. a page that cannot be made writable (shared from a read-only file): refused with
     * errno, nothing written */
    {
        static u8 zero[4096];
        u32 w = 0xe3a00002u;
        int fd = open("/tmp/cpnav-ro", O_RDWR | O_CREAT | O_TRUNC, 0644), err = 0, warn = 0, r;
        u32 *ro;
        write(fd, zero, sizeof(zero));
        close(fd);
        fd = open("/tmp/cpnav-ro", O_RDONLY);
        ro = mmap(0, 4096, PROT_READ, MAP_SHARED, fd, 0);
        r = patch_code((u32)ro, &w, 1, &err, &warn);
        EXPECT(r == -1 && err == EACCES && ro[0] == 0, "read-only shared page: r %d err %d word %08x", r, err, ro[0]);
        munmap(ro, 4096);
        close(fd);
    }

    /* 7. the RAM marker: kept until HOOK_PROVEN_MSGS messages went through the hook */
    {
        int i;
        unlink(UNPROVEN);
        EXPECT(!file_exists(UNPROVEN), "no marker to start with");
        EXPECT(hook_mark() == 0 && file_exists(UNPROVEN), "marker written");
        g_hook_msgs = 0;
        for (i = 0; i < (int)HOOK_PROVEN_MSGS - 1; i++)
            cpnav_on_msg(0, 0x4e09, (const u8 *)"", 0);
        EXPECT(file_exists(UNPROVEN), "marker kept after %u messages", HOOK_PROVEN_MSGS - 1);
        cpnav_on_msg(0, 0x4e09, (const u8 *)"", 0);
        EXPECT(!file_exists(UNPROVEN), "marker removed after %u messages", HOOK_PROVEN_MSGS);
        cpnav_on_msg(0, 0x4e09, (const u8 *)"", 0);
        EXPECT(g_hook_msgs == HOOK_PROVEN_MSGS, "counter stops at %u", HOOK_PROVEN_MSGS);
    }

    printf("%s (%d failures)\n", fails ? "TESTS FAILED" : "ALL TESTS PASSED", fails);
    printf("--- RAM log:\n");
    fflush(stdout);
    system("cat /dev/shmem/cpnav.log");
    return fails != 0;
}
