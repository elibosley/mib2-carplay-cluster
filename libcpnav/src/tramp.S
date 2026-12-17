/*
 * Hook trampoline for ipod-drvr-iap2.so (MU1427 build).
 *
 * The driver is patched ON DISK at link_handle_iap2pkt+0x670 (0x13470). The four words there
 *   movw r2,#0x5702 ; cmp r3,r2 ; beq 0x13820 ; bhi 0x13524
 * become a position-independent jump through a spare data word (0xaf09c) that libcpnav fills
 * with the address of this trampoline:
 *   ldr r12,[pc,#4] ; add r12,pc,r12 ; ldr pc,[r12] ; .word (0xaf09c-0x1347c)
 * So the runtime memory of the driver is never written (the unit refuses that); only its file
 * is patched, and libcpnav writes one data word.
 *
 * On entry the registers are as at 0x13470: r5=driver context, r3=message ID, r4=first
 * parameter, r7=parameter bytes. r12 was clobbered by the jump stub (it held the slot address);
 * r12 is dead at the dispatch head, so that is fine. We are jumped to, not called, so lr still
 * holds the driver's lr; it is saved and restored.
 *
 * cpnav_on_msg() returns non-zero when it consumed the message: we then leave through the
 * driver's common exit (0x1401c, g_cpnav_done). Otherwise we reproduce the four displaced
 * instructions exactly and hand control back to the driver with the same registers and flags:
 *   equal   -> 0x13820 (g_cpnav_eq, what the original beq took)
 *   higher  -> 0x13524 (g_cpnav_hi, what the original bhi took)
 *   else    -> 0x13480 (g_cpnav_cont, the instruction after the displaced four)
 * libcpnav fills g_cpnav_* with driver_base + offset at install time.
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
    /* not consumed: reproduce movw r2,#0x5702 ; cmp r3,r2 ; beq ; bhi ; else.
     * The jumps below (push/ldr/add/ldr/str/pop) do not touch the condition flags, so the
     * flags from this cmp reach the driver target just as the original branch would leave them. */
    movw    r2, #0x5702
    cmp     r3, r2
    beq     .Leq
    bhi     .Lhi
.Lcont:
    push    {r0, r1}
    ldr     r0, .Loc
.LpcC:
    add     r0, pc, r0
    ldr     r0, [r0]
    str     r0, [sp, #4]
    pop     {r0, pc}
.Leq:
    push    {r0, r1}
    ldr     r0, .Loe
.LpcE:
    add     r0, pc, r0
    ldr     r0, [r0]
    str     r0, [sp, #4]
    pop     {r0, pc}
.Lhi:
    push    {r0, r1}
    ldr     r0, .Loh
.LpcH:
    add     r0, pc, r0
    ldr     r0, [r0]
    str     r0, [sp, #4]
    pop     {r0, pc}
.Ldone:
    push    {r0, r1}
    ldr     r0, .Lod
.LpcD:
    add     r0, pc, r0
    ldr     r0, [r0]
    str     r0, [sp, #4]
    pop     {r0, pc}
    .align 2
.Loc:
    .word   g_cpnav_cont - (.LpcC + 8)
.Loe:
    .word   g_cpnav_eq - (.LpcE + 8)
.Loh:
    .word   g_cpnav_hi - (.LpcH + 8)
.Lod:
    .word   g_cpnav_done - (.LpcD + 8)
    .size cpnav_tramp, . - cpnav_tramp

    .section .note.GNU-stack,"",%progbits
