/* SPDX-License-Identifier: GPL-3.0-or-later */
/* wlcp-unpack ARCHIVE DIR: the files and folders of a ustar ARCHIVE into the folder DIR, which must exist (wireless/ota/README.md).
 * For the unit's MMX (QNX 6.5, ARMv7), which has no tar we can count on; built like Doom (doom/build.sh): no headers, only names
 * the unit's libc has. Refuses anything but plain files and folders, absolute names, ".." and names it would have to shorten.
 * Prints "ok N" (N files) or "err WHY [NAME]"; exit 0 only for ok. What it wrote before an error stays: unpack into a new folder. */
typedef unsigned int size_t;
typedef struct FILE FILE;
extern FILE *fopen(const char *, const char *);
extern int fclose(FILE *);
extern size_t fread(void *, size_t, size_t, FILE *);
extern size_t fwrite(const void *, size_t, size_t, FILE *);
extern int mkdir(const char *, unsigned);
extern int puts(const char *);
extern void exit(int) __attribute__((noreturn));
extern void _init_libc(int argc, char **argv, char **envp, void *auxv, void (*at_exit)(void));

#define BLOCK 512
#define PATH 512

static unsigned char block[BLOCK], buf[32 * BLOCK];
static char out[1024];

static unsigned len(const char *s) { unsigned n = 0; while (s[n]) n++; return n; }

static void say(const char *a, const char *b, const char *c) {
    unsigned n = 0, i;
    const char *p[3] = {a, b, c};
    for (i = 0; i < 3 && p[i]; i++) {
        const char *s = p[i];
        if (i && n < sizeof out - 1) out[n++] = ' ';
        while (*s && n < sizeof out - 1) out[n++] = *s++;
    }
    out[n] = 0;
    puts(out);
}

static __attribute__((noreturn)) void fail(const char *why, const char *name) { say("err", why, name); exit(1); }

static int octal(const unsigned char *p, unsigned n, unsigned *v) {
    unsigned i = 0, r = 0, digits = 0;
    while (i < n && p[i] == ' ') i++;
    for (; i < n && p[i] >= '0' && p[i] <= '7'; i++, digits++) {
        if (r > 0x0fffffff) return 0;
        r = r * 8 + (p[i] - '0');
    }
    for (; i < n; i++) if (p[i] != ' ' && p[i] != 0) return 0;
    *v = r;
    return digits > 0;
}

static int zero(const unsigned char *p) { unsigned i; for (i = 0; i < BLOCK; i++) if (p[i]) return 0; return 1; }

/* the member's name (prefix/name), checked: relative, no "." or ".." part, no empty part but a trailing slash */
static int member(char *name, int dir) {
    unsigned pl = 0, nl = 0, i, n = 0, start = 0;
    while (pl < 155 && block[345 + pl]) pl++;
    while (nl < 100 && block[nl]) nl++;
    if (!nl) return 0;
    if (pl) { for (i = 0; i < pl; i++) name[n++] = block[345 + i]; name[n++] = '/'; }
    for (i = 0; i < nl; i++) name[n++] = block[i];
    name[n] = 0;
    if (dir && n > 1 && name[n - 1] == '/') name[--n] = 0;
    if (name[0] == '/') return 0;
    for (i = 0; i <= n; i++) {
        if (name[i] == '/' || name[i] == 0) {
            unsigned l = i - start;
            if (l == 0 || (l == 1 && name[start] == '.') || (l == 2 && name[start] == '.' && name[start + 1] == '.')) return 0;
            start = i + 1;
        } else if (name[i] < 32 || name[i] == 127) return 0;
    }
    return 1;
}

/* every folder above PATH (from DIR's length on), made when missing */
static void parents(char *path, unsigned from) {
    unsigned i;
    for (i = from; path[i]; i++) {
        if (path[i] == '/') { path[i] = 0; mkdir(path, 0755); path[i] = '/'; }
    }
}

int main(int argc, char **argv) {
    FILE *in, *o;
    char name[PATH], path[PATH + 512];
    unsigned dl, files = 0;
    if (argc != 3) fail("usage: wlcp-unpack ARCHIVE DIR", 0);
    dl = len(argv[2]);
    if (!dl || dl > 500) fail("dir", argv[2]);
    in = fopen(argv[1], "rb");
    if (!in) fail("cannot read", argv[1]);
    for (;;) {
        unsigned size, sum, have = 0, i, left;
        char type;
        if (fread(block, 1, BLOCK, in) != BLOCK) fail("short archive", 0);
        if (zero(block)) break;                                     /* the end (a second zero block may follow) */
        for (i = 0; i < BLOCK; i++) have += (i >= 148 && i < 156) ? ' ' : block[i];
        if (!octal(block + 148, 8, &sum) || sum != have) fail("header checksum", 0);
        if (block[257] != 'u' || block[258] != 's' || block[259] != 't' || block[260] != 'a' || block[261] != 'r') fail("not ustar", 0);
        type = block[156];
        if (!octal(block + 124, 12, &size)) fail("size", 0);
        if (type != '0' && type != 0 && type != '5') fail("not a plain file or folder", 0);
        if (!member(name, type == '5')) fail("name", 0);
        for (i = 0; i < dl; i++) path[i] = argv[2][i];
        path[dl] = '/';
        for (i = 0; name[i]; i++) path[dl + 1 + i] = name[i];
        path[dl + 1 + i] = 0;
        parents(path, dl + 1);
        if (type == '5') {
            if (size) fail("folder with data", name);
            mkdir(path, 0755);
            continue;
        }
        o = fopen(path, "wb");
        if (!o) fail("cannot write", name);
        for (left = (size + BLOCK - 1) / BLOCK * BLOCK; left; ) {
            unsigned n = left < sizeof buf ? left : sizeof buf, w = size < n ? size : n;
            if (fread(buf, 1, n, in) != n) { fclose(o); fail("short archive", name); }
            if (w && fwrite(buf, 1, w, o) != w) { fclose(o); fail("cannot write", name); }
            size -= w; left -= n;
        }
        if (fclose(o) != 0) fail("cannot write", name);
        files++;
    }
    fclose(in);
    {
        char n[12]; unsigned i = sizeof n - 1;
        n[i] = 0;
        do { n[--i] = '0' + files % 10; files /= 10; } while (files && i);
        say("ok", n + i, 0);
    }
    return 0;
}

/* The start of a program on the unit, as in its own programs (doom/src/start.c): the loader leaves argc, the arguments, the
 * environment and its own table on the stack, and in r0 what it wants called at the end. */
__attribute__((naked, noreturn, used)) void _start(void) {
    __asm__("mov r1, sp\n\tmov fp, #0\n\tbic sp, sp, #7\n\tb unit_start\n");
}

__attribute__((noreturn, used)) void unit_start(void (*at_exit)(void), int *stack) {
    int argc = stack[0];
    char **argv = (char **) (stack + 1), **envp = argv + argc + 1, **end = envp;
    while (*end) end++;
    _init_libc(argc, argv, envp, end + 1, at_exit);
    exit(main(argc, argv));
}
