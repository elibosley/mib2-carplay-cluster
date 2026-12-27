/* SPDX-License-Identifier: GPL-2.0-or-later */
/*
 * Doom on the screen of the MIB2 High: doomgeneric's platform functions. The picture goes to a window of the unit's own
 * window system; unit/run.sh brings that window to the front and takes it away. The menus (com.wlcp.hmi.Doom) send what is
 * touched and turned, and twice a second "P" while the car is parked, as text over UDP on this processor. Without "P" for
 * SILENT_MS, or on "Q", the game ends: nothing may stay in front of the reversing camera.
 */
#include <netinet/in.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/select.h>
#include <sys/socket.h>
#include <time.h>
#include <unistd.h>
#include "d_event.h"
#include "doomgeneric.h"
#include "doomkeys.h"
#include "doomstat.h"
#include "i_sound.h"
#include "unit.h"

#define W 800
#define H 480
#define BAR 80
#define SILENT_MS 2500
#define KILL_MS 1500
#define PORT 47321

struct color { uint32_t b:8, g:8, r:8, a:8; };      /* as in i_video.h */
extern struct color colors[256];
extern int maketic, key_nextweapon, usemouse, saveStringEnter;
extern void G_KeepGame(void);

static const char *ready;
static volatile int quit;           /* 1: end now */
static volatile uint32_t alive, quit_at;

uint32_t DG_GetTicksMs(void) {
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return (uint32_t) t.tv_sec * 1000u + (uint32_t) t.tv_nsec / 1000000u;
}

/* ---- from the menus: one thread reads, the game takes what's there once a tic */
struct in { char what; int a, b; uint32_t at; };
#define RING 64
static struct in ring[RING];
static volatile unsigned head, tail;

static void end_now(const char *why) {
    if (quit) return;
    printf("doom: ends: %s\n", why);
    fflush(stdout);
    quit_at = DG_GetTicksMs();
    quit = 1;
}

static void *listen_thread(void *arg) {
    int s = (int) (long) arg;
    for (;;) {
        fd_set f;
        struct timeval t = {0, 100000};
        char m[64];
        uint32_t now;
        FD_ZERO(&f);
        FD_SET(s, &f);
        if (select(s + 1, &f, NULL, NULL, &t) > 0) {
            int n = recv(s, m, sizeof m - 1, 0);
            struct in i = {0, 0, 0, 0};
            if (n > 0) {
                m[n] = 0;
                if (m[0] == 'P') alive = DG_GetTicksMs();
                else if (m[0] == 'Q') end_now("asked by the menus");
                else if (sscanf(m, "%c %d %d", &i.what, &i.a, &i.b) >= 2 && head - tail < RING) {
                    i.at = DG_GetTicksMs();         /* now, not when the game gets to it: it tells a tap from a hold */
                    ring[head % RING] = i;
                    __sync_synchronize();
                    head++;
                }
            }
        }
        now = DG_GetTicksMs();
        if ((int32_t) (now - alive) > SILENT_MS) end_now("the menus are silent");
        /* the game itself may be stuck (the card pulled out, the graphics): don't wait for it */
        if (quit && (int32_t) (now - quit_at) > KILL_MS) _exit(3);
    }
    return NULL;
}

static void listen_start(void) {
    struct sockaddr_in a;
    pthread_t t;
    int s = socket(AF_INET, SOCK_DGRAM, 0);
    memset(&a, 0, sizeof a);
#ifdef DOOM_UNIT
    a.sin_len = sizeof a;
#endif
    a.sin_family = AF_INET;
    a.sin_port = (uint16_t) ((PORT & 255) << 8 | PORT >> 8);
    a.sin_addr.s_addr = 0x0100007f;
    alive = DG_GetTicksMs();
    if (s < 0 || bind(s, (struct sockaddr *) &a, sizeof a) != 0 || pthread_create(&t, NULL, listen_thread, (void *) (long) s) != 0) {
        fprintf(stderr, "doom: cannot listen to the menus\n");
        exit(2);
    }
}

/* ---- the picture */
static void *dpy, *surf, *ctx, *win;
static unsigned tex[2];
static unsigned char game[320 * 200 * 3], bars[BAR * 2 * H * 3];

static void die(const char *what) {
    fprintf(stderr, "doom: %s\n", what);
    exit(2);
}

static unsigned shader(unsigned type, const char *text) {
    unsigned s = glCreateShader(type);
    int ok = 0;
    glShaderSource(s, 1, &text, NULL);
    glCompileShader(s);
    glGetShaderiv(s, 0x8B81, &ok);
    if (!ok) die("the shader isn't accepted");
    return s;
}

static void window_open(void) {
    static const int want[] = {0x3024, 1, 0x3023, 1, 0x3022, 1, 0x3025, 16, 0x3032, 0, 0x3031, 0, 0x3040, 4, 0x3038};
    static const int es2[] = {0x3098, 2, 0x3038}, size[] = {W, H};
    void *config = NULL, *native = NULL;
    unsigned p;
    int n = 0, ok = 0, i;
    kdInitializeNV();
    dpy = eglGetDisplay(NULL);
    if (!dpy || !eglInitialize(dpy, NULL, NULL)) die("no display");
    if (!eglChooseConfig(dpy, want, &config, 1, &n) || !n) die("no picture format");
    if (!(win = kdCreateWindow(dpy, config, NULL))) die("no window");
    /* the window's name is the number of the picture the display manager shows for "dmdt sc 0 -9" */
    if (kdSetWindowPropertycv(win, 69, "-2") != 0) fprintf(stderr, "doom: the window has no name\n");
    if (kdSetWindowPropertyiv(win, 66, size) != 0) die("no window size");
    if (kdRealizeWindow(win, &native) != 0) die("the window doesn't open");
    if (!(surf = eglCreateWindowSurface(dpy, config, native, NULL))) die("no surface");
    if (!(ctx = eglCreateContext(dpy, config, NULL, es2)) || !eglMakeCurrent(dpy, surf, surf, ctx)) die("no context");

    p = glCreateProgram();
    glAttachShader(p, shader(0x8B31, "attribute vec4 vPosition; attribute vec2 vTex; varying vec2 tex; void main() { tex = vTex; gl_Position = vPosition; }"));
    glAttachShader(p, shader(0x8B30, "precision mediump float; uniform sampler2D s0; varying vec2 tex; void main() { gl_FragColor = vec4(texture2D(s0, tex).rgb, 1.0); }"));
    glBindAttribLocation(p, 0, "vPosition");
    glBindAttribLocation(p, 1, "vTex");
    glLinkProgram(p);
    glGetProgramiv(p, 0x8B82, &ok);
    if (!ok) die("the program isn't accepted");
    glUseProgram(p);
    glGenTextures(2, tex);
    for (i = 0; i < 2; i++) {
        glBindTexture(0x0DE1, tex[i]);
        glTexParameterf(0x0DE1, 0x2801, 9728.0f);           /* nearest */
        glTexParameterf(0x0DE1, 0x2800, i ? 9728.0f : 9729.0f);
        glTexParameterf(0x0DE1, 0x2802, 33071.0f);          /* clamp */
        glTexParameterf(0x0DE1, 0x2803, 33071.0f);
    }
    glViewport(0, 0, W, H);
    glClearColor(0, 0, 0, 1);
}

static void window_close(void) {
    if (!dpy) return;
    eglMakeCurrent(dpy, NULL, NULL, NULL);
    if (ctx) eglDestroyContext(dpy, ctx);
    if (surf) eglDestroySurface(dpy, surf);
    if (win) kdDestroyWindow(win);
    eglTerminate(dpy);
    kdTerminateNV();
    dpy = NULL;
}

/* a texture on the screen from x0 to x1 (pixels), its part from s0 to s1 */
static void quad(int i, int x0, int x1, float s0, float s1) {
    float l = x0 * 2.0f / W - 1, r = x1 * 2.0f / W - 1;
    float at[8], of[8];
    at[0] = l; at[1] = -1; at[2] = r; at[3] = -1; at[4] = l; at[5] = 1; at[6] = r; at[7] = 1;
    of[0] = s0; of[1] = 1; of[2] = s1; of[3] = 1; of[4] = s0; of[5] = 0; of[6] = s1; of[7] = 0;
    glBindTexture(0x0DE1, tex[i]);
    glVertexAttribPointer(0, 2, 0x1406, 0, 0, at);
    glVertexAttribPointer(1, 2, 0x1406, 0, 0, of);
    glEnableVertexAttribArray(0);
    glEnableVertexAttribArray(1);
    glDrawArrays(5, 0, 4);
}

/* ---- the buttons beside the picture */
struct button { int x, y0, y1; const char *text; int key; };
static const struct button buttons[] = {
    {0, 0, 160, "MENU", KEY_ESCAPE}, {0, 160, 320, "MAP", KEY_TAB}, {0, 320, 480, "OPEN", KEY_USE},
    {720, 0, 120, "EXIT", -1}, {720, 120, 240, "GUN", ']'}, {720, 240, 480, "FIRE", KEY_FIRE}};
#define BUTTONS ((int) (sizeof buttons / sizeof buttons[0]))
/* 5 x 7 letters, a row per byte, the left dot is 16 */
static const char *const LETTERS = "AEFGIMNOPRTUX";
static const unsigned char glyph[][7] = {
    {14, 17, 17, 31, 17, 17, 17}, {31, 16, 16, 30, 16, 16, 31}, {31, 16, 16, 30, 16, 16, 16}, {14, 17, 16, 23, 17, 17, 14},
    {14, 4, 4, 4, 4, 4, 14}, {17, 27, 21, 21, 17, 17, 17}, {17, 25, 21, 19, 17, 17, 17}, {14, 17, 17, 17, 17, 17, 14},
    {30, 17, 17, 30, 16, 16, 16}, {30, 17, 17, 30, 20, 18, 17}, {31, 4, 4, 4, 4, 4, 4}, {17, 17, 17, 17, 17, 17, 14},
    {17, 17, 10, 4, 10, 17, 17}};

static void dot(int x, int y, int r, int g, int b) {
    unsigned char *p = bars + (y * BAR * 2 + x) * 3;
    p[0] = r; p[1] = g; p[2] = b;
}

static void bars_draw(int down) {
    int i, x, y, c;
    for (i = 0; i < BUTTONS; i++) {
        const struct button *b = &buttons[i];
        int left = b->x ? BAR : 0, len = strlen(b->text), tx = left + (BAR - len * 18 + 3) / 2, ty = (b->y0 + b->y1) / 2 - 10;
        for (y = b->y0; y < b->y1; y++) for (x = 0; x < BAR; x++) {
            int edge = x < 3 || x >= BAR - 3 || y < b->y0 + 3 || y >= b->y1 - 3, v = edge ? 0 : i == down ? 110 : 45;
            dot(left + x, y, v, v * 3 / 4, v * 2 / 3);
        }
        for (c = 0; c < len; c++) {
            const unsigned char *g = glyph[strchr(LETTERS, b->text[c]) - LETTERS];
            for (y = 0; y < 21; y++) for (x = 0; x < 15; x++) if (g[y / 3] & (16 >> x / 3)) dot(tx + c * 18 + x, ty + y, 230, 60, 40);
        }
    }
    glBindTexture(0x0DE1, tex[1]);
    glTexImage2D(0x0DE1, 0, 0x1907, BAR * 2, H, 0, 0x1907, 0x1401, bars);
}

/* ---- touching: a button, or a stick that starts where the finger lands; a short tap on the picture fires, or chooses in the
 * menu. The menu knob: press to fire or choose, turn to turn around, or for the next line. */
static struct { int pressed; unsigned char key; } keys[64];
static unsigned keys_in, keys_out;
static int held = -1, stick, sx, sy, dx, dy, moved, step, drawn = -2, knob;
static uint32_t since, last_tic, last_click;
static int spin;           /* what the knob still has to turn, in mouse steps: 8192 are a full turn */
static int walk, run;      /* the volume knob: 1 forward, -1 back, 0 standing; running */
static uint32_t walk_until, walk_click;

static void key(int pressed, int k) {
    if (keys_in - keys_out >= 64) return;
    keys[keys_in % 64].pressed = pressed;
    keys[keys_in++ % 64].key = k;
}
static void tap(int k) { key(1, k); key(0, k); }
static void choose(void) { tap(menuactive ? KEY_ENTER : gamestate == GS_LEVEL && !demoplayback ? KEY_FIRE : KEY_ENTER); }

static void leave(void) {
    G_KeepGame();
    I_ShutdownSound();              /* the car's audio back at once */
    window_close();
    exit(0);
}

static void touch_down(int x, int y, uint32_t at) {
    int i;
    for (i = 0; i < BUTTONS; i++) {
        const struct button *b = &buttons[i];
        if (x < b->x || x >= b->x + BAR || y < b->y0 || y >= b->y1) continue;
        held = i;
        if (b->key < 0) end_now("the button on the screen");
        else if (menuactive && (b->key == KEY_FIRE || b->key == KEY_USE)) { held = -1; tap(KEY_ENTER); }
        else key(1, b->key);
        return;
    }
    stick = 1; sx = x; sy = y; dx = dy = moved = step = 0; since = at;
}

static void touch_up(uint32_t at) {
    if (held >= 0 && buttons[held].key > 0) key(0, buttons[held].key);
    if (stick && !moved && at - since < 400) choose();
    held = -1;
    stick = dx = dy = 0;
}

static void touch_move(int x, int y) {
    if (!stick) return;
    dx = x - sx; dy = y - sy;
    if (abs(dx) > 14 || abs(dy) > 14) moved = 1;
    if (menuactive) {           /* one line for each 45 pixels, sideways once */
        int s = dy / 45;
        for (; step < s; step++) tap(KEY_DOWNARROW);
        for (; step > s; step--) tap(KEY_UPARROW);
        if (abs(dx) > 60 && abs(dx) > abs(dy)) { tap(dx > 0 ? KEY_RIGHTARROW : KEY_LEFTARROW); sx = x; }
    }
}

static int part(int d, int full) {          /* nothing for the first pixels, then more the further it's pulled */
    int a = abs(d) - 12;
    if (a <= 0) return 0;
    if (a > 90) a = 90;
    a = a * full / 90;
    return d < 0 ? -a : a;
}

/* one slow click is 5 degrees, to aim; the faster it's turned, the more each click does */
static void knob_turn(int clicks, uint32_t now) {
    uint32_t gap = (now - last_click) / abs(clicks);
    int degrees = gap < 80 ? 16 : gap < 200 ? 10 : 5;
    last_click = now;
    if ((spin < 0) != (clicks < 0)) spin = 0;       /* the other way: at once */
    spin += clicks * degrees * 8192 / 360;
}

/* the volume knob walks: each click is a few steps, turned on it keeps walking, turned fast it runs; the other way stops at once */
#define WALK_CLICK_MS 150
#define WALK_MAX_MS 500
static void walk_stop(void) {
    if (walk) key(0, walk > 0 ? KEY_UPARROW : KEY_DOWNARROW);
    if (run) key(0, KEY_RSHIFT);
    walk = run = 0;
}

static void knob_walk(int clicks, uint32_t now) {
    int dir = clicks > 0 ? 1 : -1, n = abs(clicks);
    uint32_t gap = (now - walk_click) / n;
    walk_click = now;
    if (walk != dir) {
        walk_stop();
        key(1, dir > 0 ? KEY_UPARROW : KEY_DOWNARROW);
        walk = dir;
        walk_until = now;
    } else if (!run && gap < 120) {
        key(1, KEY_RSHIFT);
        run = 1;
    }
    if ((int32_t) (walk_until - now) < 0) walk_until = now;
    walk_until += n * WALK_CLICK_MS;
    if (walk_until - now > WALK_MAX_MS) walk_until = now + WALK_MAX_MS;
}

static void take_input(void) {
    uint32_t passed;
    while (tail != head) {
        struct in i;
        __sync_synchronize();
        i = ring[tail % RING];
        tail++;
        switch (i.what) {
            case 'D': touch_up(i.at); touch_down(i.a, i.b, i.at); break;
            case 'M': touch_move(i.a, i.b); break;
            case 'U': touch_move(i.a, i.b); touch_up(i.at); break;
            case 'K':
                if (i.a && menuactive) tap(KEY_ENTER);
                else if (i.a && (gamestate != GS_LEVEL || demoplayback)) tap(KEY_ENTER);
                else if (i.a) { knob = 1; key(1, KEY_FIRE); }
                else if (knob) { knob = 0; key(0, KEY_FIRE); }
                break;
            case 'R':
                if (i.a < -8 || i.a > 8 || !i.a) break;
                if (menuactive) for (; i.a; i.a += i.a > 0 ? -1 : 1) tap(i.a > 0 ? KEY_DOWNARROW : KEY_UPARROW);
                else if (gamestate == GS_LEVEL && !demoplayback) knob_turn(i.a, i.at);
                break;
            case 'V':
                if (i.a < -8 || i.a > 8 || !i.a) break;
                if (menuactive) for (; i.a; i.a += i.a > 0 ? -1 : 1) tap(i.a > 0 ? KEY_DOWNARROW : KEY_UPARROW);
                else if (gamestate == GS_LEVEL && !demoplayback) knob_walk(i.a, i.at);
                break;
        }
    }
    if (menuactive || gamestate != GS_LEVEL) spin = 0;
    if (walk && (menuactive || gamestate != GS_LEVEL || demoplayback || (int32_t) (DG_GetTicksMs() - walk_until) >= 0)) walk_stop();
    if (menuactive) return;
    passed = DG_GetTicksMs() - last_tic;
    if (passed < 28) return;
    last_tic += passed;
    if (stick || spin) {        /* the stick acts like a mouse: as fast as it's pulled */
        event_t e;
        int i;
        memset(&e, 0, sizeof e);
        e.type = ev_mouse;
        i = abs(spin) > 24 && passed < 60 ? spin / 2 : spin;    /* over a few pictures, to be seen as a turn; at once if they're slow */
        spin -= i;
        e.data2 = part(dx, 130) + i;
        e.data3 = -part(dy, 50);
        if (e.data2 || e.data3) D_PostEvent(&e);
    }
}

int DG_GetKey(int *pressed, unsigned char *k) {
    static int down_at[256];        /* the step of the game in which each key went down */
    if (keys_out == keys_in) take_input();
    if (keys_out == keys_in) return 0;
    *pressed = keys[keys_out % 64].pressed;
    *k = keys[keys_out % 64].key;
    if (*pressed) down_at[*k] = maketic + 1;
    else if (down_at[*k] == maketic + 1) return 0;      /* let go in the same step: the game wouldn't see it, so in the next one */
    keys_out++;
    return 1;
}

void DG_Init(void) {
    key_nextweapon = ']';
    listen_start();
    window_open();
}

void DG_DrawFrame(void) {
    const unsigned char *in = (const unsigned char *) DG_ScreenBuffer;
    unsigned char *out = game;
    const void *e;
    int i;
    if (quit) leave();
    for (i = 0; i < 320 * 200; i++) {
        struct color c = colors[in[i]];
        *out++ = c.r; *out++ = c.g; *out++ = c.b;
    }
    glClear(0x4000);
    if (drawn != held) { bars_draw(held); drawn = held; }
    glBindTexture(0x0DE1, tex[0]);
    glTexImage2D(0x0DE1, 0, 0x1907, 320, 200, 0, 0x1907, 0x1401, game);
    quad(0, BAR, W - BAR, 0, 1);
    quad(1, 0, BAR, 0, 0.5f);
    quad(1, W - BAR, W, 0.5f, 1);
    if ((e = kdWaitEvent(0)) != NULL) kdDefaultEvent(e);
    if (!eglSwapBuffers(dpy, surf)) end_now("the picture is gone");
    if (ready) {                /* now run.sh may bring the window to the front */
        FILE *f = fopen(ready, "w");
        if (f) fclose(f);
        ready = NULL;
    }
}

void DG_SleepMs(uint32_t ms) {
    struct timespec t;
    if (quit) leave();
    t.tv_sec = ms / 1000;
    t.tv_nsec = (ms % 1000) * 1000000;
    nanosleep(&t, NULL);
}

void DG_SetWindowTitle(const char *title) { (void) title; }

/* doom <ready file> <doom's own arguments> */
int main(int argc, char **argv) {
    if (argc < 2) die("run.sh starts this");
    ready = argv[1];
    argv[1] = argv[0];
    doomgeneric_Create(argc - 1, argv + 1);
    for (;;) doomgeneric_Tick();
}
