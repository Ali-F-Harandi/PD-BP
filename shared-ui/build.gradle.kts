import java.nio.file.Files
import java.nio.file.LinkOption
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest

// Portable companion screens, settings, controls and co-op, with Android and iOS hosts.
plugins {
    kotlin("multiplatform")
    id("com.android.library")
    kotlin("plugin.compose")
}

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    // The iPad app (iosApp/) links the screens as one static framework, PokeDaisyUI: its Swift side calls
    // `PokeDaisyHost.shared` (src/iosMain: the iOS hosts and the companion's view controller).
    val angleRoot = project(":shared").layout.buildDirectory.dir("pkcore/angle").get().asFile
    listOf(iosArm64() to "ios-arm64", iosSimulatorArm64() to "ios-arm64_x86_64-simulator").forEach { (target, angleSlice) ->
        val eglDir = angleRoot.resolve("libEGL.xcframework/$angleSlice").path
        val glesDir = angleRoot.resolve("libGLESv2.xcframework/$angleSlice").path
        target.binaries.framework {
            baseName = "PokeDaisyUI"
            isStatic = true
        }
        target.binaries.all {
            linkerOpts("-F", eglDir, "-F", glesDir, "-framework", "libEGL", "-framework", "libGLESv2")
            if (angleSlice != "ios-arm64") {
                linkerOpts("-rpath", eglDir, "-rpath", glesDir)
            }
        }
    }

    sourceSets {
        commonTest { dependencies {
            implementation(kotlin("test"))
            implementation("io.ktor:ktor-client-mock:3.6.1")
        } }
        androidMain { dependencies { implementation("io.ktor:ktor-client-android:3.6.1") } }
        iosMain { dependencies { implementation("io.ktor:ktor-client-darwin:3.6.1") } }
        commonMain {
            dependencies {
                api(project(":shared"))
                // Compose Multiplatform 1.7.x, as shared/ (Compose 1.7 on Android, the app's BOM picks the exact version).
                api("org.jetbrains.compose.foundation:foundation:1.7.3")
                api("org.jetbrains.compose.material3:material3:1.7.3")
                implementation("org.jetbrains.compose.material:material-icons-core:1.7.3")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
                implementation("io.ktor:ktor-client-core:3.6.1")
                implementation("org.jetbrains.kotlinx:atomicfu:0.23.1")
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")
            }
        }
    }
}

android {
    namespace = "com.pokedaisy.sharedui"
    compileSdk = 34
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Native shader tests use the exact bundled GLSL assets, without copying their algorithms into fixtures.
tasks.withType<KotlinNativeSimulatorTest>().configureEach {
    val shaders = rootDir.resolve("app/src/main/assets/shaders").path
    val angleSim = project(":shared").layout.buildDirectory.dir("pkcore/angle").get().asFile
    inputs.dir(rootDir.resolve("app/src/main/assets/shaders"))
    doFirst {
        val frameworksDir = executable.parentFile.resolve("Frameworks")
        frameworksDir.mkdirs()
        for (name in listOf("libEGL", "libGLESv2")) {
            val link = frameworksDir.resolve("$name.framework").toPath()
            val target = angleSim.resolve("$name.xcframework/ios-arm64_x86_64-simulator/$name.framework").toPath()
            if (!Files.exists(link, LinkOption.NOFOLLOW_LINKS)) {
                Files.createSymbolicLink(link, target)
            }
        }
    }
    environment("PK_SHADER_DIR", shaders)
    environment("SIMCTL_CHILD_PK_SHADER_DIR", shaders)
    // The player's own Game Boy carts and saves (RED.gb + RED.sav, ...), for IosGameBoySaveTest; without it, that part doesn't run.
    System.getenv("PK_GB_DIR")?.takeIf { it.isNotBlank() }?.let { environment("SIMCTL_CHILD_PK_GB_DIR", it) }
}
