#include <jni.h>

JNIEXPORT void JNICALL
Java_net_kdt_pojavlaunch_utils_JREUtils_initializeHooks(JNIEnv *env, jclass clazz) {
    // Stub for builds without ByteHook: the JVM exit hook is optional.
}
