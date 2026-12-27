/* SPDX-License-Identifier: GPL-2.0-or-later */
/* The game's sound effects in the car. They are mixed here and played on the unit's alert channel (ANN3) with its own audio library,
 * the way the wireless CarPlay receiver plays a navigation prompt: the menus (wl) are first asked to lower the car's audio, which also
 * lets the channel play, and are told when the game has been quiet for a while. Without a phone on CarPlay nothing is lowered and
 * the channel stays inactive: the game is silent and plays on.
 *
 * The game only leaves orders in a ring; a thread of its own mixes and waits for the library, so the game never waits for the car.
 * The library's calls (from the wireless receiver's notes, audio/src/nvaudio.h there): open takes only the connection's name, info
 * gives its format, write moves one fragment and waits up to its timeout for room (status 3 when there was none, 4 while the
 * connection is inactive), close waits until it has been played. */
#include <dlfcn.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <sys/socket.h>
#include <netinet/in.h>

#include "doomtype.h"
#include "i_sound.h"
#include "w_wad.h"
#include "z_zone.h"
#include "m_misc.h"

#define LIBRARY "/mnt/app/armle/usr/lib/libnvaudio.so"
#define CONNECTION "ANN3"
#define WL_PORT 57345                 /* the menus' audio port, as the receiver uses it */
#define VOICES 16
#define QUIET_MS 1500                 /* this long without a sound: closed, and the car's audio comes back */
#define DUCK_MS 3000                  /* what each request to lower says; asked again before it runs out */
#define INACTIVE_MS 3000              /* the car didn't let it play for this long: given up until the next sound */
#define TIMEOUT_MS 30u

struct info { uint32_t samples, channels, size, fragments, rate; uint8_t asad, read, pad[2]; char path[30]; uint8_t pad2[2]; };
static int (*pcm_open)(void **, const char *);
static int (*pcm_info)(void *, struct info *);
static int (*pcm_write)(void *, const void *, uint32_t, const uint8_t *, uint32_t);
static int (*pcm_close)(void *);

/* ---- the game's side: orders in a ring for the thread */
enum { START = 1, STOP, VOLUME };
struct order { int what, voice, vol; unsigned gen; const unsigned char *data; uint32_t len, rate; };
#define ORDERS 64
static struct order orders[ORDERS];
static volatile unsigned orders_in, orders_out;
static unsigned started[VOICES];      /* the game's: the last sound started on each voice, 0 after a stop */
static volatile unsigned done[VOICES];/* the thread's: the last one it finished */
static boolean prefix;
static volatile int ending, ended;

static void order(int what, int voice, int vol, const unsigned char *data, uint32_t len, uint32_t rate) {
    struct order *o;
    if (orders_in - orders_out >= ORDERS) return;           /* the thread is far behind: this one is lost */
    o = &orders[orders_in % ORDERS];
    o->what = what; o->voice = voice; o->vol = vol; o->gen = started[voice]; o->data = data; o->len = len; o->rate = rate;
    __sync_synchronize();
    orders_in++;
}

/* ---- the thread's side */
struct voice { const unsigned char *s; uint32_t len, pos, step; int vol; unsigned gen; };
static struct voice voices[VOICES];
static void *pcm;
static struct info out;
static unsigned char *buf;
static int sock = -1, ducked;
static unsigned seq = 1000000;
static uint32_t duck_at, quiet_since, inactive_since;

static uint32_t now_ms(void) {
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return (uint32_t) t.tv_sec * 1000u + (uint32_t) (t.tv_nsec / 1000000);
}

static void sleep_ms(unsigned ms) {
    struct timespec t;
    t.tv_sec = ms / 1000; t.tv_nsec = (long) (ms % 1000) * 1000000L;
    nanosleep(&t, NULL);
}

static void tell_wl(const char *what, unsigned ms) {
    struct sockaddr_in a;
    char m[64];
    if (sock < 0) sock = socket(AF_INET, SOCK_DGRAM, 0);
    if (sock < 0) return;
    memset(&a, 0, sizeof a);
#ifdef DOOM_UNIT
    a.sin_len = sizeof a;
#endif
    a.sin_family = AF_INET;
    a.sin_port = (uint16_t) ((WL_PORT & 255) << 8 | WL_PORT >> 8);
    a.sin_addr.s_addr = 0x0100007f;           /* 127.0.0.1 */
    snprintf(m, sizeof m, "WLAUDIO 1 %u %s %u%s", seq++, what, ms, strcmp(what, "duck") ? "" : " -");
    sendto(sock, m, strlen(m), 0, (const struct sockaddr *) &a, sizeof a);
}

static void finish(int v) {
    if (voices[v].s) done[v] = voices[v].gen;
    voices[v].s = NULL;
}

static void take_orders(void) {
    while (orders_out != orders_in) {
        struct order o;
        struct voice *v;
        __sync_synchronize();
        o = orders[orders_out % ORDERS];
        orders_out++;
        v = &voices[o.voice];
        if (o.what == START) {
            finish(o.voice);
            v->s = o.data; v->len = o.len; v->pos = 0; v->vol = o.vol; v->gen = o.gen;
            v->step = (uint32_t) (((uint64_t) o.rate << 16) / (out.rate ? out.rate : 48000));
        } else if (o.what == STOP) {
            finish(o.voice);
        } else if (v->s && v->gen == o.gen) {
            v->vol = o.vol;
        }
    }
}

static int playing(void) {
    int i;
    for (i = 0; i < VOICES; i++) if (voices[i].s) return 1;
    return 0;
}

static void close_out(const char *why) {
    if (pcm) pcm_close(pcm);
    pcm = NULL;
    if (ducked) tell_wl("unduck", 500);
    ducked = 0;
    fprintf(stderr, "sound: closed (%s)\n", why);
}

static int open_out(void) {
    int st;
    void *p = NULL;
    if (!ducked) { tell_wl("duck", DUCK_MS); ducked = 1; duck_at = now_ms(); }
    st = pcm_open(&p, CONNECTION);
    if (st || !p) { fprintf(stderr, "sound: %s not opened (status %d)\n", CONNECTION, st); return -1; }
    memset(&out, 0, sizeof out);
    st = pcm_info(p, &out);
    if (st || out.read || out.asad || !out.samples || !out.rate || !out.channels || out.channels > 8 || (out.size != 2 && out.size != 4)) {
        fprintf(stderr, "sound: %s can't be used: status %d, %u Hz %u ch %u B, %u frames, metadata %u, read %u\n", CONNECTION, st,
                out.rate, out.channels, out.size, out.samples, out.asad, out.read);
        pcm_close(p);
        return -1;
    }
    free(buf);
    buf = malloc(out.samples * out.channels * out.size);
    if (!buf) { pcm_close(p); return -1; }
    pcm = p;
    quiet_since = now_ms();
    inactive_since = 0;
    fprintf(stderr, "sound: %s opened: %u Hz %u ch %u B, %u frames x %u\n", CONNECTION, out.rate, out.channels, out.size, out.samples,
            out.fragments);
    return 0;
}

/* one fragment of all the voices, at the connection's own rate, on each of its channels */
static void mix(void) {
    uint32_t f, c;
    int i;
    for (f = 0; f < out.samples; f++) {
        int sum = 0;
        for (i = 0; i < VOICES; i++) {
            struct voice *v = &voices[i];
            uint32_t at, frac;
            int a, b;
            if (!v->s) continue;
            at = v->pos >> 16; frac = v->pos & 0xffff;
            if (at >= v->len) { finish(i); continue; }
            a = v->s[at] - 128;
            b = (at + 1 < v->len ? v->s[at + 1] : 128) - 128;
            sum += ((a << 8) + (int) (((b - a) * 256 * (int) (frac >> 4)) >> 12)) * v->vol / 127;
            v->pos += v->step;
        }
        sum = sum * 3 / 4;
        if (sum > 32767) sum = 32767;
        if (sum < -32768) sum = -32768;
        for (c = 0; c < out.channels; c++) {
            if (out.size == 2) ((int16_t *) buf)[f * out.channels + c] = (int16_t) sum;
            else ((int32_t *) buf)[f * out.channels + c] = sum * 65536;
        }
    }
}

static void *sound_thread(void *unused) {
    int pending = 0, logged = 0;
    (void) unused;
    for (;;) {
        uint32_t now;
        int st;
        take_orders();
        if (ending) {
            if (pcm || ducked) close_out("the game ends");
            ended = 1;
            return NULL;
        }
        now = now_ms();
        if (!pcm) {
            int i;
            if (!playing()) { sleep_ms(10); continue; }
            if (open_out()) {
                for (i = 0; i < VOICES; i++) finish(i);
                if (ducked) tell_wl("unduck", 500);
                ducked = 0;
                sleep_ms(1000);
                continue;
            }
        }
        if (!pending) { mix(); pending = 1; }
        st = pcm_write(pcm, buf, out.samples * out.channels * out.size, NULL, TIMEOUT_MS);
        now = now_ms();
        if (st == 0) { pending = 0; inactive_since = 0; logged = 0; }
        else if (st != 3) {
            if (!inactive_since) inactive_since = now;
            if (!logged) { fprintf(stderr, "sound: the car doesn't play it (status %d)\n", st); logged = 1; }
            if (now - inactive_since > INACTIVE_MS) {
                int i;
                for (i = 0; i < VOICES; i++) finish(i);
                pending = 0;
                close_out("not played");
                continue;
            }
            pending = 0;
            sleep_ms(out.samples * 1000 / out.rate + 1);
        }
        if (playing() || pending) quiet_since = now;
        else if (now - quiet_since > QUIET_MS) { close_out("quiet"); continue; }
        if (ducked && now - duck_at > DUCK_MS - 1000) { tell_wl("duck", DUCK_MS); duck_at = now; }
    }
}

static void sound_end(void) {
    int i;
    if (!pcm_open || ending) return;
    ending = 1;
    for (i = 0; i < 50 && !ended; i++) sleep_ms(10);
}

/* the game ends: through I_ShutdownSound (src/unit.c, and the game's own end), at most half a second */
/* ---- the game's sound module */
static boolean Init(boolean use_sfx_prefix) {
    const char *path = getenv("DOOM_SOUND_LIBRARY");
    void *lib = dlopen(path ? path : LIBRARY, RTLD_NOW);
    pthread_t t;
    prefix = use_sfx_prefix;
    if (!lib) { fprintf(stderr, "sound: no audio library (%s): silent\n", dlerror()); return false; }
    pcm_open = (int (*)(void **, const char *)) dlsym(lib, "nvaudio_pcm_open");
    pcm_info = (int (*)(void *, struct info *)) dlsym(lib, "nvaudio_pcm_info");
    pcm_write = (int (*)(void *, const void *, uint32_t, const uint8_t *, uint32_t)) dlsym(lib, "nvaudio_pcm_write");
    pcm_close = (int (*)(void *)) dlsym(lib, "nvaudio_pcm_close");
    if (!pcm_open || !pcm_info || !pcm_write || !pcm_close) { fprintf(stderr, "sound: the audio library lacks a call: silent\n"); pcm_open = NULL; return false; }
    if (pthread_create(&t, NULL, sound_thread, NULL)) { pcm_open = NULL; return false; }
    return true;
}

static void Shutdown(void) { sound_end(); }

static void lump_name(sfxinfo_t *sfx, char *name) {
    if (sfx->link) sfx = sfx->link;
    M_snprintf(name, 9, prefix ? "ds%s" : "%s", sfx->name);
}

static int GetSfxLumpNum(sfxinfo_t *sfx) {
    char name[9];
    lump_name(sfx, name);
    return W_CheckNumForName(name);
}

static void Update(void) {}

/* the game's sound lumps: format 3, the rate, the length, 16 bytes before and after the samples (unsigned 8 bits) */
static int StartSound(sfxinfo_t *sfx, int voice, int vol, int sep) {
    const unsigned char *d;
    uint32_t len, rate, size;
    (void) sep;                       /* one loudspeaker channel */
    if (voice < 0 || voice >= VOICES || sfx->lumpnum < 0) return -1;
    size = W_LumpLength(sfx->lumpnum);
    d = W_CacheLumpNum(sfx->lumpnum, PU_STATIC);
    if (size < 8 || d[0] != 3 || d[1] != 0) return -1;
    rate = d[2] | d[3] << 8;
    len = d[4] | d[5] << 8 | (uint32_t) d[6] << 16 | (uint32_t) d[7] << 24;
    if (len > size - 8 || len <= 32 || rate < 4000 || rate > 48000) return -1;
    if (len - 32 > 65535) len = 65535 + 32;
    started[voice]++;
    if (!started[voice]) started[voice]++;
    order(START, voice, vol < 0 ? 0 : vol > 127 ? 127 : vol, d + 8 + 16, len - 32, rate);
    return voice;
}

static void StopSound(int voice) {
    if (voice < 0 || voice >= VOICES || !started[voice]) return;
    order(STOP, voice, 0, NULL, 0, 0);
    started[voice] = 0;
}

static void UpdateSoundParams(int voice, int vol, int sep) {
    (void) sep;
    if (voice >= 0 && voice < VOICES && started[voice]) order(VOLUME, voice, vol < 0 ? 0 : vol > 127 ? 127 : vol, NULL, 0, 0);
}

static boolean SoundIsPlaying(int voice) {
    return voice >= 0 && voice < VOICES && started[voice] && done[voice] != started[voice];
}

static void CacheSounds(sfxinfo_t *sounds, int num) { (void) sounds; (void) num; }

static snddevice_t devices[] = {SNDDEVICE_SB, SNDDEVICE_PAS, SNDDEVICE_GUS, SNDDEVICE_WAVEBLASTER, SNDDEVICE_SOUNDCANVAS, SNDDEVICE_AWE32};

sound_module_t unit_sound_module = {devices, arrlen(devices), Init, Shutdown, GetSfxLumpNum, Update, UpdateSoundParams, StartSound,
                                    StopSound, SoundIsPlaying, CacheSounds};
