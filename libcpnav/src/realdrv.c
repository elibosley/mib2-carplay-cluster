/*
 * End-to-end test of build/libcpnav.so, the file that goes on the unit, inside the unit's real
 * iAP2 driver.
 *
 * Loads it with the stock ipod-drvr-iap2.so and ipod-transport-usbdevice.so (QNX, ARM) into this
 * Linux process under qemu-arm, with small stand-ins for the QNX and mm-ipod functions they
 * import, and connects them to a pretend iPhone. Module code is mapped read-only, as on the unit.
 * The driver runs its own link set-up, identification builders, message dispatch and sends.
 *
 *   realdrv stock   the driver alone: the baseline
 *   realdrv route   with the library: identification, start request, one turn
 *   realdrv late    the same, but the iPhone does not answer the first two start requests
 *   realdrv reject  with the library: the iPhone refuses the identification
 *   realdrv drive   with the library: the drive in /c/test/drive.txt; what the cluster add-on would
 *                   read after message <n> goes to /tmp/drive/<n>, and after the unplugging to 0
 *   realdrv hour    with the library: an hour of updates, one per second of driving
 * Writes each identification the driver sent to /tmp/ident-<mode>-<n>.
 */
#include "qnx.h"
#include <elf.h>
#include <strings.h>
#include <sys/mman.h>
#include <errno.h>
#include <signal.h>
#include <ucontext.h>

#define LIB "/c/build/libcpnav.so"
/* ipod_module[8] is a module's interface table; the transport's has these two */
#define MOD_IFACE 8
#define IF_SEND 10
#define IF_RECV 11
#define CTRL_MSG_TABLE_5200 (3 * 0x52) /* the driver's table of known messages: {name, messages, count} by id >> 8 */

static u32 be16(const u8 *p) { return ((u32)p[0] << 8) | p[1]; }

static int fails;
#define EXPECT(c, ...) do { if (!(c)) { fails++; printf("FAIL %s:%d: ", __FILE__, __LINE__); printf(__VA_ARGS__); printf("\n"); } } while (0)

/* ------------------------------------------------------------------ module loader */

struct module { u8 *base; Elf32_Sym *sym; const char *str; u32 nsym; u32 *init, *fini; };

static void *mod_sym(void *h, const char *name)
{
    struct module *m = h;
    u32 i;
    for (i = 1; i < m->nsym; i++)
        if (m->sym[i].st_shndx && !strcmp(m->str + m->sym[i].st_name, name))
            return m->base + m->sym[i].st_value;
    return 0;
}

static void *stub(const char *name);
static void *lib_stub(const char *name);

static struct module *load(const char *path, u32 at, void *(*import)(const char *))
{
    static u8 file[1 << 20];
    struct module *m = calloc(1, sizeof(*m));
    Elf32_Ehdr *eh = (Elf32_Ehdr *)file;
    Elf32_Phdr *ph;
    Elf32_Dyn *d = 0;
    Elf32_Rel *rel[2] = {0, 0};
    u32 relsz[2] = {0, 0}, i, k;
    FILE *f = fopen(path, "rb");
    if (!f || !fread(file, 1, sizeof(file), f)) { printf("cannot read %s\n", path); exit(2); }
    fclose(f);
    m->base = mmap((void *)at, 0x100000, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS | MAP_FIXED, -1, 0);
    ph = (Elf32_Phdr *)(file + eh->e_phoff);
    for (i = 0; i < eh->e_phnum; i++) {
        if (ph[i].p_type == PT_LOAD) memcpy(m->base + ph[i].p_vaddr, file + ph[i].p_offset, ph[i].p_filesz);
        if (ph[i].p_type == PT_DYNAMIC) d = (Elf32_Dyn *)(m->base + ph[i].p_vaddr);
    }
    for (; d && d->d_tag; d++) {
        u8 *p = m->base + d->d_un.d_ptr;
        switch (d->d_tag) {
        case DT_SYMTAB: m->sym = (Elf32_Sym *)p; break;
        case DT_STRTAB: m->str = (char *)p; break;
        case DT_HASH: m->nsym = ((u32 *)p)[1]; break;
        case DT_REL: rel[0] = (Elf32_Rel *)p; break;
        case DT_RELSZ: relsz[0] = d->d_un.d_val; break;
        case DT_JMPREL: rel[1] = (Elf32_Rel *)p; break;
        case DT_PLTRELSZ: relsz[1] = d->d_un.d_val; break;
        case DT_INIT_ARRAY: m->init = (u32 *)p; break;
        case DT_FINI_ARRAY: m->fini = (u32 *)p; break;
        }
    }
    for (k = 0; k < 2; k++)
        for (i = 0; i < relsz[k] / sizeof(Elf32_Rel); i++) {
            u32 *w = (u32 *)(m->base + rel[k][i].r_offset), t = ELF32_R_TYPE(rel[k][i].r_info);
            Elf32_Sym *s = &m->sym[ELF32_R_SYM(rel[k][i].r_info)];
            if (t == R_ARM_RELATIVE) { *w += (u32)m->base; continue; }
            if (t != R_ARM_JUMP_SLOT && t != R_ARM_GLOB_DAT) { printf("relocation %u\n", t); exit(2); }
            *w = s->st_shndx ? (u32)m->base + s->st_value : (u32)import(m->str + s->st_name);
        }
    for (i = 0; i < eh->e_phnum; i++)
        if (ph[i].p_type == PT_LOAD && (ph[i].p_flags & PF_X))
            mprotect(m->base, (ph[i].p_memsz + 4095) & ~4095u, PROT_READ | PROT_EXEC);
    return m;
}

/* ------------------------------------------------------------------ QNX and mm-ipod stand-ins */

/* QNX mutexes and condition variables are 8 bytes; keep the real ones beside them */
static struct { void *key; pthread_mutex_t m; pthread_cond_t c; } objs[4096];
static int nobjs;
static pthread_mutex_t objs_lock = PTHREAD_MUTEX_INITIALIZER;
static int obj(void *key, int fresh)
{
    int i;
    pthread_mutex_lock(&objs_lock);
    for (i = 0; i < nobjs && objs[i].key != key; i++) ;
    if (i == nobjs || fresh) {
        pthread_condattr_t a;
        if (i == nobjs) nobjs++;
        if (nobjs == 4096) { printf("out of sync objects\n"); exit(2); }
        objs[i].key = key;
        pthread_mutex_init(&objs[i].m, 0);
        pthread_condattr_init(&a);
        pthread_condattr_setclock(&a, CLOCK_MONOTONIC);
        pthread_cond_init(&objs[i].c, &a);
    }
    pthread_mutex_unlock(&objs_lock);
    return i;
}
static int q_mutex_init(void *m, void *a) { obj(m, 1); return 0; }
static int q_lock(void *m) { return pthread_mutex_lock(&objs[obj(m, 0)].m); }
static int q_unlock(void *m) { return pthread_mutex_unlock(&objs[obj(m, 0)].m); }
static int q_cond_wait(void *c, void *m) { return pthread_cond_wait(&objs[obj(c, 0)].c, &objs[obj(m, 0)].m); }
static int q_cond_signal(void *c) { return pthread_cond_broadcast(&objs[obj(c, 0)].c); }
static int q_cond_timedwait(void *c, void *m, struct timespec *t)
{
    int r = pthread_cond_timedwait(&objs[obj(c, 0)].c, &objs[obj(m, 0)].m, t);
    return r == ETIMEDOUT ? 260 : r; /* QNX's ETIMEDOUT */
}
static int q_clock_gettime(int clk, struct timespec *t) { return clock_gettime(CLOCK_MONOTONIC, t); }
static u32 q_systime_ms(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return (u32)(t.tv_sec * 1000 + t.tv_nsec / 1000000); }
static int *q_errno(void) { return &errno; }
static u32 q_stackavail(void) { return 1 << 20; }
static int q_zero(void) { return 0; }
static int q_one(void) { return 1; }
static int q_minus(void) { return -1; }
static int q_open(const char *p, int flags) { return open("/dev/null", O_RDWR); }
/* at the end QNX points the value at the empty rest, glibc leaves the last one */
static int q_getsubopt(char **o, char *const *t, char **v) { if (!**o) { *v = *o; return -1; } return getsubopt(o, t, v); }
static int q_delay(u32 ms) { usleep(ms * 1000); return 0; }
static char *q_ulltoa(unsigned long long v, char *b, int radix) { sprintf(b, radix == 16 ? "%llx" : "%llu", v); return b; }
/* one timer: the driver's delayed ACK. QNX sends a pulse, whose handler gets the driver's context */
static int (*pulse_fn)(void *ctp, int code, u32 flags, void *handle);
static void *pulse_handle;
static pthread_mutex_t tmr = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t tmr_set = PTHREAD_COND_INITIALIZER;
static u32 tmr_us;
static void *timer_thread(void *arg)
{
    struct timespec t;
    int r;
    pthread_mutex_lock(&tmr);
    for (;;) {
        while (!tmr_us) pthread_cond_wait(&tmr_set, &tmr);
        clock_gettime(CLOCK_REALTIME, &t);
        t.tv_nsec += (long)(tmr_us % 1000000) * 1000; t.tv_sec += tmr_us / 1000000 + t.tv_nsec / 1000000000; t.tv_nsec %= 1000000000;
        r = pthread_cond_timedwait(&tmr_set, &tmr, &t); /* woken early: set again, or stopped */
        if (r != ETIMEDOUT) continue;
        tmr_us = 0;
        pthread_mutex_unlock(&tmr);
        pulse_fn(0, 0, 0, pulse_handle);
        pthread_mutex_lock(&tmr);
    }
    return 0;
}
static int q_pulse_attach(void *dpp, int flags, int code, void *fn, void *handle)
{
    pthread_t t;
    pulse_fn = (int (*)(void *, int, u32, void *))fn;
    pulse_handle = handle;
    pthread_create(&t, 0, timer_thread, 0);
    return 1;
}
static int q_timer_set(int id, int flags, const unsigned long long *nsec, void *old)
{
    pthread_mutex_lock(&tmr);
    tmr_us = (u32)(*nsec / 1000);
    pthread_cond_signal(&tmr_set);
    pthread_mutex_unlock(&tmr);
    return 0;
}
static void *q_obj(void) { return calloc(1, 64); }
static int verbose, no_buffers;
static void q_log(void *dev, int level, const char *fmt, ...)
{
    va_list ap;
    if (strstr(fmt, "No packets in receive list")) no_buffers++;
    if (level > verbose) return;
    va_start(ap, fmt); printf("    driver: "); vprintf(fmt, ap); va_end(ap);
    if (!strchr(fmt, '\n')) printf("\n");
}

/* the unit's own /etc/mm/iap2.cfg */
static struct { char sec[32], key[32], *val; } cfg[200];
static int ncfg;
static void cfg_read(const char *path)
{
    char line[1024], sec[32] = "", *e;
    FILE *f = fopen(path, "r");
    if (!f) { printf("cannot read %s\n", path); exit(2); }
    while (fgets(line, sizeof(line), f)) {
        line[strcspn(line, "\r\n")] = 0;
        if (line[0] == '[') { snprintf(sec, sizeof(sec), "%.*s", (int)strcspn(line + 1, "]"), line + 1); continue; }
        e = strchr(line, '=');
        if (line[0] == '#' || line[0] == ';' || !e || ncfg == 200) continue;
        *e = 0;
        strcpy(cfg[ncfg].sec, sec);
        snprintf(cfg[ncfg].key, 32, "%.31s", line);
        cfg[ncfg++].val = strdup(e + 1);
    }
    fclose(f);
}
static char *cfg_from(int i, const char *sec, const char *key, int *at)
{
    for (; i < ncfg; i++)
        if (!strcasecmp(cfg[i].sec, sec) && !strcasecmp(cfg[i].key, key)) { if (at) *at = i; return cfg[i].val; }
    if (at) *at = ncfg;
    return 0;
}
static char *q_cfg_find(void *head, const char *sec, const char *key) { return cfg_from(0, sec, key, 0); }
static char *q_list_get(void **it) { int at; char *v = cfg_from((int)it[4], it[0], it[2], &at); it[4] = (void *)(at + 1); return v; }
static char *q_list_init(void *head, void **it, char *sec, char *key, int first) { it[0] = sec; it[2] = key; it[4] = 0; return first ? q_list_get(it) : 0; }

#define S(n, f) if (!strcmp(name, n)) return (void *)(f);
#define L(f) S(#f, f)
static void *stub(const char *name)
{
    L(atoi) L(calloc) L(free) L(getenv) L(malloc) L(memcmp) L(memcpy) L(memmove) L(memset)
    L(rand) L(realloc) L(sprintf) L(srand) L(sscanf) L(strchr) L(strcmp) L(strcpy) L(strdup) L(strlen) L(strncmp)
    L(strncpy) L(strstr) L(strtok) L(strtol) L(strtoul) L(strtoull) L(usleep) L(vsnprintf) L(exit) L(abort)
    L(close) L(read) L(write)
    S("getsubopt", q_getsubopt) S("stricmp", strcasecmp) S("open", q_open) S("delay", q_delay) S("ulltoa", q_ulltoa) S("mkdir", q_zero)
    S("pthread_mutex_init", q_mutex_init) S("pthread_mutex_lock", q_lock) S("pthread_mutex_unlock", q_unlock)
    S("pthread_cond_init", q_mutex_init) S("pthread_cond_wait", q_cond_wait) S("pthread_cond_signal", q_cond_signal)
    S("pthread_cond_timedwait", q_cond_timedwait) S("clock_gettime", q_clock_gettime)
    S("pthread_mutex_destroy", q_zero) S("pthread_cond_destroy", q_zero) S("pthread_condattr_init", q_zero)
    S("pthread_condattr_setclock", q_zero) S("systime_ms", q_systime_ms) S("__get_errno_ptr", q_errno)
    S("__stackavail", q_stackavail) S("TimerCreate", q_one) S("TimerSettime", q_timer_set) S("pulse_attach", q_pulse_attach)
    S("ipod_log", q_log) S("ipod_log_threadid", q_log) S("ipod_print_bytes", q_zero) S("ipod_resmgr_mount", q_zero)
    S("ipod_cfg_load", q_zero) S("ipod_cfg_find", q_cfg_find) S("ipod_cfg_list_init", q_list_init)
    S("ipod_cfg_list_get", q_list_get) S("acp_challenge", q_minus) S("strm_dict_new", q_obj) S("strm_dict_set", q_obj)
    S("mountpoint", "/dev/ipod")
    return (void *)q_zero; /* the rest is not reached, or its result is not used */
}

/* ------------------------------------------------------------------ libcpnav.so's own imports */

static struct module *drv, *tsp;
static int car_reads(void *dev, u8 *b, int len, int timeout);

/* QNX's flag values */
static int l_open(const char *p, int fl, int perm)
{
    int pps = !strncmp(p, "/ramdisk/pps/", 13); /* PPS keeps no end of an older, longer object */
    return open(p, (fl & 3) | (fl & 0x100 ? O_CREAT : 0) | (fl & 8 ? O_APPEND : 0) | (fl & 0x200 || pps ? O_TRUNC : 0), perm);
}
static int l_getpid(void) { return 1; } /* DriveCheck looks for this process: one that is always there */
static char *l_getenv(const char *n) { return !strcmp(n, "CPNAV_DIR") ? (char *)"/tmp/sd" : 0; }
static void *l_dlopen(const char *name, int how) { return strstr(name, "iap2") ? drv : strstr(name, "usbdevice") ? tsp : 0; }
static void *l_dlsym(void *h, const char *name)
{
    if (h == (void *)-3) return !strcmp(name, "dlopen") ? (void *)l_dlopen : 0;
    /* no USB here: the pretend iPhone stands in for the transport's own receive function */
    if (h == tsp && !strcmp(name, "usbdevice_data_recv")) return (void *)car_reads;
    return mod_sym(h, name);
}
static void *lib_stub(const char *name)
{
    S("open", l_open) S("getpid", l_getpid) S("getenv", l_getenv) S("dlsym", l_dlsym) S("clock_gettime", q_clock_gettime)
    L(close) L(write) L(lseek64) L(mkdir) L(unlink) L(time) L(usleep) L(pthread_create)
    L(memcpy) L(memset) L(snprintf) L(vsnprintf) L(strcmp) L(strstr)
    printf("libcpnav.so imports %s, which this test does not have\n", name);
    exit(2);
}

/* ------------------------------------------------------------------ the pretend iPhone */

static const char *mode;
static pthread_mutex_t air = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t arrived = PTHREAD_COND_INITIALIZER;
static u8 wire[1 << 20];  /* iPhone -> car */
static u32 wn, wr;
static int arrivals;      /* USB transfers the pool has not been told about yet: one link frame each */
static u8 my_seq = 99;
static u8 ctl_sess;
static int idents, started, turn_sent, accepted, linked;
static int answer_at = 1; /* the start request that gets an answer */
static int scripted;      /* main sends the route, not the answer to the start request */
static u16 from_car[64];
static int nfrom;
static u8 asm_buf[8192];
static u32 asm_n;

static u8 neg(const u8 *p, u32 n) { u8 c = 0; while (n--) c += *p++; return (u8)(0 - c); }
static void put(u8 ctl, u8 seq, u8 ack, u8 sess, const u8 *pl, u32 n)
{
    u8 *h = wire + wn;
    u32 t = 9 + (n ? n + 1 : 0);
    h[0] = 0xff; h[1] = 0x5a; h[2] = (u8)(t >> 8); h[3] = (u8)t; h[4] = ctl; h[5] = seq; h[6] = ack; h[7] = sess;
    h[8] = neg(h, 8);
    if (n) { memcpy(h + 9, pl, n); h[9 + n] = neg(pl, n); }
    wn += t;
    arrivals++;
    pthread_cond_signal(&arrived);
}
static u8 car_seq;
/* messages go out one at a time, each after the driver acknowledged the one before. Pool threads
   can take two frames in the wrong order; the driver then drops one, or acknowledges an older one,
   and the phone has to send it again */
static struct { u8 b[256]; u32 n; } outbox[8192];
static int out_n, out_sent, out_acked, resends;
static u32 sent_at;
static u32 *drv_link(void);
static void phone_next(void)
{
    if (out_sent > out_acked || out_sent == out_n) return;
    put(0x40, ++my_seq, car_seq, ctl_sess, outbox[out_sent].b, outbox[out_sent].n);
    out_sent++;
    sent_at = q_systime_ms();
}
static void *phone_resends(void *arg)
{
    for (;;) {
        usleep(50000);
        pthread_mutex_lock(&air);
        if (out_sent > out_acked && q_systime_ms() - sent_at > 1000) {
            resends++;
            printf("    phone: no ACK for %02x (driver last saw %02x, unread %u), sending it again\n",
                   my_seq, ((u8 *)drv_link())[21], wn - wr);
            put(0x40, my_seq, car_seq, ctl_sess, outbox[out_sent - 1].b, outbox[out_sent - 1].n);
            sent_at = q_systime_ms();
        }
        pthread_mutex_unlock(&air);
    }
    return 0;
}
static void phone_says(u32 id, const u8 *p, u32 n)
{
    u8 h[6] = {0x40, 0x40, (u8)((n + 6) >> 8), (u8)(n + 6), (u8)(id >> 8), (u8)id};
    if (out_n == 8192 || n > 250) { printf("outbox full\n"); exit(2); }
    memcpy(outbox[out_n].b, h, 6);
    memcpy(outbox[out_n].b + 6, p, n);
    outbox[out_n++].n = n + 6;
    phone_next();
}

static void phone_hears(u32 id, const u8 *p, u32 n)
{
    if (nfrom < 64) from_car[nfrom++] = (u16)id;
    if (id == 0x1d01) {
        char fn[64];
        FILE *f;
        snprintf(fn, sizeof(fn), "/tmp/ident-%s-%d", mode, ++idents);
        f = fopen(fn, "wb"); fwrite(p, 1, n, f); fclose(f);
        if (!strcmp(mode, "reject") && idents == 1) {
            phone_says(0x1d03, (const u8 *)"\0\4\0\x1e", 4);
        } else {
            phone_says(0x1d02, 0, 0);
            phone_says(0xaa05, 0, 0);
            accepted = 1;
        }
    }
    if (id == 0x5200) {
        static const u8 turn[] = {0, 6, 0, 1, 0, 7, 0, 5, 0, 3, 2, 0, 6, 0, 11, 0, 90, 0, 16, 0, 4, 'M', 'a', 'i', 'n', ' ', 'S', 't', 'r', 'e', 'e', 't', 0};
        u8 route[] = {0, 5, 0, 1, 1, 0, 8, 0, 10, 0, 0, 1, 0x5e, 0, 6, 0, 13, 0, 7};
        int i;
        if (++started < answer_at || scripted) return;
        phone_says(0x5202, turn, sizeof(turn));
        /* far more messages the driver does not know than it has receive buffers; ends at 350 m */
        for (i = 40; i >= 0; i--) {
            route[11] = (u8)((350 + i) >> 8); route[12] = (u8)(350 + i);
            phone_says(0x5201, route, sizeof(route));
        }
        phone_says(0xae01, (const u8 *)"\0\6\0\0\0\1", 6); /* one the driver knows, after ours */
        turn_sent = 1;
    }
}

/* in the transport table, for usbdevice_data_send: one link frame from the driver */
static int car_sends(void *dev, const u8 *b, int len)
{
    u32 n = (u32)len;
    pthread_mutex_lock(&air);
    if (n >= 9 && b[0] == 0xff && b[1] == 0x5a) {
        if (b[6] == my_seq) { out_acked = out_sent; phone_next(); }
        if ((b[4] & 0x80) && n > 10) {
            u32 i;
            for (i = 19; i + 3 <= n - 1; i += 3) if (b[i + 1] == 0) ctl_sess = b[i];
            put(0xc0, ++my_seq, b[5], 0, b + 9, n - 10);
        } else if (n == 9 && !linked) {
            /* the driver's ACK of our SYN: the link is up, so ask who it is, as an iPhone does */
            linked = 1;
            car_seq = b[5];
            phone_says(0x1d00, 0, 0);
        } else if (n > 10) {
            if (b[5] != car_seq) {
                car_seq = b[5];
                put(0x40, my_seq, car_seq, 0, 0, 0);
                if (b[7] == ctl_sess) {
                    memcpy(asm_buf + asm_n, b + 9, n - 10); asm_n += n - 10;
                    while (asm_n >= 6 && be16(asm_buf + 2) <= asm_n) {
                        u32 t = be16(asm_buf + 2);
                        phone_hears(be16(asm_buf + 4), asm_buf + 6, t - 6);
                        memmove(asm_buf, asm_buf + t, asm_n - t); asm_n -= t;
                    }
                }
            }
        }
    }
    pthread_mutex_unlock(&air);
    return len;
}

/* for usbdevice_data_recv: never waits, at most 48 bytes at a time */
static int car_reads(void *dev, u8 *b, int len, int timeout)
{
    u32 n;
    pthread_mutex_lock(&air);
    n = wn - wr;
    if (n > 48) n = 48;
    if (n > (u32)len) n = (u32)len;
    memcpy(b, wire + wr, n);
    wr += n;
    pthread_mutex_unlock(&air);
    return (int)n;
}

/* mm-ipod's thread pool: the transport sends one pulse per USB transfer, and a free thread answers
   it with one call to the driver. The driver handles one link frame per call. */
static int (*drv_recv)(void *ctx);
static u32 drv_ctx[2048];
static u32 *drv_link(void) { return (u32 *)drv_ctx[31]; }
static void *pool(void *arg)
{
    for (;;) {
        pthread_mutex_lock(&air);
        while (!arrivals) pthread_cond_wait(&arrived, &air);
        arrivals--;
        pthread_mutex_unlock(&air);
        drv_recv(drv_ctx);
    }
    return 0;
}

/* from main: queue a message and let the link carry it */
static void tell(u32 id, const u8 *p, u32 n)
{
    pthread_mutex_lock(&air);
    phone_says(id, p, n);
    pthread_mutex_unlock(&air);
}
static int all_read(int secs)
{
    int i;
    for (i = 0; i < secs * 1000 && !(out_acked == out_n && wn == wr); i++) usleep(1000);
    return out_acked == out_n && wn == wr;
}

static u32 param(u8 *b, u32 at, u32 id, const void *v, u32 n)
{
    b[at] = 0; b[at + 1] = (u8)(n + 4); b[at + 2] = 0; b[at + 3] = (u8)id;
    memcpy(b + at + 4, v, n);
    return at + 4 + n;
}
static u32 number(u8 *b, u32 at, u32 id, long long v, u32 size)
{
    u8 x[8];
    u32 i;
    for (i = 0; i < size; i++) x[i] = (u8)(v >> (8 * (size - 1 - i)));
    return param(b, at, id, x, size);
}

/* name=value after name=value; a value runs to the next " name=", so road names keep their spaces */
static u32 fields(char *t, int turn, u8 *b)
{
    static const struct { const char *name; int turn, id, size; } known[] = {
        {"state", 0, 1, 1}, {"road", 0, 3, 0}, {"eta", 0, 5, 8}, {"time", 0, 6, 8}, {"dest", 0, 7, 4}, {"next", 0, 10, 4},
        {"list", 0, 13, -2}, {"app", 0, 19, 0},
        {"index", 1, 1, 2}, {"type", 1, 3, 1}, {"to", 1, 4, 0}, {"side", 1, 8, 1}, {"angle", 1, 11, 2}, {"exit", 1, 13, 0}};
    u32 at = param(b, 0, 0, "\0\x10", 2);
    while (*t) {
        char *v = strchr(t, '='), *e, *n;
        u32 k;
        if (!v) { printf("drive: cannot read '%s'\n", t); exit(2); }
        *v++ = 0;
        e = strchr(v, '=');
        n = v + strlen(v);
        if (e) { *e = 0; n = strrchr(v, ' '); *e = '='; *n++ = 0; }
        for (k = 0; k < sizeof(known) / sizeof(known[0]); k++)
            if (known[k].turn == turn && !strcmp(known[k].name, t)) break;
        if (k == sizeof(known) / sizeof(known[0])) { printf("drive: no field '%s'\n", t); exit(2); }
        if (known[k].size > 0) at = number(b, at, (u32)known[k].id, atoll(v), (u32)known[k].size);
        else if (!known[k].size) at = param(b, at, (u32)known[k].id, v, (u32)strlen(v) + 1);
        else {
            u8 l[32];
            u32 m = 0;
            for (; *v; v += strcspn(v, ","), v += *v == ',') { int i = atoi(v); l[m++] = (u8)(i >> 8); l[m++] = (u8)i; }
            at = param(b, at, (u32)known[k].id, l, m);
        }
        t = n;
    }
    return at;
}

static void keep_object(int n)
{
    char fn[64], b[1300] = "@rg\n"; /* PPS puts the object's name first */
    size_t k;
    FILE *f = fopen("/ramdisk/pps/cpnav/rg", "r");
    if (!f) { EXPECT(0, "nothing published after message %d", n); return; }
    k = 4 + fread(b + 4, 1, sizeof(b) - 4, f);
    fclose(f);
    snprintf(fn, sizeof(fn), "/tmp/drive/%d", n);
    f = fopen(fn, "w");
    fwrite(b, 1, k, f);
    fclose(f);
}

static int drive(const char *path)
{
    char line[400];
    u8 b[300];
    int n = 0;
    FILE *f = fopen(path, "r");
    if (!f) { printf("cannot read %s\n", path); exit(2); }
    mkdir("/tmp/drive", 0777);
    while (fgets(line, sizeof(line), f) && strncmp(line, "unplug", 6)) { /* main does that */
        int turn = !strncmp(line, "turn ", 5);
        line[strcspn(line, "\r\n")] = 0;
        if (!strncmp(line, "lanes raw ", 10)) {
            /* a lane set as bytes */
            const char *h = line + 10;
            u32 at = 0, x;
            for (; sscanf(h, "%2x", &x) == 1 && at < sizeof(b); h += 2) b[at++] = (u8)x;
            tell(0x5204, b, at);
            EXPECT(all_read(20), "message %d not read", n + 1);
            keep_object(++n);
            continue;
        }
        if (!turn && strncmp(line, "route ", 6)) continue; /* for DriveCheck */
        if (!strncmp(line + 5 + !turn, "raw ", 4)) {
            /* a message as bytes */
            const char *h = line + 9 + !turn;
            u32 at = 0, x;
            for (; sscanf(h, "%2x", &x) == 1; h += 2) b[at++] = (u8)x;
            tell(turn ? 0x5202 : 0x5201, b, at);
        } else {
            tell(turn ? 0x5202 : 0x5201, b, fields(line + 5 + !turn, turn, b));
        }
        EXPECT(all_read(20), "message %d not read", n + 1);
        keep_object(++n);
    }
    fclose(f);
    return n;
}

static int open_files(void) { int i, n = 0; for (i = 0; i < 1024; i++) n += fcntl(i, F_GETFD) >= 0; return n; }
static long size_of(const char *p) { struct stat st; return stat(p, &st) ? 0 : (long)st.st_size; }

/* one 0x5201 a second as in a car, a new turn every minute, and messages the driver itself handles between */
static void hour(void)
{
    u8 b[300];
    char t[200];
    int s, files = open_files();
    long log = size_of("/dev/shmem/cpnav.log");
    for (s = 0; s < 3600; s++) {
        int turn = s / 60 + 1;
        if (s % 60 == 0) {
            snprintf(t, sizeof(t), "index=%d type=%d side=1 angle=%d to=Road %d", turn, s % 120 ? 29 : 2, s % 120 ? 0 : 90, turn);
            tell(0x5202, b, fields(t, 1, b));
        }
        snprintf(t, sizeof(t), "state=1 next=%d dest=%d time=%d list=%d", 60 * 20 - s % 60 * 20, (3600 - s) * 20, 3600 - s, turn);
        tell(0x5201, b, fields(t, 0, b));
        if (s % 30 == 0) tell(0xae01, (const u8 *)"\0\6\0\0\0\1", 6);
        if (s % 100 == 99 && !all_read(30)) break;
    }
    EXPECT(all_read(30) && s == 3600, "the link stopped after %d seconds of driving", s);
    EXPECT(open_files() == files, "open files: %d before, %d after", files, open_files());
    printf("hour: log grew by %ld KB\n", (size_of("/dev/shmem/cpnav.log") - log) / 1024);
}

static int heard(u32 id) { int i, n = 0; for (i = 0; i < nfrom; i++) n += from_car[i] == id; return n; }

static void crash(int sig, siginfo_t *si, void *uc)
{
    mcontext_t *c = &((ucontext_t *)uc)->uc_mcontext;
    printf("CRASH signal %d at address %p: pc %08lx lr %08lx (driver at 58000000, transport at 58200000)\n",
           sig, si->si_addr, c->arm_pc, c->arm_lr);
    _exit(3);
}

int main(int argc, char **argv)
{
    static u32 dev[512];
    struct module *lib = 0;
    u32 *tmod, *iface, *drvif;
    pthread_t t;
    int i, r, routes;
    char pps[700] = "";
    FILE *f;
    struct sigaction sa;
    setvbuf(stdout, 0, _IONBF, 0);
    memset(&sa, 0, sizeof(sa));
    sa.sa_sigaction = crash;
    sa.sa_flags = SA_SIGINFO;
    sigaction(SIGSEGV, &sa, 0); sigaction(SIGBUS, &sa, 0); sigaction(SIGILL, &sa, 0);
    mode = argv[1];
    verbose = getenv("V") ? atoi(getenv("V")) : 0;
    if (!strcmp(mode, "late")) answer_at = 3;
    scripted = !strcmp(mode, "drive") || !strcmp(mode, "hour");
    routes = !strcmp(mode, "route") || answer_at > 1;
    mkdir("/ramdisk", 0777); mkdir("/ramdisk/pps", 0777);
    unlink("/ramdisk/pps/cpnav/rg"); unlink("/dev/shmem/cpnav.hook-unproven"); unlink("/dev/shmem/cpnav.log");
    cfg_read("/fw/iap2.cfg");
    /* mm-ipod loads the driver first, then the transport */
    drv = load("/fw/bin/ipod-drvr-iap2.so", 0x58000000, stub);
    tsp = load("/fw/bin/ipod-transport-usbdevice.so", 0x58200000, stub);
    tmod = mod_sym(tsp, "ipod_module");
    iface = (u32 *)tmod[MOD_IFACE];
    iface[IF_RECV] = (u32)&car_reads;
    if (strcmp(mode, "stock")) {
        u32 *msgs = mod_sym(drv, "iap2_ctrl_msg_table");
        void *(*lib_dlopen)(const char *, int);
        mkdir("/tmp/sd", 0777);
        lib = load(LIB, 0x58400000, lib_stub);
        ((void (*)(void))lib->init[0])();
        lib_dlopen = (void *(*)(const char *, int))mod_sym(lib, "dlopen");
        EXPECT(!lib_dlopen("/lib/dll/something-else.so", 0), "dlopen through the library: another file");
        msgs[CTRL_MSG_TABLE_5200 + 2] = 1; /* a driver that already knows 0x52xx is not the one we checked */
        lib_dlopen("/lib/dll/ipod-drvr-iap2.so", 0);
        lib_dlopen("/lib/dll/ipod-transport-usbdevice.so", 0);
        EXPECT(iface[IF_RECV] == (u32)&car_reads, "accepted a driver with another message table");
        msgs[CTRL_MSG_TABLE_5200 + 2] = 0;
        EXPECT(lib_dlopen("/lib/dll/ipod-drvr-iap2.so", 0) == drv, "dlopen through the library: driver");
        EXPECT(lib_dlopen("/lib/dll/ipod-transport-usbdevice.so", 0) == tsp, "dlopen through the library: transport");
        EXPECT(iface[IF_RECV] >> 16 == 0x5840, "the library is not in the transport's table");
    }
    iface[IF_SEND] = (u32)&car_sends;
    /* the device as mm-ipod hands it over: transport at +64, log level at +72 */
    dev[16] = (u32)iface;
    dev[18] = (u32)verbose; /* above 3 the driver also prints every message, from its message table */
    drv_ctx[5] = (u32)dev;
    drvif = (u32 *)((u32 *)mod_sym(drv, "ipod_module"))[MOD_IFACE];
    EXPECT(drvif[8] == (u32)mod_sym(drv, "transport_recv_pkt"), "driver table: receive");
    drv_recv = (int (*)(void *))drvif[8];
    for (i = 0; i < 6; i++)
        pthread_create(&t, 0, pool, 0);
    pthread_create(&t, 0, phone_resends, 0);
    r = ((int (*)(void *, char *))drvif[6])(drv_ctx, strdup("config=/etc/mm/iap2.cfg,ppsdir=/ramdisk/pps/iap2"));
    EXPECT(r == 0, "driver init returned %d", r);
    for (i = 0; i < 200 && !(accepted && (routes ? turn_sent : scripted ? started : 1)); i++)
        usleep(50000);
    for (i = 0; i < 100 && !(heard(0x5000) && heard(0xae00) && out_acked == out_n && wn == wr); i++)
        usleep(50000);
    if (!strcmp(mode, "drive")) printf("drive: %d messages\n", drive("/c/test/drive.txt"));
    if (!strcmp(mode, "hour")) hour();
    usleep(1000000); /* anything that should not come has had its chance */
    printf("%s: driver sent", mode);
    for (i = 0; i < nfrom; i++) printf(" %04x", from_car[i]);
    printf("\n");
    EXPECT(wn == wr, "the driver stopped reading with %u bytes left", wn - wr);
    EXPECT(out_acked == out_n, "the driver acknowledged %d of %d messages", out_acked, out_n);
    EXPECT(!no_buffers, "the driver ran out of receive buffers %d times", no_buffers);
    /* a message sent again can be handled twice, by the stock driver too */
#define TIMES(n, want) (resends ? (n) >= (want) : (n) == (want))
    EXPECT(TIMES(heard(0x5000), 1) && TIMES(heard(0xae00), 1), "the driver's own features did not start");
    f = fopen("/ramdisk/pps/cpnav/rg", "r");
    if (f) { pps[fread(pps, 1, sizeof(pps) - 1, f)] = 0; fclose(f); }
    if (routes) {
        EXPECT(TIMES(idents, 1) && started == answer_at, "%d identifications, %d start requests", idents, started);
        if (strstr(pps, "man_type:n:2\n") && strstr(pps, "angle:n:90\n") && strstr(pps, "dist_next:n:350\n") && strstr(pps, "next_road::Main Street\n") && strstr(pps, "active:n:1\n"))
            printf("%s: published turn: type 2, 90 degrees, 350 m, Main Street\n", mode);
        else
            EXPECT(0, "PPS:\n%s", pps);
    } else if (scripted) {
        EXPECT(started == 1 && strstr(pps, "dist_next:n:"), "%d start requests; PPS '%s'", started, pps);
    } else {
        EXPECT(started == 0 && !pps[0], "%d start requests; PPS '%s'", started, pps);
    }
    if (!strcmp(mode, "reject"))
        EXPECT(TIMES(idents, 2), "%d identifications, expected a second one after the rejection", idents);
    if (lib) {
        /* unplugged: mm-ipod exits, and the library's exit function ends the route */
        ((void (*)(void))lib->fini[0])();
        if (pps[0]) {
            f = fopen("/ramdisk/pps/cpnav/rg", "r");
            pps[fread(pps, 1, sizeof(pps) - 1, f)] = 0; fclose(f);
            EXPECT(strstr(pps, "state:n:0\n") && strstr(pps, "man_index:n:-1\n"), "after the exit:\n%s", pps);
            if (!strcmp(mode, "drive")) keep_object(0);
        }
        EXPECT(size_of("/dev/shmem/cpnav.log") > 0, "no log");
    }
    printf("%s: %s (%d failures)\n", mode, fails ? "FAILED" : "passed", fails);
    _exit(fails != 0);
}
