// Full GPU clocks on Adreno (GpuClocks.kt): the KGSL driver's power control turned off, as Android emulators do it
// (libadrenotools' adrenotools_set_turbo), for a DS game whose GPU path waits on the GPU every frame
// (pk_nds_gpu_waits). Without it the governor keeps the GPU at its lowest clock there, since a GPU that's waited on never
// looks busy.
//
// The driver keeps the setting for the whole device after the file is closed, even after this process ends, and with
// it the GPU never sleeps: the engine turns it off whenever the game stops waiting, stops or sleeps, and GpuClocks
// clears one a crash left on at the next start. Elsewhere (Mali, PowerVR, an emulator) there's no /dev/kgsl-3d0 and
// nothing happens.
#include <errno.h>
#include <fcntl.h>
#include <jni.h>
#include <stdint.h>
#include <string.h>
#include <sys/ioctl.h>
#include <unistd.h>
#include <android/log.h>

struct pk_kgsl_property {
    unsigned int type;
    void* value;
    size_t sizebytes;
};
#define PK_KGSL_IOC_TYPE 0x09
#define PK_IOCTL_KGSL_SETPROPERTY _IOW(PK_KGSL_IOC_TYPE, 0x32, struct pk_kgsl_property)
#define PK_KGSL_PROP_PWRCTRL 0xE

// True when the driver took it. Any thread.
JNIEXPORT jboolean JNICALL
Java_com_pokedaisy_app_GpuClocks_pkGpuFullClocks(JNIEnv* env, jobject thiz, jboolean on) {
    (void) env;
    (void) thiz;
    int fd = open("/dev/kgsl-3d0", O_RDWR | O_CLOEXEC);
    if (fd < 0) return JNI_FALSE;
    uint32_t powerControl = on ? 0 : 1;
    struct pk_kgsl_property prop = { PK_KGSL_PROP_PWRCTRL, &powerControl, sizeof powerControl };
    int r = ioctl(fd, PK_IOCTL_KGSL_SETPROPERTY, &prop);
    int err = errno;
    close(fd);
    if (r != 0) {
        __android_log_print(ANDROID_LOG_INFO, "pokedaisy", "gpu clocks %s: %s", on ? "full" : "normal", strerror(err));
        return JNI_FALSE;
    }
    return JNI_TRUE;
}
