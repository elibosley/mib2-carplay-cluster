/* SPDX-License-Identifier: GPL-2.0-or-later */
/* Stand-ins for the unit's libKD, libEGL and libGLESv2: enough to draw what src/unit.c draws, into a picture file for each
 * frame named in FRAMES ("/dir every"). They complain about a call that the real ones would refuse. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "unit.h"
#define W 800
#define H 480
static unsigned char screen[W * H * 3], *tex[8];
static int tw[8], th[8], bound, named, sized, frames, live;
static const float *arr[2];
static int thing, every;          /* only frames that are kept are drawn: the drawing is slow under qemu */
static void bad(const char *s) { printf("BAD CALL: %s\n", s); fflush(stdout); exit(9); }
int kdInitializeNV(void) { return 0; }
int kdTerminateNV(void) { printf("fake: closed after %d frames\n", frames); fflush(stdout); return 0; }
void *kdCreateWindow(void *d, void *c, void *u) { (void) u; if (!d || !c) bad("window"); return &thing; }
int kdDestroyWindow(void *w) { return w != &thing; }
int kdSetWindowPropertycv(void *w, int n, const char *v) { (void) w; named = n == 69 && !strcmp(v, "-2"); return 0; }
int kdSetWindowPropertyiv(void *w, int n, const int *v) { (void) w; sized = n == 66 && v[0] == W && v[1] == H; return 0; }
int kdRealizeWindow(void *w, void **n) { if (!named || !sized) bad("name or size"); *n = w; return 0; }
const void *kdWaitEvent(long long t) { if (t) bad("wait"); return NULL; }
void kdDefaultEvent(const void *e) { (void) e; }
void *eglGetDisplay(void *n) { if (n) bad("display"); return &thing; }
int eglInitialize(void *d, int *a, int *b) { (void) d; (void) a; (void) b; return 1; }
int eglTerminate(void *d) { (void) d; return 1; }
int eglChooseConfig(void *d, const int *a, void **c, int s, int *n) { (void) d; (void) a; (void) s; *c = &thing; *n = 1; return 1; }
void *eglCreateWindowSurface(void *d, void *c, void *w, const int *a) { (void) d; (void) c; (void) a; return w; }
void *eglCreateContext(void *d, void *c, void *s, const int *a) { (void) d; (void) c; (void) s; if (a[1] != 2) bad("version"); return &thing; }
int eglMakeCurrent(void *d, void *a, void *b, void *c) { (void) d; (void) a; (void) b; live = c != NULL; return 1; }
int eglDestroyContext(void *d, void *c) { (void) d; (void) c; return 1; }
int eglDestroySurface(void *d, void *s) { (void) d; (void) s; return 1; }
int eglSwapBuffers(void *d, void *s) {
    static char dir[200];
    const char *f = getenv("FRAMES");
    (void) d; (void) s;
    if (!live) bad("swap");
    frames++;
    if (f && !every) sscanf(f, "%199s %d", dir, &every);
    if (every && frames % every == 0) {
        char n[260];
        FILE *o;
        sprintf(n, "%s/%05d.ppm", dir, frames);
        if ((o = fopen(n, "wb"))) { fprintf(o, "P6\n%d %d\n255\n", W, H); fwrite(screen, 1, sizeof screen, o); fclose(o); }
    }
    return 1;
}
unsigned glCreateShader(unsigned t) { return t == 0x8B31 || t == 0x8B30 ? t & 15 : 0; }
unsigned glCreateProgram(void) { return 1; }
void glShaderSource(unsigned s, int n, const char *const *t, const int *l) { (void) s; if (n != 1 || l || !strstr(*t, "main")) bad("shader"); }
void glCompileShader(unsigned s) { (void) s; }
void glGetShaderiv(unsigned s, unsigned n, int *v) { (void) s; (void) n; *v = 1; }
void glGetProgramiv(unsigned p, unsigned n, int *v) { (void) p; (void) n; *v = 1; }
void glAttachShader(unsigned p, unsigned s) { (void) p; (void) s; }
void glBindAttribLocation(unsigned p, unsigned i, const char *n) { (void) p; (void) i; (void) n; }
void glLinkProgram(unsigned p) { (void) p; }
void glUseProgram(unsigned p) { (void) p; }
void glGenTextures(int n, unsigned *t) { int i; for (i = 0; i < n; i++) t[i] = i + 1; }
void glBindTexture(unsigned g, unsigned t) { (void) g; bound = t; }
void glTexParameterf(unsigned g, unsigned n, float v) { (void) g; if ((n == 0x2802 || n == 0x2803) && v != 33071.0f) bad("wrap"); }
void glTexImage2D(unsigned g, int l, int f, int w, int h, int b, unsigned f2, unsigned t, const void *p) {
    (void) g;
    if (l || b || f != 0x1907 || f2 != 0x1907 || t != 0x1401 || (w * 3) % 4) bad("texture");
    if (!tex[bound]) tex[bound] = malloc(w * h * 3);
    tw[bound] = w; th[bound] = h;
    memcpy(tex[bound], p, w * h * 3);
}
void glViewport(int x, int y, int w, int h) { if (x || y || w != W || h != H) bad("viewport"); }
void glVertexAttribPointer(unsigned i, int s, unsigned t, unsigned char n, int st, const void *p) { if (s != 2 || t != 0x1406 || n || st) bad("array"); arr[i] = p; }
void glEnableVertexAttribArray(unsigned i) { (void) i; }
void glClearColor(float r, float g, float b, float a) { (void) r; (void) g; (void) b; (void) a; }
void glClear(unsigned m) { (void) m; if (every && (frames + 1) % every == 0) memset(screen, 0, sizeof screen); }
void glDrawArrays(unsigned m, int f, int c) {      /* an upright rectangle in the order left-bottom, right-bottom, left-top, right-top */
    const float *a = arr[0], *t = arr[1];
    int x0 = (a[0] + 1) * W / 2 + .5f, x1 = (a[2] + 1) * W / 2 + .5f, y0 = (1 - a[5]) * H / 2 + .5f, y1 = (1 - a[1]) * H / 2 + .5f, x, y;
    if (m != 5 || f || c != 4 || !tex[bound]) bad("draw");
    if (!every || (frames + 1) % every) return;
    for (y = y0; y < y1; y++) for (x = x0; x < x1; x++) {
        float u = t[0] + (t[2] - t[0]) * (x - x0 + .5f) / (x1 - x0), v = t[5] + (t[1] - t[5]) * (y - y0 + .5f) / (y1 - y0);
        memcpy(screen + (y * W + x) * 3, tex[bound] + ((int) (v * th[bound]) * tw[bound] + (int) (u * tw[bound])) * 3, 3);
    }
}
