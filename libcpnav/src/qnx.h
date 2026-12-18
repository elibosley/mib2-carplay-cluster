/*
 * Minimal declarations for the QNX 6.5 libc.so.3 on the MIB2 High MMX (ARMv7, soft-float EABI).
 * Only functions that the unit's own binaries import are used, and constants were checked
 * against the unit's binaries where possible (RTLD_NEXT = -3).
 */
#ifndef CPNAV_QNX_H
#define CPNAV_QNX_H

#ifdef CPNAV_TEST
/* host test build (32-bit ARM Linux under qemu): same types, Linux libc and constants */
#define _GNU_SOURCE
#define _LARGEFILE64_SOURCE
#include <stdio.h>
#include <string.h>
#include <stdlib.h>
#include <fcntl.h>
#include <unistd.h>
#include <time.h>
#include <stdarg.h>
#include <sys/stat.h>
#include <pthread.h>
#include <dlfcn.h>
typedef unsigned char u8;
typedef unsigned short u16;
typedef unsigned int u32;
typedef unsigned long long u64;
#else

typedef unsigned char u8;
typedef unsigned short u16;
typedef unsigned int u32;
typedef unsigned long long u64;
typedef unsigned int size_t;
typedef int ssize_t;
typedef long long off64_t;
typedef int pthread_t;
typedef __builtin_va_list va_list;
#define va_start(v, l) __builtin_va_start(v, l)
#define va_end(v) __builtin_va_end(v)

struct timespec {
    long tv_sec;
    long tv_nsec;
};

#define O_RDONLY 0
#define O_WRONLY 1
#define O_RDWR 2
#define O_APPEND 0x0008
#define O_CREAT 0x0100
#define O_TRUNC 0x0200
#define SEEK_END 2
#define CLOCK_MONOTONIC 2
#define RTLD_NEXT ((void *)-3)

extern void *dlsym(void *handle, const char *name);
extern int open(const char *path, int flags, ...);
extern ssize_t write(int fd, const void *buf, size_t n);
extern int close(int fd);
extern off64_t lseek64(int fd, off64_t off, int whence);
extern int snprintf(char *s, size_t n, const char *fmt, ...);
extern int vsnprintf(char *s, size_t n, const char *fmt, va_list ap);
extern void *memcpy(void *d, const void *s, size_t n);
extern void *memset(void *d, int c, size_t n);
extern int memcmp(const void *a, const void *b, size_t n);
extern size_t strlen(const char *s);
extern char *strstr(const char *h, const char *n);
int strcmp(const char *, const char *);
extern char *getenv(const char *name);
extern int clock_gettime(int clk, struct timespec *ts);
extern int getpid(void);
extern int mkdir(const char *path, int mode);
extern long time(long *t);
extern int usleep(u32 usec);
extern int pthread_create(pthread_t *t, const void *attr, void *(*fn)(void *), void *arg);
extern int unlink(const char *path);

#endif /* CPNAV_TEST */

#endif
