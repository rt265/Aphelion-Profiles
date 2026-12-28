#include <jni.h>
#include <sys/system_properties.h>

JNIEXPORT jstring JNICALL
Java_com_rt265_aphelionprofiles_GameDetect_nativeGet(JNIEnv *env, jclass clazz,
                                                     jstring jkey, jstring jdef)
{
    (void)clazz;
    const char *key = (*env)->GetStringUTFChars(env, jkey, NULL);
    if (key == NULL) {
        return jdef;
    }

    char value[PROP_VALUE_MAX] = {0};
    int len = __system_property_get(key, value);
    (*env)->ReleaseStringUTFChars(env, jkey, key);

    if (len <= 0) {
        return jdef;
    }
    return (*env)->NewStringUTF(env, value);
}
