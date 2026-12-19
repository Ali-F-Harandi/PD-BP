// Z3dsFile's JNI (n3ds/Z3dsFile.kt): the first bytes of a compressed 3DS game (.zcci, Azahar's Z3DS container), so the
// app can read its cart header (title id, decrypted or not) before the 3DS core is downloaded. Azahar plays the file
// itself; this never decodes more than the header's few kilobytes.
//
// The container's data is zstd's seekable format: ordinary zstd frames one after another, then a skippable frame with
// the seek table. A plain streaming decode from the data's start (which skips skippable frames) gives the game's
// bytes in order, so no seek table is read here.

#include <jni.h>
#include <stdlib.h>

// zstd is built with hidden symbols into this library (CMakeLists.txt's pk_zstd_dec): no export from here either.
#define ZSTDLIB_VISIBLE
#define ZSTDERRORLIB_VISIBLE
#include <zstd.h>

/** The header needs a few kilobytes; nothing asks for more than this. */
#define PK_ZSTD_MAX_HEAD (64 * 1024 * 1024)

/**
 * Decodes [len] bytes of [jin] (the container's data from its start) until [want] bytes come out or the input runs
 * out. Returns what came out (shorter than [want] when the input ended first: give it more), null on a zstd error.
 */
JNIEXPORT jbyteArray JNICALL
Java_com_pokedaisy_app_n3ds_Z3dsFile_nativeHead(JNIEnv* env, jclass cls, jbyteArray jin, jint len, jint want) {
    (void) cls;
    if (want <= 0 || want > PK_ZSTD_MAX_HEAD || len < 0 || len > (*env)->GetArrayLength(env, jin)) return NULL;
    unsigned char* out = malloc((size_t) want);
    if (!out) return NULL;
    ZSTD_DCtx* d = ZSTD_createDCtx();
    if (!d) { free(out); return NULL; }
    jbyte* in = (*env)->GetByteArrayElements(env, jin, NULL);
    if (!in) { ZSTD_freeDCtx(d); free(out); return NULL; }

    ZSTD_inBuffer ib = { in, (size_t) len, 0 };
    ZSTD_outBuffer ob = { out, (size_t) want, 0 };
    int failed = 0;
    while (ob.pos < ob.size && ib.pos < ib.size) {
        size_t inBefore = ib.pos, outBefore = ob.pos;
        size_t r = ZSTD_decompressStream(d, &ob, &ib);
        if (ZSTD_isError(r)) { failed = 1; break; }
        if (ib.pos == inBefore && ob.pos == outBefore) break;   // no progress: the input ends mid-block
    }
    (*env)->ReleaseByteArrayElements(env, jin, in, JNI_ABORT);
    ZSTD_freeDCtx(d);

    jbyteArray result = NULL;
    if (!failed) {
        result = (*env)->NewByteArray(env, (jsize) ob.pos);
        if (result && ob.pos) (*env)->SetByteArrayRegion(env, result, 0, (jsize) ob.pos, (const jbyte*) out);
    }
    free(out);
    return result;
}
