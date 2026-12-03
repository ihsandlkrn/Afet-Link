#include <jni.h>
#include <string>

extern "C" JNIEXPORT jstring JNICALL
Java_msku_ceng_madlab_testing_security_SecurityUtil_getMeshSecretKey(JNIEnv* env, jclass clazz) {
    // Şifre artık C++ makine kodunun içine gömülü
    std::string secretKey = "AfetLinkMesh2026";
    return env->NewStringUTF(secretKey.c_str());
}