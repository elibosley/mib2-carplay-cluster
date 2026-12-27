/* SPDX-License-Identifier: GPL-2.0-or-later */
/* The unit's libc.so.3 and libsocket.so.3 for the test under qemu: Linux's C library with QNX's names and numbers. */
#define _GNU_SOURCE
#include <dlfcn.h>
#include <errno.h>
#include <netinet/in.h>
#include <stdarg.h>
#include <stdio.h>
#include <string.h>
#include <sys/socket.h>
#include <time.h>
char _Stdin[64], _Stdout[64], _Stderr[64];
#define REAL(n) ((__typeof__(&n)) dlsym(RTLD_NEXT, #n))
static FILE *f(FILE *a) { return (char *) a == _Stdin ? stdin : (char *) a == _Stdout ? stdout : (char *) a == _Stderr ? stderr : a; }
int *__get_errno_ptr(void) { return &errno; }
void _init_libc(int c, char **v, char **e, void *a, void (*x)(void)) {
    unsigned *aux = a;
    (void) v; (void) e; (void) x;
    while (*aux && *aux != 6) aux += 2;
    printf("start: %d arguments, the table after the environment %s\n", c, *aux == 6 && aux[1] == 4096 ? "found" : "NOT FOUND");
}
int vfprintf(FILE *o, const char *s, va_list a) { return REAL(vfprintf)(f(o), s, a); }
int fprintf(FILE *o, const char *s, ...) { va_list a; int r; va_start(a, s); r = vfprintf(o, s, a); va_end(a); return r; }
int fflush(FILE *o) { return REAL(fflush)(f(o)); }
int fputc(int c, FILE *o) { return REAL(fputc)(c, f(o)); }
size_t fwrite(const void *p, size_t s, size_t n, FILE *o) { return REAL(fwrite)(p, s, n, f(o)); }
int clock_gettime(clockid_t c, struct timespec *t) { return REAL(clock_gettime)(c == 2 ? CLOCK_MONOTONIC : c, t); }
ssize_t sendto(int s, const void *b, size_t len, int fl, const struct sockaddr *a, socklen_t n) {
    struct { unsigned char len, family; unsigned short port; unsigned addr; char zero[8]; } q;
    struct sockaddr_in l;
    memset(&l, 0, sizeof l);
    memcpy(&q, a, sizeof q);
    if (n != 16 || q.len != 16 || q.family != AF_INET) { errno = EINVAL; return -1; }
    l.sin_family = AF_INET; l.sin_port = q.port; l.sin_addr.s_addr = q.addr;
    return REAL(sendto)(s, b, len, fl, (struct sockaddr *) &l, sizeof l);
}
int bind(int s, const struct sockaddr *a, socklen_t n) {
    struct { unsigned char len, family; unsigned short port; unsigned addr; char zero[8]; } q;
    struct sockaddr_in l;
    memset(&l, 0, sizeof l);
    memcpy(&q, a, sizeof q);
    if (n != 16 || q.len != 16 || q.family != AF_INET) { errno = EINVAL; return -1; }
    l.sin_family = AF_INET; l.sin_port = q.port; l.sin_addr.s_addr = q.addr;
    return REAL(bind)(s, (struct sockaddr *) &l, sizeof l);
}
