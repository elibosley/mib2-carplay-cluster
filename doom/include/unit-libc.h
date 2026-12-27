/* SPDX-License-Identifier: GPL-2.0-or-later */
/* The part of the head unit's libc.so.3 (QNX 6.5, 32-bit ARM) that this program uses. The other headers here only include this
 * one. Each function is one that programs of the unit itself import; character classes are written out, since QNX keeps
 * them in a table of its own. */
#ifndef UNIT_LIBC_H
#define UNIT_LIBC_H
#include <stdarg.h>
#include <stddef.h>
#include <stdint.h>

typedef int ssize_t;
typedef int off_t;
typedef int pid_t;

/* errno.h */
extern int *__get_errno_ptr(void);
#define errno (*__get_errno_ptr())
#define EISDIR 21

/* stdio.h: FILE is only ever a pointer */
typedef struct _iobuf FILE;
extern FILE _Stdin, _Stdout, _Stderr;
#define stdin (&_Stdin)
#define stdout (&_Stdout)
#define stderr (&_Stderr)
#define SEEK_SET 0
#define SEEK_CUR 1
#define SEEK_END 2
#define EOF (-1)
FILE *fopen(const char *, const char *);
int fclose(FILE *), fflush(FILE *), fseek(FILE *, long, int), puts(const char *), putchar(int);
long ftell(FILE *);
size_t fread(void *, size_t, size_t, FILE *), fwrite(const void *, size_t, size_t, FILE *);
int printf(const char *, ...) __attribute__((format(printf, 1, 2)));
int fprintf(FILE *, const char *, ...) __attribute__((format(printf, 2, 3)));
int sprintf(char *, const char *, ...), snprintf(char *, size_t, const char *, ...), sscanf(const char *, const char *, ...);
int fscanf(FILE *, const char *, ...);
int vfprintf(FILE *, const char *, va_list), vsnprintf(char *, size_t, const char *, va_list);
int remove(const char *), rename(const char *, const char *), fputc(int, FILE *), fputs(const char *, FILE *);

/* stdlib.h */
void *malloc(size_t), *calloc(size_t, size_t), *realloc(void *, size_t);
void free(void *), exit(int) __attribute__((noreturn));
int atoi(const char *), atexit(void (*)(void));
double atof(const char *);
long strtol(const char *, char **, int);
char *getenv(const char *);
void qsort(void *, size_t, size_t, int (*)(const void *, const void *));
static inline int abs(int a) { return a < 0 ? -a : a; }

/* string.h, strings.h */
void *memcpy(void *, const void *, size_t), *memset(void *, int, size_t), *memmove(void *, const void *, size_t);
int memcmp(const void *, const void *, size_t), strcmp(const char *, const char *), strncmp(const char *, const char *, size_t);
int strcasecmp(const char *, const char *), strncasecmp(const char *, const char *, size_t);
size_t strlen(const char *);
char *strcpy(char *, const char *), *strncpy(char *, const char *, size_t), *strdup(const char *);
char *strchr(const char *, int), *strrchr(const char *, int), *strstr(const char *, const char *), *strcat(char *, const char *);

/* ctype.h */
static inline int isdigit(int c) { return c >= '0' && c <= '9'; }
static inline int isupper(int c) { return c >= 'A' && c <= 'Z'; }
static inline int islower(int c) { return c >= 'a' && c <= 'z'; }
static inline int isalpha(int c) { return isupper(c) || islower(c); }
static inline int isalnum(int c) { return isalpha(c) || isdigit(c); }
static inline int isspace(int c) { return c == ' ' || (c >= 9 && c <= 13); }
static inline int isprint(int c) { return c >= 32 && c < 127; }
static inline int toupper(int c) { return islower(c) ? c - 32 : c; }
static inline int tolower(int c) { return isupper(c) ? c + 32 : c; }

/* math.h */
static inline double fabs(double a) { return a < 0 ? -a : a; }

/* unistd.h, time.h, sys/stat.h */
struct timespec { unsigned tv_sec; long tv_nsec; };
struct timeval { unsigned tv_sec; long tv_usec; };
#define CLOCK_MONOTONIC 2
int clock_gettime(int, struct timespec *), nanosleep(const struct timespec *, struct timespec *);
int mkdir(const char *, unsigned);
void _exit(int) __attribute__((noreturn));

/* sys/socket.h, sys/select.h: libsocket.so.3 */
#define AF_INET 2
#define SOCK_DGRAM 2
struct in_addr { uint32_t s_addr; };
struct sockaddr_in { uint8_t sin_len, sin_family; uint16_t sin_port; struct in_addr sin_addr; char sin_zero[8]; };
struct sockaddr;
int socket(int, int, int), bind(int, const struct sockaddr *, unsigned);
ssize_t recv(int, void *, size_t, int);
ssize_t sendto(int, const void *, size_t, int, const struct sockaddr *, unsigned);
typedef struct { uint32_t bits[8]; } fd_set;
#define FD_ZERO(s) memset((s), 0, sizeof *(s))
#define FD_SET(n, s) ((s)->bits[(n) / 32] |= 1u << (n) % 32)
int select(int, fd_set *, fd_set *, fd_set *, struct timeval *);

/* dlfcn.h: the unit's audio library is loaded when it's there */
#define RTLD_NOW 2
void *dlopen(const char *, int), *dlsym(void *, const char *);
char *dlerror(void);

/* pthread.h */
typedef int pthread_t;
int pthread_create(pthread_t *, const void *, void *(*)(void *), void *);
#endif
