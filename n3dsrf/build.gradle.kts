// The second 3DS core: Azahar RF (third_party/azahar-rf, an Adreno-only fork of Azahar) under the same front end as
// the n3ds module (n3ds/src/main/cpp/pk_n3ds_jni.cpp, built with PK_N3DS_RF), packed as libpk_n3ds_rf.so. Its own
// module because two Azahar trees can't share one CMake project (docs/plans/azahar-rf-core.md). Included by
// settings.gradle.kts with the n3ds flag and `pokedaisy.n3dsRf` (on by default).
plugins {
    id("com.android.library")
}

android {
    namespace = "com.pokedaisy.n3dsrf"
    compileSdk = 34
    ndkVersion = "28.2.13676358"

    defaultConfig {
        minSdk = 29
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DANDROID_STL=c++_shared",
                    "-DANDROID_ARM_NEON=true",
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                    // Measuring on a device (pk_n3ds_profile.h); never in a release.
                    "-DPK_N3DS_PROFILE=" + if (providers.gradleProperty("pokedaisy.n3dsProfile").orNull == "true") "ON" else "OFF",
                )
                targets += "pk_n3ds_rf"
            }
        }
    }

    buildTypes {
        debug { externalNativeBuild { cmake { arguments += "-DCMAKE_BUILD_TYPE=Release" } } }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }
}
