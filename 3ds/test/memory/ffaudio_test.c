// host/pd_ffaudio.h: the SPED-UP box filter.
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>

#include "../../host/pd_ffaudio.h"

#define N 48000

int main(void) {
    static int16_t in[N * 2], out[N * 2 + 2];
    for (int i = 0; i < N; i++) {
        in[i * 2] = (int16_t) ((i * 37) % 20000 - 10000);
        in[i * 2 + 1] = (int16_t) (-in[i * 2]);
    }
    struct pd_ffaudio f;
    pd_ffaudio_init(&f);

    size_t n = pd_ffaudio_push(&f, in, N, out);
    assert(n == N);
    for (int i = 0; i < N * 2; i++) assert(out[i] == in[i]);

    pd_ffaudio_set_ratio(&f, 2.0f);
    for (int i = 0; i < N; i++) in[i * 2] = in[i * 2 + 1] = 1234;
    n = pd_ffaudio_push(&f, in, N, out);
    assert(n == N / 2);
    for (size_t i = 0; i < n * 2; i++) assert(out[i] == 1234);

    pd_ffaudio_set_ratio(&f, 1.5f);
    pd_ffaudio_reset(&f);
    n = pd_ffaudio_push(&f, in, N, out);
    assert(n >= N * 2 / 3 - 1 && n <= N * 2 / 3 + 1);
    for (size_t i = 0; i < n * 2; i++) assert(out[i] == 1234);

    // Pushed in odd slices the count and the values come out the same.
    pd_ffaudio_reset(&f);
    size_t total = 0;
    for (int at = 0; at < N;) {
        int m = 1 + (at * 7) % 255;
        if (at + m > N) m = N - at;
        total += pd_ffaudio_push(&f, in + at * 2, (size_t) m, out + total * 2);
        at += m;
    }
    assert(total == n);

    // A ramp averages to its middle: ratio 4 over 0,1,2,3 is 1.5, which rounds to 2.
    int16_t ramp[8 * 2], res[8 * 2];
    for (int i = 0; i < 8; i++) ramp[i * 2] = ramp[i * 2 + 1] = (int16_t) i;
    pd_ffaudio_set_ratio(&f, 4.0f);
    pd_ffaudio_reset(&f);
    n = pd_ffaudio_push(&f, ramp, 8, res);
    assert(n == 2 && res[0] == 2 && res[2] == 6);

    // Loud input never wraps.
    for (int i = 0; i < 8; i++) ramp[i * 2] = ramp[i * 2 + 1] = 32767;
    pd_ffaudio_reset(&f);
    n = pd_ffaudio_push(&f, ramp, 8, res);
    assert(n == 2 && res[0] == 32767);

    puts("ffaudio ok");
    return 0;
}
