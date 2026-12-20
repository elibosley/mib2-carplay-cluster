/*
 * Host test for cpnav.c: runs the real identification wrappers, start request and route guidance
 * decoding against fakes that copy the driver's packet code byte for byte (from the disassembly of
 * packet_addparam_blob / packet_addparam_nodata in ipod-drvr-iap2.so). Build as 32-bit ARM so the
 * packet struct offsets match; run under qemu-arm.
 */
#define START_QUICK_US 400000u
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
static volatile int sent_id;
static int sends;
static u8 sent_params[256];
static u32 sent_len;
static void *fake_pop(void *ctx) { memset(&g_pkt, 0, sizeof(g_pkt)); memset(pktbuf, 0, sizeof(pktbuf)); g_pkt.base = pktbuf; g_pkt.cap = sizeof(pktbuf); return &g_pkt; }
static int fake_push(void *ctx, void *pkt) { return 0; }
static int fake_send(void *ctx, void *pkt, int id)
{
    struct fakepkt *p = pkt;
    sent_len = p->plen;
    memcpy(sent_params, p->msg + 6, p->plen);
    sends++;
    __sync_synchronize();
    sent_id = id;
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
    my_sendmsgs(&g_pkt, &g_pkt);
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
    /* complete parameter 30: 86 bytes */
    static const u8 want30[] = {0x00, 0x56, 0x00, 0x1e,
        0x00, 0x06, 0x00, 0x00, 0x00, 0x10,
        0x00, 0x22, 0x00, 0x01, 0x52, 0x6f, 0x75, 0x74, 0x65, 0x47, 0x75, 0x69, 0x64, 0x61, 0x6e, 0x63, 0x65,
        0x44, 0x69, 0x73, 0x70, 0x6c, 0x61, 0x79, 0x43, 0x6f, 0x6d, 0x70, 0x6f, 0x6e, 0x65, 0x6e, 0x74, 0x00,
        0x00, 0x06, 0x00, 0x02, 0x01, 0x00, 0x00, 0x06, 0x00, 0x03, 0x01, 0x00, 0x00, 0x06, 0x00, 0x04, 0x01, 0x00,
        0x00, 0x06, 0x00, 0x05, 0x01, 0x00, 0x00, 0x06, 0x00, 0x06, 0x00, 0x06,
        0x00, 0x06, 0x00, 0x07, 0x01, 0x00, 0x00, 0x06, 0x00, 0x08, 0x00, 0x06};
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
    if (expect_added) EXPECT(v && n == sizeof(want30) - 4 && !memcmp(v - 4, want30, sizeof(want30)), "param 30 wrong (n=%u)", n);
    else EXPECT(!v, "param 30 present in stock identification");
    EXPECT(g_ident_added == expect_added, "g_ident_added=%d", g_ident_added);
}

static char g_pps[700];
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

/* ---- a pretend iPhone: link frames, read back by the driver through the hooked table ---- */
static u8 wire[300000];
static u32 wn, wr;
static u8 tx_seq;
#define SESS_CTL 10
#define SESS_FILE 11

static u8 neg_sum(const u8 *p, u32 n) { u8 c = 0; while (n--) c += *p++; return (u8)(0 - c); }

static void put_frame(u8 ctl, u8 seq, u8 sess, const u8 *pl, u32 n)
{
    u8 *h = wire + wn;
    u32 total = 9 + (n ? n + 1 : 0);
    h[0] = 0xff; h[1] = 0x5a; h[2] = (u8)(total >> 8); h[3] = (u8)total;
    h[4] = ctl; h[5] = seq; h[6] = 0; h[7] = sess; h[8] = neg_sum(h, 8);
    if (n) { memcpy(h + 9, pl, n); h[9 + n] = neg_sum(pl, n); }
    wn += total;
}

static void put_syn(void)
{
    static const u8 syn[] = {1, 5, 0xff, 0xff, 0x03, 0xe8, 0x00, 0x17, 3, 3, SESS_FILE, 1, 1, SESS_CTL, 0, 1};
    put_frame(0xc0, tx_seq, 0, syn, sizeof(syn));
}

static u32 put_msg(u8 *m, u32 id, const u8 *params, u32 n)
{
    m[0] = m[1] = 0x40; m[2] = (u8)((n + 6) >> 8); m[3] = (u8)(n + 6); m[4] = (u8)(id >> 8); m[5] = (u8)id;
    memcpy(m + 6, params, n);
    return n + 6;
}

/* stands in for usbdevice_data_recv: up to len bytes of what the iPhone sent */
static u32 chunk;
static int stock_recv_fn(void *dev, u8 *buf, int len, int timeout)
{
    u32 n = wn - wr;
    if (n > (u32)len) n = (u32)len;
    if (chunk && n > chunk) n = chunk;
    memcpy(buf, wire + wr, n);
    wr += n;
    return (int)n;
}

/* the driver's read loop; what it gets must be exactly what the iPhone sent */
static void pump(void)
{
    static u8 got[sizeof(wire)];
    u32 n = 0;
    int r;
    while ((r = my_recv(0, got + n, 4096, 10)) > 0)
        n += (u32)r;
    EXPECT(n == wn && !memcmp(got, wire, wn), "the driver's bytes changed (%u of %u)", n, wn);
    wn = wr = 0;
}

static void say(u32 id, const u8 *params, u32 n)
{
    static u8 m[70000];
    u32 len = put_msg(m, id, params, n);
    put_frame(0x40, ++tx_seq, SESS_CTL, m, len);
    pump();
}

static u32 unhex(const char *hex, u8 *b)
{
    u32 n = 0;
    while (*hex) {
        unsigned x;
        while (*hex == ' ') hex++;
        if (!*hex) break;
        sscanf(hex, "%2x", &x);
        b[n++] = (u8)x;
        hex += 2;
    }
    return n;
}

/* a whole message as hex, sent in one frame */
static void feed(const char *hex)
{
    u8 b[256];
    u32 n = unhex(hex, b);
    put_frame(0x40, ++tx_seq, SESS_CTL, b, n);
    pump();
}

static int wait_sent(void)
{
    int i;
    for (i = 0; i < 300 && !sent_id; i++)
        usleep(10000);
    return sent_id;
}

static void link_tests(void)
{
    static u8 big[70000], zeros[65529];
    u8 m[256], a[64], raw[600];
    u32 n, i, k, before;

    /* every split of a frame across reads gives the same result */
    for (chunk = 1; chunk <= 40; chunk++) {
        u8 d[] = {0, 8, 0, 0x0a, 0, 0, 1, 0};
        d[7] = (u8)chunk;
        say(0x5201, d, 8);
        EXPECT(g_rg.dist_next == 256 + chunk, "reads of %u: dist %u", chunk, g_rg.dist_next);
    }
    chunk = 0;
    /* a message spread over three frames, with an ACK and another session's frame between */
    n = put_msg(m, 0x5201, (const u8 *)"\0\10\0\x0a\0\0\x03\xe8", 8);
    put_frame(0x40, ++tx_seq, SESS_CTL, m, 3);
    put_frame(0x40, tx_seq, 0, 0, 0);
    put_frame(0x40, ++tx_seq, SESS_FILE, (const u8 *)"@@artwork", 9);
    put_frame(0x40, ++tx_seq, SESS_CTL, m + 3, 5);
    put_frame(0x40, ++tx_seq, SESS_CTL, m + 8, n - 8);
    pump();
    EXPECT(g_rg.dist_next == 1000, "split message: dist %u", g_rg.dist_next);
    /* a frame sent again is not handled twice */
    n = put_msg(m, 0x5201, (const u8 *)"\0\10\0\x0a\0\0\0\x05", 8);
    before = g_rg_updates;
    put_frame(0x40, ++tx_seq, SESS_CTL, m, n);
    put_frame(0x40, tx_seq, SESS_CTL, m, n);
    put_frame(0x40, (u8)(tx_seq - 1), SESS_CTL, m, n);
    pump();
    EXPECT(g_rg_updates == before + 1, "resent frame handled %u times", g_rg_updates - before);
    /* a damaged frame is dropped, the good copy that follows counts */
    put_frame(0x40, ++tx_seq, SESS_CTL, m, n);
    wire[wn - 3] ^= 0x55;
    put_frame(0x40, tx_seq, SESS_CTL, m, n);
    pump();
    EXPECT(g_rg_updates == before + 2, "damaged frame: %u updates", g_rg_updates - before);
    /* noise before a frame, also noise that starts like one */
    memcpy(wire + wn, "\xff\x55\x02\x00\xee\x10\xff\xff\x5a\x00", 10); wn += 10;
    put_frame(0x40, ++tx_seq, SESS_CTL, m, n);
    pump();
    EXPECT(g_rg_updates == before + 3, "after noise: %u updates", g_rg_updates - before);
    /* a lost first part does not swallow the next message */
    put_frame(0x40, ++tx_seq, SESS_CTL, m, 4);
    tx_seq++;
    put_frame(0x40, ++tx_seq, SESS_CTL, m, n);
    pump();
    EXPECT(g_rg_updates == before + 4, "after a gap: %u updates", g_rg_updates - before);
    /* two messages in one frame */
    memcpy(raw, m, n); memcpy(raw + n, m, n);
    put_frame(0x40, ++tx_seq, SESS_CTL, raw, 2 * n);
    pump();
    EXPECT(g_rg_updates == before + 6, "two in one frame: %u updates", g_rg_updates - before);
    /* the largest message (64 KB in 4 KB frames) is skipped whole */
    i = put_msg(big, 0x5201, zeros, 65529);
    for (k = 0; k < i; k += 4000)
        put_frame(0x40, ++tx_seq, SESS_CTL, big + k, i - k > 4000 ? 4000 : i - k);
    put_frame(0x40, ++tx_seq, SESS_CTL, m, n);
    pump();
    EXPECT(g_rg_updates == before + 7, "after a 64 KB message: %u updates", g_rg_updates - before);
    /* random bytes: no crash, no change to what the driver reads, and it recovers */
    srand(1);
    for (k = 0; k < 2000; k++) {
        chunk = (u32)rand() % 70;
        n = (u32)rand() % sizeof(raw);
        for (i = 0; i < n; i++)
            raw[i] = (rand() & 3) ? (u8)rand() : (rand() & 1) ? 0xff : 0x5a;
        memcpy(wire + wn, raw, n); wn += n;
        for (i = 0; i < sizeof(a); i++) a[i] = (u8)rand();
        put_frame(0x40, (u8)rand(), SESS_CTL, a, (u32)rand() % sizeof(a));
        pump();
    }
    chunk = 0;
    g_fr.hn = 0;
    put_syn();
    say(0x5201, (const u8 *)"\0\10\0\x0a\0\0\0\x63", 8);
    EXPECT(g_rg.dist_next == 99, "after random bytes: dist %u", g_rg.dist_next);
}

int main(void)
{
    (void)module_loaded; /* realdrv.c tests it, with the real modules */
    char pps[700];
    FILE *f;
    size_t r;

    f_blob = fake_blob; f_nodata = fake_nodata; f_send = fake_send; f_pop = fake_pop; f_push = fake_push;
    orig_sendmsgs = stock_send; orig_recvmsgs = stock_recv; orig_last = stock_last; orig_recv = stock_recv_fn;
    mkdir("/ramdisk", 0777); mkdir("/ramdisk/pps", 0777);

    /* 1. identification with additions, both with and without a param after the last builder */
    last_adds = 0; build_ident(); check_ident(1);
    last_adds = 1; build_ident(); check_ident(1);

    /* 2. the start request goes out after both accept and auth, never from the reading thread, and
     * again until the iPhone answers */
    put_syn(); pump();
    EXPECT(g_rx.ctl == SESS_CTL, "control session %u", g_rx.ctl);
    say(0x1d02, 0, 0);
    EXPECT(!g_sent_start, "start before auth");
    say(0xaa05, 0, 0);
    EXPECT(g_sent_start && !sent_id, "start must not go out from the reading thread");
    {
        static const u8 want[] = {0x00, 0x06, 0x00, 0x00, 0x00, 0x10, 0x00, 0x04, 0x00, 0x01,
                                  0x00, 0x04, 0x00, 0x02, 0x00, 0x04, 0x00, 0x03};
        EXPECT(wait_sent() == 0x5200, "start not sent (id %x)", sent_id);
        EXPECT(sent_len == sizeof(want) && !memcmp(sent_params, want, sizeof(want)), "start body wrong (len %u)", sent_len);
    }
    say(0xaa05, 0, 0);
    EXPECT(sends == 1, "a second authentication message sent another start");
    usleep(START_QUICK_US + START_QUICK_US / 2);
    EXPECT(sends == 2, "no answer: %d starts, expected 2", sends);
    say(0x5201, (const u8 *)"\0\5\0\1\0", 5); /* no route: an answer too */
    usleep(2 * START_QUICK_US);
    EXPECT(sends == 2, "answered: %d starts, expected still 2", sends);
    sends = 1;
    /* a new link asks again; one that drops inside the delay sends nothing */
    put_syn(); pump();
    EXPECT(!g_answered, "the old link's answer counts for the new one");
    say(0x1d02, 0, 0); say(0xaa05, 0, 0);
    put_syn(); pump();
    say(0x1d02, 0, 0);
    usleep(START_DELAY_US + 300000);
    EXPECT(sends == 1, "%d starts sent, expected 1", sends);
    sent_id = 0;
    say(0xaa05, 0, 0);
    EXPECT(wait_sent() == 0x5200 && sends == 2, "no start on the new link");
    g_answered = 1; /* the tests below are not timed */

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
        EXPECT(strstr(pps, "side:n:-1\n") && strstr(pps, "angle:n:1000\n") && strstr(pps, "dist_dest:n:-1\n") &&
               strstr(pps, "time_dest:n:-1\n"), "what the iPhone did not send is not marked so:\n%s", pps);
        printf("--- PPS object after the two frames:\n%s", pps);
    }
    feed("40 40 00 1b 52 01  00 05 00 01 01  00 10 00 13 47 6f 6f 67 6c 65 20 4d 61 70 73 00");
    EXPECT(!strcmp(g_rg.source, "Google Maps"), "source '%s'", g_rg.source);

    /* 3b. a left-hand-traffic roundabout becomes current, 90 degrees left; its distance is not
     * the last turn's 350 m */
    feed("40 40 00 1c 52 02  00 06 00 01 00 08  00 05 00 03 21  00 05 00 08 01  00 06 00 0b ff a6");
    feed("40 40 00 0c 52 01  00 06 00 0d 00 08");
    read_pps();
    EXPECT(strstr(g_pps, "man_index:n:8\n") && strstr(g_pps, "man_type:n:33\n") && strstr(g_pps, "side:n:1\n") &&
           strstr(g_pps, "angle:n:-90\n") && strstr(g_pps, "dist_next:n:-1\n"), "roundabout:\n%s", g_pps);
    feed("40 40 00 22 52 01  00 08 00 0a 00 00 03 84  00 08 00 07 00 00 b7 98  00 0c 00 06 00 00 00 00 00 00 09 d8");
    read_pps();
    EXPECT(strstr(g_pps, "dist_next:n:900\n") && strstr(g_pps, "dist_dest:n:47000\n") && strstr(g_pps, "time_dest:n:2520\n"),
           "distance and arrival:\n%s", g_pps);
    /* an empty list for a moment, then the same turn: its distance stays */
    feed("40 40 00 0a 52 01  00 04 00 0d");
    feed("40 40 00 0c 52 01  00 06 00 0d 00 08");
    read_pps();
    EXPECT(strstr(g_pps, "man_index:n:8\n") && strstr(g_pps, "dist_next:n:900\n"), "same turn again:\n%s", g_pps);
    /* a new turn that comes with its distance */
    feed("40 40 00 14 52 01  00 06 00 0d 00 07  00 08 00 0a 00 00 00 c8");
    read_pps();
    EXPECT(strstr(g_pps, "man_index:n:7\n") && strstr(g_pps, "dist_next:n:200\n"), "next turn:\n%s", g_pps);
    /* the iPhone's marks for "no angle" (1000, -1000) */
    feed("40 40 00 17 52 02  00 06 00 01 00 09  00 05 00 03 21  00 06 00 0b 03 e8");
    EXPECT(find_man(9) && find_man(9)->angle == NO_ANGLE, "angle 1000");
    feed("40 40 00 17 52 02  00 06 00 01 00 09  00 05 00 03 21  00 06 00 0b fc 18");
    EXPECT(find_man(9) && find_man(9)->angle == NO_ANGLE, "angle -1000");
    feed("40 40 00 17 52 02  00 06 00 01 00 09  00 05 00 03 21  00 06 00 0b 00 00");
    EXPECT(find_man(9) && find_man(9)->angle == 0, "straight on is an angle");
    /* 3c. arrived: the route's turn and distance are cleared */
    feed("40 40 00 0b 52 01  00 05 00 01 02");
    read_pps();
    EXPECT(strstr(g_pps, "state:n:2\n") && strstr(g_pps, "active:n:0\n") && strstr(g_pps, "man_index:n:-1\n") &&
           strstr(g_pps, "man_type:n:-1\n") && strstr(g_pps, "dist_next:n:-1\n") && strstr(g_pps, "angle:n:1000\n") &&
           strstr(g_pps, "dist_dest:n:-1\n") && strstr(g_pps, "time_dest:n:-1\n"), "after arrival:\n%s", g_pps);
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
    say(0x5204, (const u8 *)"\0\6\0\0\0\x2a", 6);
    EXPECT(g_lane_updates == 1, "lane guidance not seen");

    /* 4. rejection switches the additions off for the retry */
    say(0x1d03, (const u8 *)"\0\4\0\x1e", 4);
    EXPECT(g_disable_ident == 1, "rejection did not disable additions");
    build_ident(); check_ident(0);

    /* 5. a malformed frame (param length past the end) must not crash or loop */
    say(0x5201, (const u8 *)"\0\xff\0\1\1", 5);
    say(0x5202, (const u8 *)"\0\2\0\1", 4);

    /* 6. the link layer */
    link_tests();

    printf("%s (%d failures)\n", fails ? "TESTS FAILED" : "ALL TESTS PASSED", fails);
    printf("--- RAM log:\n");
    fflush(stdout);
    system("head -60 /dev/shmem/cpnav.log");
    return fails != 0;
}
