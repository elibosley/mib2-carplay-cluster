/* SPDX-License-Identifier: GPL-3.0-or-later
 * A hook library (upstream's, for this firmware) inside the unit's real btstack program, under qemu-arm.
 * btstack is mapped at its own fixed addresses and linked as the unit's loader would do it, with the library preloaded: btstack's
 * calls to the trace function and the channel constructor go through the library. The start-up trigger, the registrations and the
 * removals are btstack's own code. Nothing of the Bluetooth hardware is there.
 *   btreal <btstack> <library> <mode> [textflip] */
#define _GNU_SOURCE
#include <elf.h>
#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <pthread.h>
#include <signal.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <time.h>
#include <ucontext.h>
#include <unistd.h>
typedef uint8_t u8; typedef uint16_t u16; typedef uint32_t u32;
#define GOT 0x2d11b0u
#define BT  0x2e5aa4u
#define SLOTS (BT + 0x1bf1c8u)
#define SDPDB (BT + 0x1bb184u)
#define CHAN 0x2d30ccu
#define LOGCV "_ZN7tracing7Channel5logCVEsPKcz"
#define CTOR "_ZN7tracing7ChannelC1ERKN3ipl12basic_stringIcNS1_11char_traitsIcEENS1_9allocatorIcEEEEsj"
static int fails;
#define EXPECT(c, ...) do { if (!(c)) { fails++; printf("FAIL line %d: ", __LINE__); printf(__VA_ARGS__); printf("\n"); } } while (0)

struct module { u8 *base; Elf32_Sym *sym; const char *str; u32 nsym, *init, ninit; };
static struct module exe, lib;
static const char *mode;
static void *mod_sym(struct module *m, const char *n)
{
    u32 i;
    for (i = 1; i < m->nsym; i++) if (m->sym[i].st_value && !strcmp(m->str + m->sym[i].st_name, n)) return m->base + m->sym[i].st_value;
    return 0;
}

/* ---- imports nobody expects to be reached: name them when they are */
static int traps;
static int trap(const char *n) { traps++; printf("  btstack called %s (no stand-in, answered 0)\n", n); return 0; }
static void *trap_for(const char *n)
{
    static u32 *pool; static int k;
    u32 *c;
    if (!pool) pool = mmap(0, 1 << 16, PROT_READ | PROT_WRITE | PROT_EXEC, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
    c = pool + 4 * k++;
    c[0] = 0xe59f0000; c[1] = 0xe59ff000; c[2] = (u32)n; c[3] = (u32)trap;   /* ldr r0,[pc]; ldr pc,[pc] */
    __builtin___clear_cache((char *)c, (char *)(c + 4));
    return c;
}

/* ---- stand-ins */
static struct { void *key; pthread_mutex_t m; } mx[64];
static pthread_mutex_t mxl = PTHREAD_MUTEX_INITIALIZER;
static pthread_mutex_t *mxof(void *k)
{
    int i;
    pthread_mutex_lock(&mxl);
    for (i = 0; mx[i].key && mx[i].key != k; i++) ;
    if (!mx[i].key) { pthread_mutexattr_t a; pthread_mutexattr_init(&a); pthread_mutexattr_settype(&a, PTHREAD_MUTEX_RECURSIVE); pthread_mutex_init(&mx[i].m, &a); mx[i].key = k; }
    pthread_mutex_unlock(&mxl);
    return &mx[i].m;
}
static int locks, unlocks, wakes, started;
static int wake_task(void) { wakes++; return 0; }
/* the stack wakes its own task through the unit's C++ framework, which is not here: that one function is replaced by a counter, but only
 * at the first locked call after the trigger, when the library has already compared the hash of the whole program */
static int b_lock(void *k)
{
    if (started == 1) { started = 2; ((u32 *)0x2894b8)[0] = 0xe51ff004; ((u32 *)0x2894b8)[1] = (u32)wake_task; __builtin___clear_cache((char *)0x2894b8, (char *)0x2894c0); }
    locks++; return pthread_mutex_lock(mxof(k)); }
static int b_unlock(void *k) { unlocks++; return pthread_mutex_unlock(mxof(k)); }
static int q_lock(void *k) { return pthread_mutex_lock(mxof(k)); }
static int q_unlock(void *k) { return pthread_mutex_unlock(mxof(k)); }
static int zero(void) { return 0; }
static int b_time(long long *t) { *t = 123456; return 0; }
static int *q_errno(void) { return &errno; }
static int q_clock(int c, struct timespec *t) { EXPECT(c == 2, "clock %d", c); return clock_gettime(CLOCK_MONOTONIC, t); }
static int q_nanosleep(const struct timespec *a, struct timespec *b) { long long n = (a->tv_sec * 1000000000LL + a->tv_nsec) / 20; struct timespec t = {n / 1000000000, n % 1000000000}; return nanosleep(&t, 0); }
static int q_open(const char *p, int f, int perm)
{
    EXPECT(!(f & ~(3 | 8 | 0x80 | 0x100 | 0x200 | 0x400)), "open flags %x for %s", f, p);
    return open(p, (f & 3) | (f & 8 ? O_APPEND : 0) | (f & 0x80 ? O_NONBLOCK : 0) | (f & 0x100 ? O_CREAT : 0) | (f & 0x200 ? O_TRUNC : 0) | (f & 0x400 ? O_EXCL : 0), perm);
}
static int q_fcntl(int fd, int c, int a)                              /* QNX: 0 F_DUPFD, 2 F_SETFD, 3 F_GETFL, 4 F_SETFL; O_NONBLOCK 0x80 */
{
    int r;
    EXPECT(c == 0 || c == 2 || c == 3 || c == 4, "fcntl %d", c);
    if (c == 3) { r = fcntl(fd, F_GETFL); return r < 0 ? r : (r & 3) | (r & O_NONBLOCK ? 0x80 : 0); }
    return fcntl(fd, c == 0 ? F_DUPFD : c == 2 ? F_SETFD : F_SETFL, c == 4 ? (a & 0x80 ? O_NONBLOCK : 0) : a);
}
static int conv(int r, struct stat *s, u32 *q) { if (!r) { memset(q, 0, 72); q[0] = s->st_ino; q[2] = s->st_size; q[11] = s->st_mode; } return r; }
static int q_stat(const char *p, u32 *q) { struct stat s; return conv(stat(p, &s), &s, q); }
static int q_fstat(int fd, u32 *q) { struct stat s; return conv(fstat(fd, &s), &s, q); }
static int q_statvfs(const char *p, u32 *q) { int i; memset(q, 0, 64); q[0] = q[1] = 4096; for (i = 2; i < 12; i += 2) q[i] = 0x100000; return 0; }
static char *q_getenv(const char *n) { static char v[16]; if (strcmp(n, "WLCP_BTHOOK")) return 0; strcpy(v, mode); return v; }
static int q_create(pthread_t *t, void *a, void *(*f)(void *), void *x) { return pthread_create(t, 0, f, x); }
static int q_getsched(pthread_t t, int *pol, int *sp) { *pol = 2; sp[0] = 10; return 0; }
static int phone_side = -1, refuse;
static int q_socket(int d, int t, int p) { int s[2]; EXPECT(d == 2 && t == 1, "socket(%d,%d)", d, t); socketpair(AF_UNIX, SOCK_STREAM, 0, s); phone_side = s[1]; return s[0]; }
static int q_connect(int fd, const u8 *a, int n)
{
    EXPECT(a[1] == 2 && a[2] == 0xdf && a[3] == 0xfe && a[4] == 127 && a[7] == 1, "connect to %d.%d.%d.%d:%d", a[4], a[5], a[6], a[7], a[2] << 8 | a[3]);
    if (refuse) { errno = 261; return -1; }
    return 0;
}
static int q_getsockopt(int fd, int l, int o, int *v, int *n) { *v = 0; return 0; }
static int q_poll(struct pollfd *p, int n, int to)
{
    struct pollfd l[4]; int i, r;
    for (i = 0; i < n; i++) { l[i].fd = p[i].fd; l[i].events = (p[i].events & 5 ? POLLIN : 0) | (p[i].events & 2 ? POLLOUT : 0); l[i].revents = 0; }
    r = poll(l, n, to > 100 ? 100 : to);
    for (i = 0; i < n; i++) p[i].revents = (l[i].revents & POLLIN ? p[i].events & 5 : 0) | (l[i].revents & POLLOUT ? 2 : 0) | (l[i].revents & POLLHUP ? 0x40 : 0);
    return r;
}
static int real_logs; static u32 real_lr;
static int real_logcv(void *self, int level, const char *fmt, const char *a, int b)
{
    char t[300];
    if ((u32)self == CHAN) { real_logs++; snprintf(t, sizeof t, fmt, a, b); printf("  btstack's log: %s\n", t); }
    return 0;
}
static void *real_ctor(u8 *self, const void *name, int level, int flags) { *(short *)(self + 0x38) = 2; return self; }
static int q_dladdr(const void *p, const void **i)
{
    u32 a = (u32)p;
    i[0] = a == (u32)real_logcv || a == (u32)real_ctor ? "libiplcommon.so" : a >= (u32)lib.base && a < (u32)lib.base + 0x20000 ? "hook" : a >= 0x100000 && a < 0x519000 ? "btstack" : 0;
    i[1] = i[0] && !strcmp(i[0], "btstack") ? (void *)0x100000 : i[0] && !strcmp(i[0], "hook") ? (void *)lib.base : (void *)0x20000000;
    i[2] = 0; i[3] = 0;
    return i[0] != 0;
}
static void *lib_import(const char *n);
static void *q_dlsym(void *h, const char *n)
{
    int own = mod_sym(&lib, LOGCV) != 0;
    EXPECT(h == (void *)-2 || h == (void *)-3, "dlsym handle %p", h);
    if (h == (void *)-3 || own) {
        if (!strcmp(n, LOGCV)) return h == (void *)-3 ? real_logcv : mod_sym(&exe, n);
        if (!strcmp(n, CTOR)) return h == (void *)-3 ? real_ctor : mod_sym(&exe, n);
    }
    if (h == (void *)-3) return 0;
    if (mod_sym(&exe, n)) return mod_sym(&exe, n);
    if (mod_sym(&lib, n)) return mod_sym(&lib, n);
    return lib_import(n);
}
#define S(n, f) if (!strcmp(name, n)) return (void *)(f);
#define L(f) S(#f, f)
static void *lib_import(const char *name)
{
    L(close) L(read) L(write) L(memcmp) L(memset) L(snprintf) L(vsnprintf) L(strcmp) L(strncpy) L(unlink) L(pipe) L(pthread_self) L(rename) L(_exit) L(recv) L(send)
    S("open", q_open) S("fcntl", q_fcntl) S("stat", q_stat) S("fstat", q_fstat) S("statvfs", q_statvfs) S("getenv", q_getenv) S("unsetenv", zero)
    S("clock_gettime", q_clock) S("nanosleep", q_nanosleep) S("__get_errno_ptr", q_errno) S("dlsym", q_dlsym) S("dladdr", q_dladdr)
    S("pthread_attr_init", zero) S("pthread_attr_destroy", zero) S("pthread_attr_setdetachstate", zero) S("pthread_attr_setstacksize", zero)
    S("pthread_create", q_create) S("pthread_getschedparam", q_getsched) S("pthread_setschedparam", zero) S("pthread_sigmask", zero) S("sigfillset", zero)
    S("pthread_mutex_lock", q_lock) S("pthread_mutex_unlock", q_unlock) S("socket", q_socket) S("connect", q_connect) S("getsockopt", q_getsockopt)
    S("setsockopt", zero) S("poll", q_poll) S("__register_frame_info", zero) S("__deregister_frame_info", zero) S("__cxa_finalize", zero)
    if (!strncmp(name, "_ITM_", 5)) return 0;
    printf("the library asks for %s, which this test does not have\n", name); fails++;
    return 0;
}
static void *exe_import(const char *name, int type)
{
    void *p;
    if ((p = mod_sym(&lib, name))) return p;                           /* preloaded: the library comes first */
    S(LOGCV, real_logcv) S(CTOR, real_ctor)
    S("pthread_mutex_lock", b_lock) S("pthread_mutex_unlock", b_unlock) L(memcpy) L(memset) L(memcmp) L(memmove) L(strlen) S("_ZN4osal4Time12getTimestampERx", b_time)
    L(vsnprintf)
    if (type == STT_OBJECT) return calloc(1, 256);
    return trap_for(name);
}

static void load(struct module *m, const char *path, u32 at, u32 size)
{
    static u8 file[1 << 22];
    Elf32_Ehdr *eh = (Elf32_Ehdr *)file; Elf32_Phdr *ph; Elf32_Dyn *d = 0; Elf32_Rel *rel[2] = {0, 0};
    u32 sz[2] = {0, 0}, i, k; int fd = open(path, O_RDONLY);
    if (fd < 0 || read(fd, file, sizeof file) <= 0) { printf("cannot read %s\n", path); exit(2); }
    close(fd);
    if (mmap((void *)(at ? at : 0x100000), size, PROT_READ | PROT_WRITE | PROT_EXEC, MAP_PRIVATE | MAP_ANONYMOUS | MAP_FIXED, -1, 0) == MAP_FAILED) { perror("mmap"); exit(2); }
    m->base = (u8 *)at;
    ph = (Elf32_Phdr *)(file + eh->e_phoff);
    for (i = 0; i < eh->e_phnum; i++) {
        if (ph[i].p_type == PT_LOAD) memcpy(m->base + ph[i].p_vaddr, file + ph[i].p_offset, ph[i].p_filesz);
        if (ph[i].p_type == PT_DYNAMIC) d = (Elf32_Dyn *)(m->base + ph[i].p_vaddr);
    }
    for (; d && d->d_tag; d++) {
        u8 *p = m->base + d->d_un.d_ptr;
        switch (d->d_tag) {
        case DT_SYMTAB: m->sym = (Elf32_Sym *)p; break; case DT_STRTAB: m->str = (char *)p; break;
        case DT_HASH: m->nsym = ((u32 *)p)[1]; break; case DT_REL: rel[0] = (Elf32_Rel *)p; break; case DT_RELSZ: sz[0] = d->d_un.d_val; break;
        case DT_JMPREL: rel[1] = (Elf32_Rel *)p; break; case DT_PLTRELSZ: sz[1] = d->d_un.d_val; break;
        case DT_INIT_ARRAY: m->init = (u32 *)p; break; case DT_INIT_ARRAYSZ: m->ninit = d->d_un.d_val / 4; break;
        }
    }
    for (k = 0; k < 2; k++) for (i = 0; i < sz[k] / sizeof(Elf32_Rel); i++) {
        u32 *w = (u32 *)(m->base + rel[k][i].r_offset), t = ELF32_R_TYPE(rel[k][i].r_info);
        Elf32_Sym *s = &m->sym[ELF32_R_SYM(rel[k][i].r_info)];
        if (t == R_ARM_RELATIVE) { *w += (u32)m->base; continue; }
        if (t == R_ARM_COPY) continue;
        if (t != R_ARM_JUMP_SLOT && t != R_ARM_GLOB_DAT) { printf("relocation %u\n", t); exit(2); }
        if (s->st_shndx) *w = (u32)m->base + s->st_value;
        else if (t == R_ARM_GLOB_DAT && s->st_value) *w = s->st_value;
        else *w = (u32)(m == &lib ? lib_import(m->str + s->st_name) : exe_import(m->str + s->st_name, ELF32_ST_TYPE(s->st_info)));
    }
}

/* btstack's own code from the test of the "Primary DID registered" message to the end of startBtStack */
void start_trigger(void *self);
__asm__(".text\n.arm\n.global start_trigger\n.type start_trigger,%function\nstart_trigger:\n"
        " push {r4-r11,lr}\n sub sp,sp,#0x11c\n mov r5,r0\n ldr r4,=0x2d11b0\n ldr r6,=0x79c\n mov r7,#1\n mov r8,#0\n ldr r0,=start_trigger_name\n str r0,[sp,#0x14]\n"
        " ldr ip,=0x120ed4\n bx ip\n .ltorg\n start_trigger_name: .asciz \"startBtStack\"\n .align 2\n");

#define CALL(a) ((u32 (*)(u32, u32, u32))(a))
static int wait_log(const char *path, const char *what, int ms)
{
    static char b[1 << 17];
    for (; ms > 0; ms -= 10) {
        int fd = open(path, O_RDONLY), n = fd >= 0 ? read(fd, b, sizeof b - 1) : 0;
        if (fd >= 0) close(fd);
        b[n > 0 ? n : 0] = 0;
        if (strstr(b, what)) return 1;
        usleep(10000);
    }
    return 0;
}
static int in_use(int i) { return ((u8 *)SLOTS)[16 * i + 13] & 1; }
static int list_len(u32 head) { u32 p = *(u32 *)head, prev = head; int n = 0; for (; p != head && n < 100; p = *(u32 *)p, n++) { EXPECT(((u32 *)p)[1] == prev, "broken list"); prev = p; } return n; }
static void crash(int s, siginfo_t *si, void *u) { ucontext_t *c = u; printf("CRASH signal %d at %p, pc %lx lr %lx\n", s, si->si_addr, c->uc_mcontext.arm_pc, c->uc_mcontext.arm_lr); fflush(stdout); _exit(3); }
static void touch(const char *p) { close(open(p, O_CREAT | O_WRONLY, 0644)); }

int main(int c, char **v)
{
    static u8 obj[0x800], chans[3][0x100] __attribute__((aligned(8))), svc[3][8] __attribute__((aligned(8)));
    static u32 osmutex[4], osmutex2[4];
    struct sigaction sa = {0};
    const char *log; int i, bridge, want_bad = c > 4;
    setvbuf(stdout, 0, _IONBF, 0);
    sa.sa_sigaction = crash; sa.sa_flags = SA_SIGINFO; sigaction(SIGSEGV, &sa, 0); sigaction(SIGILL, &sa, 0); sigaction(SIGBUS, &sa, 0);
    mode = v[3];
    bridge = !strcmp(mode, "bridge");
    log = bridge ? "/mnt/ota/wlcp/logs/bthook.log" : "/ramdisk/wlcp/bthook.log";
    load(&lib, v[2], 0x50000000, 0x20000);
    load(&exe, v[1], 0, 0x419000);
    if (c > 4 && !strcmp(v[4], "textflip")) *(u8 *)0x150000 ^= 1;
    /* what the stack's own start has done by then: the lock objects, empty lists, the SDP server's own record, three stock RFCOMM servers */
    *(u32 *)(GOT + 0x14558) = 1; *(u32 **)(GOT + 0x144a0 + 4) = osmutex; *(u32 **)(GOT + 0x144a0 + 8) = osmutex2;
    for (i = 0; i < 4; i++) { u32 *h = (u32 *)(BT + 0x1bf238 + 8 * i); h[0] = h[1] = (u32)h; }    /* the stack's task lists, by priority */
    for (i = 0; i < 6; i++) { u32 *h = (u32 *)(SLOTS + 16 * i); h[0] = h[1] = (u32)h; }
    { u32 *h = (u32 *)SDPDB, *r = (u32 *)(BT + 0x1bb1fc); h[0] = h[1] = (u32)r; r[0] = r[1] = (u32)h; }
    for (i = 0; i < (int)lib.ninit; i++) if (lib.init[i] && lib.init[i] != 0xffffffff) ((void (*)(void))lib.init[i])();
    CALL(0x119730)(CHAN, (u32)"CON_BTSTACK_BTSERVICES", 7);               /* btstack's call of the constructor, through its PLT */
    if (want_bad) {
        usleep(700000); start_trigger(obj); usleep(900000);
        EXPECT(wait_log(log, "identity mismatch", 10), "no mismatch reported");
        EXPECT(!in_use(0) && list_len(SDPDB) == 1, "the library acted on a different program");
        printf("%s: %s\n", mode, fails ? "FAILED" : "refused, nothing touched"); return fails != 0;
    }
    if (!strcmp(mode, "log")) { EXPECT(wait_log(log, "slot logging finished", 60000), "log mode did not finish"); goto out; }
    if (!strcmp(mode, "probe")) { EXPECT(wait_log(log, "PROBE PASSED", 20000), "probe did not pass"); goto out; }
    for (i = 0; i < 3; i++) {
        *(u32 *)(chans[i] + 8) = (u32)zero; *(u16 *)(chans[i] + 12) = 0x200;
        u32 rc = CALL(0x242594)((u32)chans[i], (u32)svc[i], 7);
        EXPECT(rc == 0 && svc[i][0] == i + 1, "stock server %d: rc %u id %u", i, rc, svc[i][0]);
    }
    EXPECT(*(short *)(CHAN + 0x38) == 1, "trace threshold %d", *(short *)(CHAN + 0x38));
    started = 1;
    start_trigger(obj);
    EXPECT(real_logs == 1 && obj[0x1b0] == 1, "btstack's start did not run through (%d messages)", real_logs);
    EXPECT(wait_log(log, !strcmp(mode, "arm") ? "level 2a done" : "registered: RFCOMM channel 4", 20000), "no registration");
    EXPECT(*(short *)(CHAN + 0x38) == 2, "trace threshold not put back: %d", *(short *)(CHAN + 0x38));
    if (!strcmp(mode, "arm")) { EXPECT(!in_use(3) && list_len(SDPDB) == 1, "level arm registered something"); goto out; }
    EXPECT(in_use(3) && !in_use(4), "server slots");
    EXPECT(list_len(SDPDB) == 3, "%d service records", list_len(SDPDB));
    printf("  in btstack's own tables: RFCOMM server 4 in use, %d service records (1 stock + iAP2 + CarPlay)\n", list_len(SDPDB));
    EXPECT(wakes > 0, "the stack did not wake its task");
    { u32 p = *(u32 *)SDPDB; int n = 0; for (; p != SDPDB; p = *(u32 *)p, n++) if (((u8 *)p)[8]) { u32 a = *(u32 *)(p + 12); int k;
        printf("    record %d: handle %08x, %d attributes:", n, *(u32 *)(p + 0x14), ((u8 *)p)[8]);
        for (k = 0; k < ((u8 *)p)[8]; k++) printf(" %04x", *(u16 *)(a + 12 * k)); printf("\n"); } }
    u32 chan = *(u32 *)(SLOTS + 48);                     /* our channel, as it hangs in btstack's server slot */
    EXPECT(chan >= (u32)lib.base && chan < (u32)lib.base + 0x20000, "server 4 is not the library's: %x", chan);
    if (bridge) {                                        /* a phone asks to open; no radio link exists, so btstack must answer 1 and nothing may hang */
        u32 ev[8] = {1};
        refuse = 1; ((void (*)(u32, void *))*(u32 *)(chan + 8))(chan, ev);
        EXPECT(wait_log(log, "refused, no daemon on 127.0.0.1:57342 (errno 261), RF_RespondChannel rc=1", 5000), "no refusal");
        refuse = 0; ((void (*)(u32, void *))*(u32 *)(chan + 8))(chan, ev);
        EXPECT(wait_log(log, "daemon reachable (127.0.0.1:57342), accepted, RF_RespondChannel rc=1", 5000), "no acceptance");
    }
    /* take it all out again with btstack's own functions, the ones the library's rollback uses */
    { u32 p, q, rc; u8 s[8] = {4};
      for (p = *(u32 *)SDPDB; p != SDPDB; p = q) { q = *(u32 *)p; if (p >= (u32)lib.base && p < (u32)lib.base + 0x20000) { rc = CALL(0x20bde8)(p, 0, 0); EXPECT(rc == 0, "SDP_RemoveRecord %u", rc); } }
      rc = CALL(0x242530)(chan, (u32)s, 0); EXPECT(rc == 0, "RF_DeregisterServerChannel %u", rc);
      EXPECT(list_len(SDPDB) == 1 && !in_use(3) && in_use(2), "not back to the stock state"); }
    printf("  removed again: 1 stock record, stock servers 1-3 untouched\n");
    EXPECT(locks == unlocks && locks > 0, "stack lock: %d locks, %d unlocks", locks, unlocks);
out:
    EXPECT(!traps, "%d calls to functions without a stand-in", traps);
    printf("%s: %s\n", mode, fails ? "FAILED" : "passed");
    return fails != 0;
}
