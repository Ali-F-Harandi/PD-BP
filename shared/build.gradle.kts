import java.nio.file.Files
import java.nio.file.LinkOption
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest

// The multiplatform companion data, translations, and emulator policies. The app links the Android target,
// and the iPad app links the native target. Platform bindings supply the emulator core and the log sink.
plugins {
    kotlin("multiplatform")
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

val sharedJvmFixtures = rootDir.resolve("test-fixtures")

// The emulator core for iOS (pk_api.h: mGBA + the app's portable C), built with Xcode's tools by
// native/build_ios_core.sh into build/pkcore/<slice>/libpkcore.a, reached from iosMain through cinterop (PkApiCore).
// So the iOS compile needs a Mac; the Android build never runs it.
val pkCoreDir = layout.buildDirectory.dir("pkcore")
val buildIosCore by tasks.registering(Exec::class) {
    description = "Builds the emulator core (pk_api.h + melonDS) for the iPhone/iPad and simulator."
    val cpp = rootDir.resolve("shared/src/commonMain/cpp")
    inputs.files(fileTree(cpp) {
        include("pk_*.c", "pk_*.h", "pk_*.cmake", "pk_*.patch", "pk_*.inc", "nds/**/*.cpp", "nds/**/*.h", "nds/**/*.c")
    })
    inputs.files(fileTree(projectDir.resolve("native")))
    inputs.files(
        rootDir.resolve("third_party/patches/melonds-pokedaisy.patch"),
        rootDir.resolve("third_party/patches/melonds-pokedaisy-mmap.patch"),
        rootDir.resolve("third_party/patches/melonds-pokedaisy-metal.patch"),
        rootDir.resolve("third_party/patches/melonds-pokedaisy-jit.patch"),
        rootDir.resolve("third_party/patches/apply_melonds_patch.cmake"),
    )
    inputs.files(fileTree(rootDir.resolve("third_party/melonds")) {
        include(
            "CMakeLists.txt",
            "cmake/**",
            "src/**/*.cpp",
            "src/**/*.c",
            "src/**/*.h",
            "src/**/*.hpp",
            "src/**/*.in",
            "src/**/CMakeLists.txt",
        )
    })
    outputs.dir(pkCoreDir)
    commandLine(projectDir.resolve("native/build_ios_core.sh").path, pkCoreDir.get().asFile.path)
}

// linux/make_diagnostic.py's two test ROMs (no commercial content) for the iOS core's test (PkApiCoreTest).
val diagnosticDir = layout.buildDirectory.dir("diagnostic")
val diagnosticRoms by tasks.registering(Exec::class) {
    val script = rootDir.resolve("linux/make_diagnostic.py")
    inputs.file(script)
    outputs.dir(diagnosticDir)
    doFirst { diagnosticDir.get().asFile.mkdirs() }
    workingDir(diagnosticDir)
    commandLine("python3", script.path)
}

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    listOf(iosArm64() to "ios-arm64", iosSimulatorArm64() to "ios-arm64-simulator").forEach { (target, slice) ->
        target.compilations.getByName("main").cinterops.create("pkapi") {
            definitionFile.set(project.file("src/nativeInterop/cinterop/pkapi.def"))
            includeDirs(
                rootDir.resolve("shared/src/commonMain/cpp"),
                rootDir.resolve("shared/src/commonMain/cpp/nds"),
            )
            extraOpts("-libraryPath", pkCoreDir.get().dir(slice).asFile.path)
        }
        val angleSlice = if (slice == "ios-arm64") "ios-arm64" else "ios-arm64_x86_64-simulator"
        val angleRoot = pkCoreDir.get().dir("angle").asFile
        val eglDir = angleRoot.resolve("libEGL.xcframework/$angleSlice").path
        val glesDir = angleRoot.resolve("libGLESv2.xcframework/$angleSlice").path
        target.binaries.all {
            linkerOpts("-F", eglDir, "-F", glesDir, "-framework", "libEGL", "-framework", "libGLESv2")
            if (slice != "ios-arm64") {
                linkerOpts("-rpath", eglDir, "-rpath", glesDir)
            }
        }
    }

    sourceSets {
        commonMain {
            dependencies {
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
                implementation("org.jetbrains.kotlinx:atomicfu:0.23.1")
                api("org.jetbrains.kotlinx:kotlinx-datetime:0.7.1")
                // okio's Path / FileHandle / BufferedSource appear in the data code's functions.
                api("com.squareup.okio:okio:3.18.2")
                // L10n.language and PlayerLook's state are Compose state; L10n reads the device's Locale.
                // Compose Multiplatform 1.7.x = Compose 1.7 on Android (the app's BOM picks the exact version).
                api("org.jetbrains.compose.runtime:runtime:1.7.3")
                api("org.jetbrains.compose.ui:ui-text:1.7.3")
            }
        }
        commonTest {
            dependencies { implementation(kotlin("test")) }
        }
        androidUnitTest {
            kotlin.srcDir(sharedJvmFixtures.resolve("kotlin"))
            dependencies {
                implementation("junit:junit:4.13.2")
                // The real org.json (android.jar's is a stub in unit tests).
                implementation("org.json:json:20260814")
            }
        }
    }
}

android {
    namespace = "com.pokedaisy.shared"
    compileSdk = 34
    defaultConfig { minSdk = 26 }
    sourceSets["test"].resources.srcDir(sharedJvmFixtures.resolve("resources"))
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

tasks.withType<Test> {
    // The tests were written to run from app/ (fixture paths, build/ outputs, ../build), as before the split.
    workingDir = rootDir.resolve("app")
    // One fresh JVM per test class: NativeReader's bag cache is process-global (see app/build.gradle.kts).
    forkEvery = 1
    System.getenv("POKEDAISY_ROM_DIR")?.takeIf { it.isNotBlank() }?.let { systemProperty("romDir", it) }
    // dev's CI: no player's files at all. Some tests look in ~/Downloads by name, which macOS can block for good.
    if (System.getenv("POKEDAISY_NO_ROMS") == "1") {
        systemProperty("romDir", "${layout.buildDirectory.get().asFile}/no-roms")
        systemProperty("user.home", "${layout.buildDirectory.get().asFile}/no-roms")
    }
    // `make test-quick` (-Pquick): BestEffortTest scans 26 whole ROMs; the forks run side by side.
    if (project.hasProperty("quick")) {
        val named = gradle.startParameter.taskRequests.any { r -> r.args.any { it.startsWith("--tests") } }   // asked by name: it runs
        if (!named) filter { excludeTestsMatching("*BestEffortTest") }
        maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
        // Whole quick runs share a JVM between classes ([scripts/quick_suite.py] tries a failed class again in its own);
        // CI and full runs keep one each. -PskipTests: the slow classes whose code hasn't changed since they passed.
        if (System.getenv("CI") == null && !project.hasProperty("oneJvmPerClass")) { forkEvery = 0; maxHeapSize = "1g" }
        (project.findProperty("skipTests") as String?)?.split(",")?.filter { it.isNotBlank() }?.let { skip ->
            filter { skip.forEach { excludeTestsMatching(it) } }
        }
    }
}

// The cinterop step embeds the library: rerun it when the library changes.
tasks.matching { it.name.startsWith("cinteropPkapi") }.configureEach {
    dependsOn(buildIosCore)
    inputs.dir(pkCoreDir)
}

tasks.withType<KotlinNativeSimulatorTest>().configureEach {
    dependsOn(diagnosticRoms)
    val dir = diagnosticDir.get().asFile.path
    val angleSim = pkCoreDir.get().dir("angle").asFile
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
    // The simulator passes a SIMCTL_CHILD_ variable on to the test without its prefix.
    environment("SIMCTL_CHILD_PK_DIAGNOSTIC_DIR", dir)
    environment("PK_DIAGNOSTIC_DIR", dir)
}

// -PcomposeReports: the Compose compiler's stability report (build/compose-reports/*-classes.txt).
if (project.hasProperty("composeReports")) {
    composeCompiler { reportsDestination = layout.buildDirectory.dir("compose-reports") }
}
