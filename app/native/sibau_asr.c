// JNI bridge between app.sibau.engine.TinyAsr and the tinyasr C API.
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "tinyasr.h"

#define FN(name) Java_app_sibau_engine_TinyAsrNative_##name

static jlong fail(JNIEnv *env, const char *msg) {
    (*env)->ThrowNew(env, (*env)->FindClass(env, "java/lang/RuntimeException"), msg);
    return 0;
}

JNIEXPORT jlong JNICALL FN(load)(JNIEnv *env, jobject self, jbyteArray asr, jbyteArray vad, jint threads) {
    char err[512] = "could not load the speech model";
    jbyte *a = (*env)->GetByteArrayElements(env, asr, NULL);
    jbyte *v = (*env)->GetByteArrayElements(env, vad, NULL);
    tinyasr_models *m = NULL;
    if (a && v)
        m = tinyasr_load((const uint8_t *)a, (size_t)(*env)->GetArrayLength(env, asr),
                         (const uint8_t *)v, (size_t)(*env)->GetArrayLength(env, vad), err, sizeof err);
    if (a) (*env)->ReleaseByteArrayElements(env, asr, a, JNI_ABORT);
    if (v) (*env)->ReleaseByteArrayElements(env, vad, v, JNI_ABORT);
    if (!m) return fail(env, err);
    tinyasr_set_threads(m, (uint32_t)threads);
    return (jlong)(intptr_t)m;
}

// Returns UTF-8 bytes: the library's JSON arrays of words, one after another.
JNIEXPORT jbyteArray JNICALL FN(transcribe)(JNIEnv *env, jobject self, jlong handle, jfloatArray pcm, jstring lang) {
    char err[512] = "recognition failed";
    const char *code = (*env)->GetStringUTFChars(env, lang, NULL);
    tinyasr_file *f = tinyasr_file_new((const tinyasr_models *)(intptr_t)handle, code, 0, err, sizeof err);
    (*env)->ReleaseStringUTFChars(env, lang, code);
    if (!f) { fail(env, err); return NULL; }

    jfloat *p = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (p) {
        tinyasr_file_push(f, p, (size_t)(*env)->GetArrayLength(env, pcm));
        (*env)->ReleaseFloatArrayElements(env, pcm, p, JNI_ABORT);
    }
    tinyasr_file_finish(f);

    char *out = NULL;
    size_t len = 0;
    const char *json;
    while ((json = tinyasr_file_next(f)) != NULL) {
        size_t n = strlen(json);
        char *bigger = realloc(out, len + n + 1);
        if (!bigger) break;
        out = bigger;
        memcpy(out + len, json, n);
        len += n;
        out[len++] = '\n';
    }
    tinyasr_file_free(f);

    jbyteArray result = (*env)->NewByteArray(env, (jsize)len);
    if (result && len) (*env)->SetByteArrayRegion(env, result, 0, (jsize)len, (const jbyte *)out);
    free(out);
    return result;
}

JNIEXPORT void JNICALL FN(free)(JNIEnv *env, jobject self, jlong handle) {
    tinyasr_free((tinyasr_models *)(intptr_t)handle);
}
