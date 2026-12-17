/*
 * Hook trampoline for ipod-drvr-iap2.so (MU1427 build), placed at link_handle_iap2pkt+0x670.
 *
 * At that point the driver has decoded one incoming control message:
 *   r5 = driver context, r3 = message ID, r4 = first parameter, r7 = parameter bytes.
 * The two replaced instructions were:
 *   movw r2, #0x5702
 *   cmp  r3, r2
 * cpnav_on_msg() returns non-zero when it consumed the message; we then leave through the
 * driver's common exit (link_handle_iap2pkt+0x121c). Otherwise we re-run the two replaced
 * instructions and continue at link_handle_iap2pkt+0x678 with the same registers and flags.
 */
    .syntax unified
    .arm
    .text
    .align 2
    .global cpnav_tramp
    .hidden cpnav_tramp
    .type cpnav_tramp, %function
cpnav_tramp:
    push    {r0-r3, r12, lr}
    mov     r0, r5
    mov     r1, r3
    mov     r2, r4
    mov     r3, r7
    bl      cpnav_on_msg
    cmp     r0, #0
    pop     {r0-r3, r12, lr}
    bne     .Ldone
    movw    r2, #0x5702
    cmp     r3, r2
    push    {r0, r1}
    ldr     r0, .Lcont_off
.Lpc1:
    add     r0, pc, r0
    ldr     r0, [r0]
    str     r0, [sp, #4]
    pop     {r0, pc}
.Ldone:
    push    {r0, r1}
    ldr     r0, .Ldone_off
.Lpc2:
    add     r0, pc, r0
    ldr     r0, [r0]
    str     r0, [sp, #4]
    pop     {r0, pc}
    .align 2
.Lcont_off:
    .word   g_cpnav_cont - (.Lpc1 + 8)
.Ldone_off:
    .word   g_cpnav_done - (.Lpc2 + 8)
    .size cpnav_tramp, . - cpnav_tramp

    .section .note.GNU-stack,"",%progbits
