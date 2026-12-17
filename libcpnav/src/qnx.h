/*
 * Minimal declarations for the QNX 6.5 libc.so.3 on the MIB2 High MMX (ARMv7, soft-float EABI).
 * Only functions that the unit's own binaries import are used, and constants were checked
 * against the unit's binaries where possible (PROT_* from the CarPlay Maps mod, RTLD_NEXT = -3).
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
#include <sys/mman.h>
#include <errno.h>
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
#define SEEK_SET 0
#define CLOCK_MONOTONIC 2
#define RTLD_NEXT ((void *)-3)
/* QNX's own values, not Linux's: 0x100/0x200/0x300 from libcgdrv.so and CarPlay Maps'
 * security bridge (mprotect(..., 0x300)), 0xb00 (read, write, no cache) and 0xf00 from the
 * unit's mmap calls, which leaves 0x400 for execute. MS_SYNC as the unit's cache_op_msync_flush. */
#define PROT_READ 0x100
#define PROT_WRITE 0x200
#define PROT_EXEC 0x400
#define MS_SYNC 2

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
extern char *getenv(const char *name);
extern int clock_gettime(int clk, struct timespec *ts);
extern int getpid(void);
extern int mkdir(const char *path, int mode);
extern long time(long *t);
extern int mprotect(void *addr, size_t len, int prot);
extern int msync(void *addr, size_t len, int flags);
extern int unlink(const char *path);
extern int *__get_errno_ptr(void);
#define errno (*__get_errno_ptr())

#endif /* CPNAV_TEST */

#endif
