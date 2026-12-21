/* SPDX-License-Identifier: GPL-2.0-or-later */
/* What the head unit's own libraries offer (libKD, libEGL, libGLESv2), as its loadandshowimage uses them. */
#ifndef UNIT_H
#define UNIT_H
extern int kdInitializeNV(void), kdTerminateNV(void);
extern void *kdCreateWindow(void *display, void *config, void *user);
extern int kdDestroyWindow(void *w), kdRealizeWindow(void *w, void **native);
extern int kdSetWindowPropertycv(void *w, int name, const char *v), kdSetWindowPropertyiv(void *w, int name, const int *v);
extern const void *kdWaitEvent(long long timeout);
extern void kdDefaultEvent(const void *e);
extern void *eglGetDisplay(void *native);
extern int eglInitialize(void *d, int *major, int *minor), eglTerminate(void *d);
extern int eglChooseConfig(void *d, const int *attr, void **configs, int size, int *count);
extern void *eglCreateWindowSurface(void *d, void *config, void *window, const int *attr);
extern void *eglCreateContext(void *d, void *config, void *share, const int *attr);
extern int eglMakeCurrent(void *d, void *draw, void *read, void *context), eglSwapBuffers(void *d, void *s);
extern int eglDestroyContext(void *d, void *c), eglDestroySurface(void *d, void *s);
extern unsigned glCreateShader(unsigned type), glCreateProgram(void);
extern void glShaderSource(unsigned s, int n, const char *const *text, const int *len), glCompileShader(unsigned s);
extern void glGetShaderiv(unsigned s, unsigned name, int *v), glGetProgramiv(unsigned p, unsigned name, int *v);
extern void glAttachShader(unsigned p, unsigned s), glBindAttribLocation(unsigned p, unsigned i, const char *name);
extern void glLinkProgram(unsigned p), glUseProgram(unsigned p), glGenTextures(int n, unsigned *t);
extern void glBindTexture(unsigned target, unsigned t);
extern void glTexImage2D(unsigned target, int level, int format, int w, int h, int border, unsigned f, unsigned type, const void *p);
extern void glViewport(int x, int y, int w, int h);
extern void glVertexAttribPointer(unsigned i, int size, unsigned type, unsigned char norm, int stride, const void *p);
extern void glEnableVertexAttribArray(unsigned i), glDrawArrays(unsigned mode, int first, int count);
extern void glClearColor(float r, float g, float b, float a), glClear(unsigned mask);
extern void glTexParameterf(unsigned target, unsigned name, float v);
#endif
