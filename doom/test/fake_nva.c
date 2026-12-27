/* SPDX-License-Identifier: GPL-2.0-or-later */
/* Stand-in for the unit's audio library in the checks: the alert channel's format (48 kHz, one channel, 2 bytes, 512 frames x 3), a
 * write takes as long as its fragment plays, and what was played goes to $FAKE_NVA_LOG: a line at each open and close, and how many
 * of the writes since the last line were loud. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <time.h>
struct info { uint32_t samples, channels, size, fragments, rate; uint8_t asad, read, pad[2]; char path[30]; uint8_t pad2[2]; };
static int handle, writes, loud;
static void note(const char *what) {
    FILE *f = fopen(getenv("FAKE_NVA_LOG") ? getenv("FAKE_NVA_LOG") : "/dev/null", "a");
    if (f) { fprintf(f, "%s writes %d loud %d\n", what, writes, loud); fclose(f); }
}
int nvaudio_pcm_open(void **p, const char *name) {
    if (strcmp(name, "ANN3")) return 1;
    *p = &handle; writes = loud = 0; note("open ANN3"); return 0;
}
int nvaudio_pcm_info(void *p, struct info *i) {
    if (p != &handle) return 1;
    memset(i, 0, sizeof *i); i->samples = 512; i->channels = 1; i->size = 2; i->fragments = 3; i->rate = 48000; strcpy(i->path, "ANN3");
    return 0;
}
int nvaudio_pcm_write(void *p, const void *b, uint32_t bytes, const uint8_t *meta, uint32_t ms) {
    struct timespec t = {0, 10666667};
    const int16_t *s = b; uint32_t k; int big = 0;
    (void) meta; (void) ms;
    if (p != &handle || bytes != 1024) return 1;
    for (k = 0; k < bytes / 2; k++) if (s[k] > 1000 || s[k] < -1000) big = 1;
    writes++; loud += big;
    if (writes == 25) { note("playing"); writes = loud = 0; }     /* each line: the last 25 writes */
    nanosleep(&t, NULL);
    return 0;
}
int nvaudio_pcm_close(void *p) { if (p != &handle) return 1; note("close"); return 0; }
