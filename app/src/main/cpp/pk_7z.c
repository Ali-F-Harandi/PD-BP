/*
 * 7z archives read with the LZMA SDK's own decoder (public domain, the copy in mGBA's tree), for X / Y Legacy's
 * patch sets: their romfs.7z wants a 384 MB LZMA2 dictionary, more than an app's Java heap holds on most phones
 * (Discord, 2026-12-05: "This patch is too big to apply on this device" on an Odin 3). Here the folder is unpacked
 * into native memory, where the dictionary is the output buffer itself.
 */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "7z.h"
#include <stdint.h>
#include "7zCrc.h"
#include "7zFile.h"

typedef struct {
	CFileInStream file;
	CLookToRead2 look;
	CSzArEx db;
	UInt32 blockIndex;
	Byte *out;
	size_t outSize;
} Pk7z;

static void *pk7z_alloc(ISzAllocPtr p, size_t size) { (void) p; return size ? malloc(size) : NULL; }
static void pk7z_free(ISzAllocPtr p, void *address) { (void) p; free(address); }
static const ISzAlloc kAlloc = { pk7z_alloc, pk7z_free };
#define LOOK_BUF (1 << 16)

/* The archive at [path] opened, or NULL; [error] gets the SDK's SRes (SZ_ERROR_MEM = 2 for memory). */
Pk7z *pk7z_open(const char *path, int *error) {
	static int crcReady;
	if (!crcReady) { CrcGenerateTable(); crcReady = 1; }
	*error = SZ_ERROR_MEM;
	Pk7z *z = calloc(1, sizeof(Pk7z));
	if (!z) return NULL;
	if (InFile_Open(&z->file.file, path) != 0) { free(z); *error = SZ_ERROR_READ; return NULL; }
	FileInStream_CreateVTable(&z->file);
	LookToRead2_CreateVTable(&z->look, False);
	z->look.buf = malloc(LOOK_BUF);
	if (!z->look.buf) { File_Close(&z->file.file); free(z); return NULL; }
	z->look.bufSize = LOOK_BUF;
	z->look.realStream = &z->file.vt;
	LookToRead2_Init(&z->look);
	SzArEx_Init(&z->db);
	z->blockIndex = 0xFFFFFFFF;
	SRes res = SzArEx_Open(&z->db, &z->look.vt, &kAlloc, &kAlloc);
	if (res != SZ_OK) {
		SzArEx_Free(&z->db, &kAlloc);
		free(z->look.buf);
		File_Close(&z->file.file);
		free(z);
		*error = res;
		return NULL;
	}
	*error = SZ_OK;
	return z;
}

int pk7z_count(const Pk7z *z) { return (int) z->db.NumFiles; }

int pk7z_is_dir(const Pk7z *z, int i) { return SzArEx_IsDir(&z->db, i) ? 1 : 0; }

/* Entry [i]'s name as UTF-16 (malloc'd, the caller frees it), its length in [length]; NULL without memory. */
UInt16 *pk7z_name(const Pk7z *z, int i, size_t *length) {
	size_t n = SzArEx_GetFileNameUtf16(&z->db, i, NULL);
	UInt16 *name = malloc(n * sizeof(UInt16));
	if (!name) return NULL;
	SzArEx_GetFileNameUtf16(&z->db, i, name);
	*length = n ? n - 1 : 0;
	return name;
}

/*
 * Entry [i] written to [outPath]. 0, an SRes (SZ_ERROR_MEM = 2: the folder didn't fit in memory) or -1 when the file
 * couldn't be written. The folder unpacked last is kept, so entries in archive order unpack each folder once.
 */
int pk7z_extract(Pk7z *z, int i, const char *outPath) {
	size_t offset = 0, size = 0;
	SRes res = SzArEx_Extract(&z->db, &z->look.vt, i, &z->blockIndex, &z->out, &z->outSize, &offset, &size,
		&kAlloc, &kAlloc);
	if (res != SZ_OK) return res;
	FILE *f = fopen(outPath, "wb");
	if (!f) return -1;
	int ok = fwrite(z->out + offset, 1, size, f) == size;
	ok = fclose(f) == 0 && ok;
	return ok ? 0 : -1;
}

void pk7z_close(Pk7z *z) {
	if (!z) return;
	free(z->out);
	SzArEx_Free(&z->db, &kAlloc);
	free(z->look.buf);
	File_Close(&z->file.file);
	free(z);
}

#ifndef PK7Z_NO_JNI
#include <jni.h>

JNIEXPORT jlongArray JNICALL Java_com_pokedaisy_app_MgbaCore_pk7zOpen(JNIEnv *env, jobject self, jstring path) {
	(void) self;
	const char *p = (*env)->GetStringUTFChars(env, path, NULL);
	if (!p) return NULL;
	int error = 0;
	Pk7z *z = pk7z_open(p, &error);
	(*env)->ReleaseStringUTFChars(env, path, p);
	jlongArray out = (*env)->NewLongArray(env, 2);
	if (!out) { pk7z_close(z); return NULL; }
	jlong values[2] = { (jlong) (intptr_t) z, error };
	(*env)->SetLongArrayRegion(env, out, 0, 2, values);
	return out;
}

JNIEXPORT jint JNICALL Java_com_pokedaisy_app_MgbaCore_pk7zCount(JNIEnv *env, jobject self, jlong handle) {
	(void) env; (void) self;
	return pk7z_count((Pk7z *) (intptr_t) handle);
}

JNIEXPORT jboolean JNICALL Java_com_pokedaisy_app_MgbaCore_pk7zIsDir(JNIEnv *env, jobject self, jlong handle, jint i) {
	(void) env; (void) self;
	return pk7z_is_dir((Pk7z *) (intptr_t) handle, i) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL Java_com_pokedaisy_app_MgbaCore_pk7zName(JNIEnv *env, jobject self, jlong handle, jint i) {
	(void) self;
	size_t length = 0;
	UInt16 *name = pk7z_name((Pk7z *) (intptr_t) handle, i, &length);
	if (!name) return NULL;
	jstring out = (*env)->NewString(env, (const jchar *) name, (jsize) length);
	free(name);
	return out;
}

JNIEXPORT jint JNICALL Java_com_pokedaisy_app_MgbaCore_pk7zExtract(JNIEnv *env, jobject self, jlong handle, jint i, jstring outPath) {
	(void) self;
	const char *p = (*env)->GetStringUTFChars(env, outPath, NULL);
	if (!p) return SZ_ERROR_MEM;
	int res = pk7z_extract((Pk7z *) (intptr_t) handle, i, p);
	(*env)->ReleaseStringUTFChars(env, outPath, p);
	return res;
}

JNIEXPORT void JNICALL Java_com_pokedaisy_app_MgbaCore_pk7zClose(JNIEnv *env, jobject self, jlong handle) {
	(void) env; (void) self;
	pk7z_close((Pk7z *) (intptr_t) handle);
}
#endif
