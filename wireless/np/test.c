/* SPDX-License-Identifier: GPL-3.0-or-later
 * Host test of libwlcp_np (np.c built with NP_TEST for 32-bit ARM Linux, run under qemu-arm): link packets made as wlcpd's
 * iap2_link.c makes them, fed in pieces, and the file the menus read. */
#include "np.c"
#include <stdlib.h>
#include <sys/stat.h>

static int n, bad;
static void ok(int c, const char *what)
{
    n++;
    if (!c) {
        bad++;
        printf("FAIL %s\n", what);
    }
}

static u8 pkt[4096];
static u32 plen;

/* a link packet around payload p (header as iap2_link.c: FF 5A, length, control, seq, ack, session, checksum) */
static void packet(const u8 *p, u32 n0, u8 seq)
{
    u8 *b = pkt;
    u32 total = 9 + n0 + (n0 ? 1 : 0);
    b[0] = 0xFF; b[1] = 0x5A; b[2] = (u8)(total >> 8); b[3] = (u8)total; b[4] = 0x40; b[5] = seq; b[6] = 0; b[7] = 10;
    b[8] = cksum(b, 8);
    memcpy(b + 9, p, n0);
    if (n0)
        b[9 + n0] = cksum(p, n0);
    plen = total;
}

static u8 msg[2048];
static u32 mlen;
static u32 at_group;
static void begin(u32 id) { msg[0] = 0x40; msg[1] = 0x40; msg[4] = (u8)(id >> 8); msg[5] = (u8)id; mlen = 6; }
static void param(u32 id, const void *v, u32 n0)
{
    msg[mlen] = (u8)((n0 + 4) >> 8); msg[mlen + 1] = (u8)(n0 + 4); msg[mlen + 2] = (u8)(id >> 8); msg[mlen + 3] = (u8)id;
    memcpy(msg + mlen + 4, v, n0);
    mlen += n0 + 4;
}
static void group(u32 id) { at_group = mlen; msg[mlen + 2] = (u8)(id >> 8); msg[mlen + 3] = (u8)id; mlen += 4; }
static void group_end(void) { u32 l = mlen - at_group; msg[at_group] = (u8)(l >> 8); msg[at_group + 1] = (u8)l; }
static void end(void) { msg[2] = (u8)(mlen >> 8); msg[3] = (u8)mlen; }

static char file[2048];
static int read_file(void)
{
    FILE *f = fopen(out_path, "r");
    size_t k;
    file[0] = 0;
    if (!f)
        return 0;
    k = fread(file, 1, sizeof file - 1, f);
    file[k] = 0;
    fclose(f);
    return 1;
}

static void update(const char *t, const char *ar, const char *al, int st, const char *ap)
{
    begin(0x5001);
    if (t || ar || al) {
        group(0);
        if (t) param(1, t, (u32)strlen(t) + 1);
        if (al) param(6, al, (u32)strlen(al) + 1);
        if (ar) param(12, ar, (u32)strlen(ar) + 1);
        { u8 d[4] = {0, 3, 0x0D, 0x40}; param(4, d, 4); }
        group_end();
    }
    if (st >= 0 || ap) {
        group(1);
        if (st >= 0) { u8 s = (u8)st; param(0, &s, 1); }
        { u8 e[4] = {0, 0, 0x27, 0x10}; param(1, e, 4); }
        if (ap) param(7, ap, (u32)strlen(ap) + 1);
        group_end();
    }
    end();
}

int main(void)
{
    u32 i;
    mkdir("/tmp/np-test", 0755);
    unlink(out_path);

    /* the detect bytes and a packet without payload first, as on a real link; then an update in pieces of 1 to 7 bytes */
    { u8 det[6] = {0xFF, 0x55, 0x02, 0x00, 0xEE, 0x10}; np_input(det, 6); }
    packet(0, 0, 1); np_input(pkt, plen);
    update("Song A", "Artist A", "Album A", 1, "Music");
    packet(msg, mlen, 2);
    for (i = 0; i < plen;) { u32 k = 1 + i % 7; if (i + k > plen) k = plen - i; np_input(pkt + i, k); i += k; }
    ok(read_file() && strcmp(file, "v=1\ntitle=Song A\nartist=Artist A\nalbum=Album A\napp=Music\nstatus=1\nduration=200000\n") == 0,
       "an update in small pieces: the file");

    /* only the status: the rest stays */
    update(0, 0, 0, 2, 0); packet(msg, mlen, 3); np_input(pkt, plen);
    ok(read_file() && strstr(file, "title=Song A\n") && strstr(file, "status=2\n"), "paused: title kept, status 2");

    /* garbage before, a bad payload checksum (dropped), then a good one with line breaks and UTF-8 */
    { u8 junk[5] = {1, 0xFF, 0x00, 0x5A, 0xFF}; np_input(junk, 5); }
    update("Bad", 0, 0, -1, 0); packet(msg, mlen, 4); pkt[plen - 1] ^= 1; np_input(pkt, plen);
    ok(read_file() && !strstr(file, "Bad"), "a packet with a wrong checksum changes nothing");
    update("Line\nbreak \xc3\xa9t\xc3\xa9", "Bj\xc3\xb6rk", 0, 1, 0); packet(msg, mlen, 5); np_input(pkt, plen);
    ok(read_file() && strstr(file, "title=Line break \xc3\xa9t\xc3\xa9\n") && strstr(file, "artist=Bj\xc3\xb6rk\n") && strstr(file, "album=Album A\n"),
       "after garbage: line breaks as blanks, UTF-8 as it came, album kept");

    /* route guidance and a second message in one payload: only 0x5001 counts */
    {
        u8 two[600]; u32 k;
        begin(0x5201); param(0, "\x00\x01", 2); end(); memcpy(two, msg, mlen); k = mlen;
        update("Song B", "Artist B", 0, 1, 0); memcpy(two + k, msg, mlen); k += mlen;
        packet(two, k, 6); np_input(pkt, plen);
    }
    ok(read_file() && strstr(file, "title=Song B\n") && strstr(file, "artist=Artist B\n"), "two messages in one packet: the second read");

    /* a long title: cut, never past the buffer */
    {
        char longt[400]; memset(longt, 'x', sizeof longt - 1); longt[sizeof longt - 1] = 0;
        update(longt, 0, 0, -1, 0); packet(msg, mlen, 7); np_input(pkt, plen);
        read_file();
        { char *t = strstr(file, "title=") + 6; char *e = strchr(t, '\n'); ok(e && e - t == 255, "the cut title: 255 bytes"); }
    }

    /* the session link closes: the file goes, and nothing old comes back with the next update */
    np_closed();
    ok(!read_file(), "closed: no file");
    update("Song B", "Artist B", 0, 1, 0); packet(msg, mlen, 1); np_input(pkt, plen);
    ok(read_file() && strstr(file, "title=Song B\n"), "the same song again after a close: written again");
    np_closed();
    update("Song C", 0, 0, 1, 0); packet(msg, mlen, 1); np_input(pkt, plen);
    ok(read_file() && strstr(file, "title=Song C\nartist=\nalbum=\napp=\n"), "after a new link: only what came since");

    /* a malformed parameter length: no crash, nothing read past it */
    begin(0x5001); group(0); param(1, "Z", 2); group_end(); msg[at_group + 1] = 0xFF; end(); packet(msg, mlen, 2); np_input(pkt, plen);
    ok(read_file() && strstr(file, "title=Song C\n"), "a group longer than its message: left out");

    printf("np: %d checks, %d failed\n", n, bad);
    return bad != 0;
}
