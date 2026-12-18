/* Link-time stand-in for the unit's QNX libc.so.3: only names matter, never executed. */
#define S(n) void n(void) {}
S(dlsym) S(dlopen) S(open) S(write) S(close) S(lseek64) S(snprintf) S(vsnprintf) S(memcpy)
S(memset) S(memcmp) S(strlen) S(strstr) S(strcmp) S(getenv) S(clock_gettime) S(getpid) S(mkdir) S(time)
S(usleep) S(pthread_create) S(unlink)
