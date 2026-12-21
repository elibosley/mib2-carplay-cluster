/* SPDX-License-Identifier: GPL-2.0-or-later */
/* The start of a program on the unit, as in its own loadandshowimage: the loader leaves argc, the arguments, the environment and
 * its own table on the stack, and in r0 what it wants called at the end. */
#include <stdlib.h>
extern void _init_libc(int argc, char **argv, char **envp, void *auxv, void (*at_exit)(void));
extern int main(int argc, char **argv);

__attribute__((naked, noreturn, used)) void _start(void) {
    __asm__("mov r1, sp\n\tmov fp, #0\n\tbic sp, sp, #7\n\tb unit_start\n");
}

__attribute__((noreturn, used)) void unit_start(void (*at_exit)(void), int *stack) {
    int argc = stack[0];
    char **argv = (char **) (stack + 1), **envp = argv + argc + 1, **end = envp;
    while (*end) end++;
    _init_libc(argc, argv, envp, end + 1, at_exit);
    errno = 0;
    exit(main(argc, argv));
}
