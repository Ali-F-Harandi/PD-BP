import com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream
import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Files

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("app.cash.paparazzi")
}

// Crash reports (Firebase Crashlytics, opt-in - CrashReports.kt): only with the project's
// app/google-services.json, which stays out of this public repo (gitignored; the release
// workflow writes it from a secret). Without it the app builds the same, reports off.
val crashlytics = file("google-services.json").isFile
if (crashlytics) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
    // The dev build's package id (com.pokedaisy.app.dev) has no client in google-services.json, which fails its task.
    tasks.configureEach { if (name == "processDevGoogleServices") enabled = false }
}

// Release signing comes from an untracked keystore.properties (storeFile, storePassword,
// keyAlias, keyPassword) - the key itself lives outside this public repo. Without it,
// release builds come out unsigned. Every GitHub release must be signed with the same
// key, or the in-app updater's APK won't install over the previous one.
val keystoreProps = rootProject.file("keystore.properties").takeIf { it.isFile }?.let { f ->
    Properties().apply { f.inputStream().use(::load) }
}

// A password left out of keystore.properties comes from the macOS Keychain instead, so it needn't sit
// in a plain file: `security add-generic-password -a pokedaisy -s pokedaisy-<storePassword|keyPassword> -w`.
fun signingSecret(name: String): String? =
    keystoreProps?.getProperty(name)?.takeIf { it.isNotBlank() } ?: runCatching {
        val p = ProcessBuilder("security", "find-generic-password", "-a", "pokedaisy", "-s", "pokedaisy-$name", "-w")
            .redirectErrorStream(false).start()
        p.inputStream.bufferedReader().readText().trim().takeIf { p.waitFor() == 0 && it.isNotEmpty() }
    }.getOrNull()

// Values a build takes from outside this public repo: the untracked local.properties, else the
// environment (the release workflow's secrets), escaped for a BuildConfig string; empty without either.
// - ScreenScraper's developer credentials (ScreenScraperClient: every API call carries the app's own
//   as well as the player's account): screenscraper.devId / screenscraper.devPassword, or
//   SCREENSCRAPER_DEV_ID / SCREENSCRAPER_DEV_PASSWORD. Without them a build still sends the player's
//   account alone, and the sign-in says what the server answered.
// - The co-op relay: coop.relayUrl, or COOP_RELAY_URL. Without it co-op is LAN and BY IP only.
val localProps = rootProject.file("local.properties").takeIf { it.isFile }?.let { f ->
    Properties().apply { f.inputStream().use(::load) }
}
fun buildSecret(prop: String, env: String): String =
    (localProps?.getProperty(prop) ?: System.getenv(env)).orEmpty()
        .replace("\\", "\\\\").replace("\"", "\\\"")

// Features merged but off until asked for (FeatureFlags.kt): `-Ppokedaisy.<name>=true` on the command line, or the same
// key in local.properties. A marker file on the device turns them on for an APK already installed.
fun featureFlag(name: String, default: Boolean = false): Boolean =
    (findProperty("pokedaisy.$name") ?: localProps?.getProperty("pokedaisy.$name"))?.toString()?.trim()?.toBoolean() ?: default

/**
 * The second 3DS core's feature: the module is in this build when both flags are on (settings.gradle.kts), or,
 * [PD-BP] with `-Ppokedaisy.n3dsPack=true`, the games stay on without the module: both cores download on first use
 * from the official release's packs (the committed assets/native-packs/n3ds.properties and n3ds-rf.properties).
 */
val n3dsRfBuilt = (featureFlag("n3ds", default = true) || featureFlag("n3dsPack")) && featureFlag("n3dsRf", default = true)
/** The n3dsrf module is only in the build on the two flags, the same condition settings.gradle.kts includes it on. */
val n3dsRfModuleBuilt = featureFlag("n3ds", default = true) && featureFlag("n3dsRf", default = true)

// The ABIs every native library is built for: arm64 always, x86_64 too for the emulator
// (`-Ppokedaisy.x86_64=true`), 32-bit ARM for a device running a 32-bit Android (`-Ppokedaisy.armv7=true`).
val nativeAbis = listOf("arm64-v8a") +
    (if (featureFlag("x86_64")) listOf("x86_64") else emptyList()) +
    (if (featureFlag("armv7")) listOf("armeabi-v7a") else emptyList())

android {
    namespace = "com.pokedaisy.app"
    compileSdk = 34
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.pokedaisy.app"
        minSdk = 26
        targetSdk = 34
        // Bump both for every GitHub release: the updater compares versionName
        // against the release tag (v<versionName>), Android needs versionCode to grow.
        versionCode = 52
        versionName = "1.7.3-beta.2-bp1"
        // Whether this build can send crash reports at all (CrashReports.available).
        buildConfigField("boolean", "CRASHLYTICS", crashlytics.toString())
        buildConfigField("String", "SCREENSCRAPER_DEV_ID", "\"${buildSecret("screenscraper.devId", "SCREENSCRAPER_DEV_ID")}\"")
        buildConfigField("String", "SCREENSCRAPER_DEV_PASSWORD", "\"${buildSecret("screenscraper.devPassword", "SCREENSCRAPER_DEV_PASSWORD")}\"")
        // The co-op relay this build starts on (empty = no relay: LAN and BY IP only); Settings can override it.
        buildConfigField("String", "COOP_RELAY_URL", "\"${buildSecret("coop.relayUrl", "COOP_RELAY_URL")}\"")
        // ScreenScraper (game media, its setup step and the update's popup): on for 1.7.0 (FeatureFlags.screenScraper); its
        // calls need the developer login from build secrets (screenscraper.devId / devPassword).
        buildConfigField("boolean", "FEATURE_SCREENSCRAPER", featureFlag("screenScraper", default = true).toString())
        // 1.7.0's batches (FeatureFlags, companion.FlaggedFeatures): on for 1.7.0 (2026-11-29, the user's call).
        // -Ppokedaisy.<name>=false still builds without one.
        buildConfigField("boolean", "FEATURE_SETTINGS_PLUS", featureFlag("settingsPlus", default = true).toString())
        buildConfigField("boolean", "FEATURE_MODERN_LOOK", featureFlag("modernLook", default = true).toString())
        buildConfigField("boolean", "FEATURE_GAME_SETTINGS", featureFlag("gameSettings", default = true).toString())
        buildConfigField("boolean", "FEATURE_HOME_TAB", featureFlag("homeTab", default = true).toString())
        buildConfigField("boolean", "FEATURE_SHINY_HUNT", featureFlag("shinyHunt", default = true).toString())
        buildConfigField("boolean", "FEATURE_SPOILER_FREE", featureFlag("spoilerFree", default = true).toString())
        // The MISSIONS tab (FeatureFlags.missions): on for 1.7.0.
        buildConfigField("boolean", "FEATURE_MISSIONS", featureFlag("missions", default = true).toString())
        // Game kits (docs/plans/game-kits.md): files that teach the app a game, on for 1.7.0 (FeatureFlags.gameKits).
        buildConfigField("boolean", "FEATURE_GAME_KITS", featureFlag("gameKits", default = true).toString())
        // RAOfflineProxy (achievements/RaOfflineProxy.kt): achievements through its local proxy, on for players since it was
        // tried on the Thor (FeatureFlags.raProxy); -Ppokedaisy.raProxy=false builds without it.
        buildConfigField("boolean", "FEATURE_RA_PROXY", featureFlag("raProxy", default = true).toString())
        // The VAULT (Pokémon kept outside every game, VaultActivity): on since 1.7.3 (FeatureFlags.vault);
        // -Ppokedaisy.vault=false builds without it.
        buildConfigField("boolean", "FEATURE_VAULT", featureFlag("vault", default = true).toString())
        // CO-OP (the connection to a paired partner): off until the feature ships (FeatureFlags.coop).
        buildConfigField("boolean", "FEATURE_COOP", featureFlag("coop").toString())
        // GAME FONT and READ ALOUD (docs/plans/accessibility.md): off (FeatureFlags.accessibility).
        buildConfigField("boolean", "FEATURE_ACCESSIBILITY", featureFlag("accessibility").toString())
        // PC fan games (the mkxp-z core, PcGameActivity): off, not in 1.7.0 beta 2 after all (the user's call, 2026-12-01;
        // FeatureFlags.pcGames, `-Ppokedaisy.pcGames=true` / marker `pc-games` turns them on).
        buildConfigField("boolean", "FEATURE_PC_GAMES", featureFlag("pcGames").toString())
        // CLOUD SYNC (saves in Firebase, invite only): off until it ships (FeatureFlags.cloudSync; `-Ppokedaisy.cloudSync=true`). Its
        // Firebase values come from local.properties / the release's secrets, never this repo; with no API key there's no
        // cloud at all (CloudConfig.enabled), so forks and PR builds stay off the project's quota.
        buildConfigField("boolean", "FEATURE_CLOUDSYNC", featureFlag("cloudSync").toString())
        buildConfigField("String", "FIREBASE_API_KEY", "\"${buildSecret("firebase.apiKey", "FIREBASE_API_KEY")}\"")
        buildConfigField("String", "FIREBASE_PROJECT", "\"${buildSecret("firebase.project", "FIREBASE_PROJECT").ifEmpty { "pokedaisy" }}\"")
        buildConfigField("String", "FIREBASE_BUCKET", "\"${buildSecret("firebase.bucket", "FIREBASE_BUCKET")}\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"${buildSecret("google.webClientId", "GOOGLE_WEB_CLIENT_ID")}\"")
        // Mystery Dungeon games (FeatureFlags.mysteryDungeon): on for 1.7.0.
        buildConfigField("boolean", "FEATURE_MYSTERY_DUNGEON", featureFlag("mysteryDungeon", default = true).toString())
        // ROM hacks' saves in the save editor, its trades and the cloud: on for 1.7.0 (FeatureFlags.saveEditorHacks).
        buildConfigField("boolean", "FEATURE_SAVE_EDITOR_HACKS", featureFlag("saveEditorHacks", default = true).toString())
        // Game Boy and Game Boy Color saves in the save editor and its trades (FeatureFlags.gbSaves).
        buildConfigField("boolean", "FEATURE_GB_SAVES", featureFlag("gbSaves", default = true).toString())
        // 3DS games (Azahar, the n3ds module): on since 1.7.0, Android only; `-Ppokedaisy.n3ds=false` builds without the
        // module (settings.gradle.kts) and the games (FeatureFlags.n3ds). [PD-BP] `-Ppokedaisy.n3dsPack=true` keeps the
        // games on without the module: the core downloads on first use from the official release's pack (its name, size
        // and SHA-256 in the committed assets/native-packs/n3ds.properties), so a build never needs Azahar's tree.
        buildConfigField("boolean", "FEATURE_N3DS",
            (featureFlag("n3ds", default = true) || featureFlag("n3dsPack")).toString())
        // The second 3DS core (Azahar RF, the n3dsrf module, 1.7.2): with n3ds, unless `-Ppokedaisy.n3dsRf=false`.
        // [PD-BP] n3dsPack keeps it on without the module the same way (the committed n3ds-rf.properties).
        buildConfigField("boolean", "FEATURE_N3DS_RF", n3dsRfBuilt.toString())
        // Wii games (Dolphin, the wii module): only built in with the flag (settings.gradle.kts), off until they ship
        // (FeatureFlags.wii).
        buildConfigField("boolean", "FEATURE_WII", featureFlag("wii").toString())
        // Blocked games (BlockedGames) play with everything, tagged BLOCKED: debug builds always, else only with this.
        buildConfigField("boolean", "FEATURE_ALLOW_BLOCKED", featureFlag("allowBlocked").toString())
        // ...and `allowBlocked=false` keeps them blocked in a debug build too (to see it as a release does).
        buildConfigField("boolean", "FEATURE_KEEP_BLOCKED",
            ((findProperty("pokedaisy.allowBlocked") ?: localProps?.getProperty("pokedaisy.allowBlocked"))?.toString()?.trim() == "false").toString())

        ndk {
            // Thor is arm64; armeabi-v7a (a 32-bit Android) only with the armv7 flag above.
            abiFilters += nativeAbis
        }
        externalNativeBuild {
            cmake {
                // mGBA core is C-only, but keep a real STL around in case a
                // transitive piece needs it; it's cheap.
                arguments += "-DANDROID_STL=c++_shared"
                cFlags += "-O2"
                // melonDS (the DS core) is C++: unoptimised, a DS game runs far below full speed even in debug builds.
                cppFlags += "-O2"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    androidResources {
        // Stored, so the fonts are mapped straight from the APK instead of
        // inflated into memory each time one loads (PixelTypeface.kt).
        noCompress += "ttf"
    }

    signingConfigs {
        if (keystoreProps != null) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = signingSecret("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = signingSecret("keyPassword")
            }
        }
    }

    buildTypes {
        // The release build's code (not debuggable, so ART compiles it and installs the libraries' baseline profiles)
        // under the debug key, so it installs over a debug build: for timing a device (`assembleBenchmark`).
        create("benchmark") {
            initWith(getByName("debug"))
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
        // A debug build that installs beside the release app (`make install-dev`): its own package id, so its own
        // data under Android/data/<id>/, named "PokeDaisy Dev" with an orange icon (src/dev/res). No crash reports:
        // google-services.json has no client for its id.
        create("dev") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".dev"
            buildConfigField("boolean", "CRASHLYTICS", "false")
            matchingFallbacks += listOf("debug")
        }
        release {
            isMinifyEnabled = false
            if (keystoreProps != null) signingConfig = signingConfigs.getByName("release")
            // libpokedaisy's symbols, so native crashes (mGBA, the JNI bridge) read as
            // functions, not addresses: `make release` runs uploadCrashlyticsSymbolFileRelease.
            if (crashlytics) (this as ExtensionAware).extensions.configure<CrashlyticsExtension> {
                nativeSymbolUploadEnabled = true
                mappingFileUploadEnabled = false
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The dev build is a debug build: the debug overlay (exported PokeDaisyActivity, local co-op relay) plus its own name / icon.
    sourceSets["dev"].manifest.srcFile("src/debug/AndroidManifest.xml")
    sourceSets["dev"].res.srcDirs("src/debug/res", "src/dev/res")
    sourceSets["main"].java.srcDirs("src/main/kotlin")
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/licenses"))
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/pcPreloads"))
    sourceSets["test"].java.srcDirs("src/test/kotlin", "../test-fixtures/kotlin")
    // The co-op relay is a private repo: src/relayTest runs the app's link through the real one where a checkout is found
    // (POKEDAISY_RELAY_DIR, or a pokedaisy-relay folder beside this checkout or one above it), and is left out elsewhere.
    val relay = System.getenv("POKEDAISY_RELAY_DIR")?.let(::File)
        ?: generateSequence(rootDir.parentFile) { it.parentFile }.map { File(it, "pokedaisy-relay") }.firstOrNull { it.isDirectory }
    relay?.resolve("src/main/kotlin")?.takeIf { it.isDirectory }?.let { sourceSets["test"].java.srcDirs("src/relayTest/kotlin", it) }
    sourceSets["test"].resources.srcDir("../test-fixtures/resources")

    testOptions {
        unitTests.isIncludeAndroidResources = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// Settings > LICENSES: NOTICE, then the license text of everything the APK carries, as one asset
// (licenses.txt; a line "=== <name>" starts each part).
val licensesAsset by tasks.registering {
    val parts = listOf(
        "PokeDaisy (NOTICE)" to "NOTICE",
        "GNU General Public License v3 (PokeDaisy)" to "LICENSE",
        "mGBA - Mozilla Public License 2.0" to "third_party/mgba/LICENSE",
        "blip_buf (in mGBA) - GNU LGPL 2.1" to "third_party/mgba/src/third-party/blip_buf/license.txt",
        "inih (in mGBA) - BSD" to "third_party/mgba/src/third-party/inih/LICENSE.txt",
        "rcheevos - MIT" to "third_party/rcheevos/LICENSE",
        "melonDS - GNU GPL 3.0" to "third_party/melonds/LICENSE",
        "FatFs (in melonDS)" to "third_party/melonds/src/fatfs/LICENSE.txt",
        "Teakra (in melonDS) - MIT" to "third_party/melonds/src/teakra/LICENSE",
        "xxHash (in melonDS) - BSD 2-Clause" to "third_party/licenses/xxHash-BSD-2-Clause.txt",
        "tiny-AES-c (in melonDS and DSperate) - The Unlicense" to "third_party/melonds/src/tiny-AES-c/unlicense.txt",
        "blip_buf (in melonDS) - GNU LGPL 2.1" to "third_party/melonds/src/blip-buf/license.txt",
        "Dolphin's ARM64 emitter (in melonDS) - GNU GPL 2.0 or later" to "third_party/melonds/src/dolphin/license_dolphin.txt",
        "DSperate - GNU GPL 3.0 or later" to "third_party/dsperate/LICENSE",
        "FreeBIOS (in DSperate) - BSD 2-Clause" to "third_party/dsperate/src/core/bios/LICENSE.freebios",
        "miniz (in DSperate) - MIT" to "third_party/dsperate/src/core/cart/miniz/LICENSE",
        "Noto Sans DSi font table (in DSperate) - SIL Open Font License 1.1" to "third_party/dsperate/src/core/io/dsi_font/LICENSE-NotoSans-OFL-1.1.txt",
        "WenQuanYi Micro Hei DSi font table (in DSperate) - GNU GPL 3.0 or later with font exception" to "third_party/dsperate/src/core/io/dsi_font/LICENSE-WenQuanYi-MicroHei.txt",
        "BananaDS - GNU GPL 3.0 or later" to "third_party/bananads/bananads/LICENSE",
        "melonDS (in BananaDS) - GNU GPL 3.0" to "third_party/melonds-bananads/LICENSE",
        "LCD and Scanlines shaders - MIT" to "third_party/licenses/mGBA-shaders-MIT.txt",
        "xBR, xBRZ and ScaleFX shaders (libretro glsl-shaders) - MIT, xBRZ also GNU GPL 3.0" to "third_party/licenses/libretro-shaders.txt",
        "PixelMplus - M+ FONT LICENSE" to "app/src/main/assets/fonts/LICENSE-PixelMplus.txt",
        "Galmuri (GalmuriKO, GalmuriCYR) - SIL Open Font License 1.1" to "app/src/main/assets/fonts/LICENSE-Galmuri.txt",
        "Fusion Pixel 12px zh-Hans (PixelCJK) - SIL Open Font License 1.1" to "app/src/main/assets/fonts/LICENSE-PixelCJK.txt",
        "Atkinson Hyperlegible - SIL Open Font License 1.1" to "app/src/main/assets/fonts/LICENSE-AtkinsonHyperlegible.txt",
        "Nunito - SIL Open Font License 1.1" to "app/src/main/assets/fonts/LICENSE-Nunito.txt",
        "OpenDyslexic - SIL Open Font License 1.1" to "app/src/main/assets/fonts/LICENSE-OpenDyslexic.txt",
        "PokeAPI data - BSD 3-Clause" to "third_party/licenses/PokeAPI-BSD-3-Clause.txt",
        "AndroidX, Jetpack Compose / Compose Multiplatform, Kotlin, Ktor, kotlinx.atomicfu, kotlinx-datetime, Apache Commons Compress / IO / Codec / Lang, Firebase Crashlytics, ZXing, OkHttp, Okio - Apache License 2.0" to "third_party/licenses/Apache-2.0.txt",
        "Apache Commons - NOTICE" to "third_party/licenses/Apache-Commons-NOTICE.txt",
        "XZ for Java - BSD Zero Clause" to "third_party/licenses/XZ-Java-0BSD.txt",
        "Zstandard (its decoder, compressed 3DS games' headers) - BSD" to "third_party/zstd/LICENSE",
        "Bouncy Castle (co-op) - MIT" to "third_party/licenses/BouncyCastle-MIT.txt",
        "ANGLE (iOS build) - BSD 3-Clause" to "third_party/licenses/ANGLE-BSD-3-Clause.txt",
    ).plus(
        // 3DS games (the n3ds module, on since 1.7.0): Azahar and every external of it libpk_n3ds.so links or includes.
        // [PD-BP] a build with `-Ppokedaisy.n3dsPack=true` and no Azahar tree (the core downloads from the official
        // release's pack instead) reads the same texts, at the pinned submodule commit, from one committed file.
        when {
            rootProject.file("third_party/azahar/license.txt").isFile ->
                listOf(
            "Azahar (3DS games) - GNU GPL 2.0 or later" to "third_party/azahar/license.txt",
            "Boost (in Azahar) - Boost Software License 1.0" to "third_party/azahar/externals/boost/LICENSE_1_0.txt",
            "Crypto++ (in Azahar) - Boost Software License 1.0" to "third_party/azahar/externals/cryptopp/LICENSE",
            "cubeb (in Azahar) - ISC" to "third_party/azahar/externals/cubeb/LICENSE",
            "dynarmic (in Azahar) - 0BSD" to "third_party/azahar/externals/dynarmic/LICENSE.txt",
            "mcl (in Azahar) - MIT" to "third_party/azahar/externals/dynarmic/externals/mcl/LICENSE",
            "oaknut (in Azahar) - MIT" to "third_party/azahar/externals/oaknut/LICENSE",
            "ENet (in Azahar) - MIT" to "third_party/azahar/externals/enet/LICENSE",
            "FAAD2 (in Azahar) - GNU GPL 2.0 or later" to "third_party/azahar/externals/faad2/faad2/COPYING",
            "fmt (in Azahar) - MIT" to "third_party/azahar/externals/fmt/LICENSE",
            "glslang (in Azahar) - BSD 3-Clause and others" to "third_party/azahar/externals/glslang/LICENSE.txt",
            "LibreSSL (in Azahar) - OpenSSL / SSLeay / ISC" to "third_party/azahar/externals/libressl/COPYING",
            "LodePNG (in Azahar) - zlib" to "third_party/azahar/externals/lodepng/lodepng/LICENSE",
            "sirit (in Azahar) - BSD 3-Clause" to "third_party/azahar/externals/sirit/sirit/LICENSE.txt",
            "SoundTouch (in Azahar) - GNU LGPL 2.1" to "third_party/azahar/externals/soundtouch/COPYING.TXT",
            "SPIRV-Tools (in Azahar) - Apache License 2.0" to "third_party/azahar/externals/spirv-tools/LICENSE",
            "SPIRV-Headers (in Azahar) - MIT" to "third_party/azahar/externals/spirv-headers/LICENSE",
            "Teakra (in Azahar) - MIT" to "third_party/azahar/externals/teakra/LICENSE",
            "xxHash (in Azahar) - BSD 2-Clause" to "third_party/azahar/externals/xxHash/LICENSE",
            "Zstandard (in Azahar) - BSD" to "third_party/azahar/externals/zstd/LICENSE",
            "Vulkan Memory Allocator (in Azahar) - MIT" to "third_party/azahar/externals/vma/LICENSE.txt",
            "Vulkan-Headers (in Azahar) - Apache License 2.0 / MIT" to "third_party/azahar/externals/vulkan-headers/LICENSE.md",
            "nihstro (in Azahar) - BSD 3-Clause" to "third_party/azahar/externals/nihstro/license.txt",
            "libyuv (in Azahar) - BSD 3-Clause" to "third_party/azahar/externals/libyuv/LICENSE",
            "libadrenotools (in Azahar) - BSD 2-Clause" to "third_party/azahar/externals/libadrenotools/LICENSE",
            "dds-ktx (in Azahar) - BSD 2-Clause" to "third_party/azahar/externals/dds-ktx/LICENSE",
            "inih (in Azahar) - BSD 3-Clause" to "third_party/azahar/externals/inih/inih/LICENSE.txt",
            "gamemode, JSON for Modern C++, glad (in Azahar)" to "third_party/licenses/Azahar-externals-notes.txt",
            )
            featureFlag("n3dsPack") -> listOf(
                "Azahar (3DS games' downloadable core) and its externals - GNU GPL 2.0 or later and others" to "third_party/licenses/azahar-pack.txt",
            )
            else -> emptyList()
        },
    ).plus(
        // The second 3DS core (n3dsrf/, 1.7.2): Azahar RF and its own dynarmic; its other externals are Azahar's above.
        // [PD-BP] a pack build reads the same texts, at the pinned submodule commit, from one committed file.
        when {
            rootProject.file("third_party/azahar-rf/LICENSE.txt").isFile -> listOf(
                "Azahar RF (the second 3DS core) - GNU GPL 3.0" to "third_party/azahar-rf/LICENSE.txt",
                "dynarmic, Azahar RF's fork - 0BSD" to "third_party/azahar-rf/externals/dynarmic/LICENSE.txt",
            )
            n3dsRfBuilt -> listOf(
                "Azahar RF (the second 3DS core's downloadable core) and its dynarmic - GNU GPL 3.0 and 0BSD" to "third_party/licenses/azahar-rf-pack.txt",
            )
            else -> emptyList()
        },
    ).map { (name, path) -> name to rootProject.file(path) }
    inputs.files(parts.map { it.second })
    val out = layout.buildDirectory.file("generated/licenses/licenses.txt")
    outputs.file(out)
    doLast {
        out.get().asFile.apply { parentFile.mkdirs() }.writeText(
            parts.joinToString("\n\n") { (name, f) -> "=== $name\n\n" + f.readText().trim() } +
                "\n\n=== Pixel Operator - CC0 1.0\n\nJayvee Enaguas dedicated the font to the public domain (CC0 1.0).\n",
        )
    }
}
tasks.named("preBuild") { dependsOn(licensesAsset) }

// PC fan games: our Ruby preloads for the mkxp-z core (the companion's mailbox, Ruby 3.2 shims), shared with the Linux
// host, as assets/pc_preload/*.rb (PcGames.installPreloads puts them where the core reads them).
val pcPreloadsAsset by tasks.registering(Sync::class) {
    from(rootProject.file("linux/pc_games")) { include("*.rb") }
    into(layout.buildDirectory.dir("generated/pcPreloads/pc_preload"))
}
tasks.named("preBuild") { dependsOn(pcPreloadsAsset) }

// 3DS games' core as a download (NativePacks.kt, the user's call for 1.7.0): release and benchmark builds leave
// libpk_n3ds.so (35 MB) out of the APK and carry its name, size and SHA-256 instead (assets/native-packs/
// n3ds.properties); the gzip goes beside the release's files (build/outputs/native-packs/, scripts/ci/android_release.sh
// copies it into dist/) and is fetched through the site's counter, pokedaisy.com/dl/v<versionName>/<file>. Debug builds
// keep it in. `-Ppokedaisy.n3dsDownload=false` keeps it in every build; `pokedaisy.packBaseUrl` points the download
// elsewhere (a local server while testing).
// The second 3DS core (Azahar RF, libpk_n3ds_rf.so) is packed the same way beside it: n3ds-rf.properties and
// libpk_n3ds_rf-arm64-<sha>.so.gz (NativePacks.N3DS_RF), downloaded the first time a game starts on it.
abstract class N3dsPackTask : DefaultTask() {
    @get:InputFile abstract val library: RegularFileProperty
    /** The second core's library, when this build has it. */
    @get:InputFile @get:Optional abstract val rfLibrary: RegularFileProperty
    @get:Input abstract val baseUrl: Property<String>
    @get:OutputDirectory abstract val assetsDir: DirectoryProperty
    @get:OutputDirectory abstract val packDir: DirectoryProperty

    @TaskAction fun write() {
        val out = packDir.get().asFile.apply { deleteRecursively(); mkdirs() }
        val assets = File(assetsDir.get().asFile, "native-packs").apply { deleteRecursively(); mkdirs() }
        fun pack(lib: File, id: String) {
            val bytes = lib.readBytes()
            val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            val base = lib.name.removeSuffix(".so")
            val name = "$base-arm64-${sha.take(12)}.so.gz"
            val gz = File(out, name)
            GZIPOutputStream(gz.outputStream()).use { it.write(bytes) } // no name or time in the header
            File(assets, "$id.properties").writeText(
                "file=${lib.name}\nurl=${baseUrl.get()}/$name\nsha256=$sha\nsize=${bytes.size}\ngzipSize=${gz.length()}\n",
            )
        }
        pack(library.get().asFile, "n3ds")
        rfLibrary.orNull?.asFile?.let { pack(it, "n3ds-rf") }
    }
}
val n3dsDownload = featureFlag("n3ds", default = true) && featureFlag("n3dsDownload", default = true)
val n3dsPack = tasks.register<N3dsPackTask>("n3dsPack") {
    dependsOn(":n3ds:stripReleaseDebugSymbols")
    library.set(rootProject.layout.projectDirectory.file(
        "n3ds/build/intermediates/stripped_native_libs/release/stripReleaseDebugSymbols/out/lib/arm64-v8a/libpk_n3ds.so"))
    if (n3dsRfBuilt) {
        dependsOn(":n3dsrf:stripReleaseDebugSymbols")
        rfLibrary.set(rootProject.layout.projectDirectory.file(
            "n3dsrf/build/intermediates/stripped_native_libs/release/stripReleaseDebugSymbols/out/lib/arm64-v8a/libpk_n3ds_rf.so"))
    }
    val version = android.defaultConfig.versionName
    baseUrl.set(((findProperty("pokedaisy.packBaseUrl") ?: localProps?.getProperty("pokedaisy.packBaseUrl"))?.toString()
        ?: "https://pokedaisy.com/dl") + "/v$version")
    assetsDir.set(layout.buildDirectory.dir("generated/native-packs/assets"))
    packDir.set(layout.buildDirectory.dir("outputs/native-packs"))
}
androidComponents {
    onVariants(selector().all()) { variant ->
        if (!n3dsDownload || variant.buildType !in setOf("release", "benchmark")) return@onVariants
        variant.packaging.jniLibs.excludes.add("**/libpk_n3ds.so")
        variant.packaging.jniLibs.excludes.add("**/libpk_n3ds_rf.so")
        variant.sources.assets?.addGeneratedSourceDirectory(n3dsPack, N3dsPackTask::assetsDir)
    }
}

tasks.withType<Test> {
    // readNativeTelemetry's bag-read throttle (NativeReader.kt) caches its
    // last result in file-level (process-global) state - harmless in the
    // real app (one NativeConfig per process) but it leaks between different
    // games' tests if they share a JVM. One fresh JVM per test class keeps
    // each game's decode test isolated without touching production code.
    forkEvery = 1
    // Tests that read real ROMs skip without them (Assume). Point them at a folder of
    // the player's own dumps with POKEDAISY_ROM_DIR (the release workflow's runner does).
    System.getenv("POKEDAISY_ROM_DIR")?.takeIf { it.isNotBlank() }?.let { systemProperty("romDir", it) }
    // dev's CI: no player's files at all. Some tests look in ~/Downloads by name, which macOS can block for good.
    if (System.getenv("POKEDAISY_NO_ROMS") == "1") {
        systemProperty("romDir", "${layout.buildDirectory.get().asFile}/no-roms")
        systemProperty("user.home", "${layout.buildDirectory.get().asFile}/no-roms")
    }
    // `make test-quick` (-Pquick): the everyday run. The Paparazzi renders assert nothing and were 86% of the
    // full run's time; BestEffortTest scans 26 whole ROMs. The forks run side by side.
    if (project.hasProperty("quick")) {
        val named = gradle.startParameter.taskRequests.any { r -> r.args.any { it.startsWith("--tests") } }   // asked by name: it runs
        filter {
            excludeTestsMatching("*ScreenshotTest")
            if (!named) excludeTestsMatching("*BestEffortTest")
        }
        maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
        // Whole quick runs share a JVM between classes ([scripts/quick_suite.py] tries a failed class again in its own);
        // CI and full runs keep one each. -PskipTests: the slow classes whose code hasn't changed since they passed.
        if (System.getenv("CI") == null && !project.hasProperty("oneJvmPerClass")) { forkEvery = 0; maxHeapSize = "1g" }
        (project.findProperty("skipTests") as String?)?.split(",")?.filter { it.isNotBlank() }?.let { skip ->
            filter { skip.forEach { excludeTestsMatching(it) } }
        }
    }
}

// Test-only: copies the JDK's com.sun.net.httpserver classes (from the running JDK's jrt image) into a jar, since android.jar hides them.
val jdkHttpServerStub by tasks.registering {
    val out = layout.buildDirectory.dir("jdk-httpserver")
    outputs.dir(out)
    inputs.property("jdk", System.getProperty("java.version"))
    doLast {
        val root = out.get().asFile
        root.deleteRecursively()
        val jrt = FileSystems.getFileSystem(URI.create("jrt:/"))
        val src = jrt.getPath("/modules/jdk.httpserver/com/sun/net/httpserver")
        Files.walk(src).use { paths ->
            paths.filter { Files.isRegularFile(it) }.forEach {
                val dest = root.toPath().resolve("com/sun/net/httpserver").resolve(src.relativize(it).toString())
                Files.createDirectories(dest.parent)
                Files.copy(it, dest)
            }
        }
    }
}
val jdkHttpServerJar by tasks.registering(Zip::class) {
    dependsOn(jdkHttpServerStub)
    from(layout.buildDirectory.dir("jdk-httpserver"))
    archiveFileName.set("jdk-httpserver.jar")
    destinationDirectory.set(layout.buildDirectory)
}

dependencies {
    // The companion's data and language code (shared/build.gradle.kts).
    implementation(project(":shared"))
    // The companion's screens (shared-ui/build.gradle.kts).
    implementation(project(":shared-ui"))
    // 3DS games' native library (libpk_n3ds.so), only with the n3ds flag: see settings.gradle.kts.
    if (featureFlag("n3ds", default = true)) implementation(project(":n3ds"))
    // The second 3DS core (libpk_n3ds_rf.so, Azahar RF): see settings.gradle.kts.
    if (n3dsRfModuleBuilt) implementation(project(":n3dsrf"))
    // Wii games' native library (libpk_wii.so) and Dolphin's Sys data, only with the wii flag: see settings.gradle.kts.
    if (featureFlag("wii")) implementation(project(":wii"))
    implementation("androidx.core:core-ktx:1.13.1")
    // FOLD LAYOUT: a foldable's hinge and posture (WindowInfoTracker's FoldingFeature), for a plain Activity.
    implementation("androidx.window:window:1.3.0")
    implementation("androidx.window:window-java:1.3.0")
    implementation("androidx.activity:activity-compose:1.9.1")
    // Firebase (play-services-basement) brings androidx.fragment 1.1.0, too old for registerForActivityResult
    // (lintVitalRelease's InvalidFragmentVersionForActivityResult): ask for one that matches activity 1.9.
    implementation("androidx.fragment:fragment:1.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.4")
    implementation("androidx.savedstate:savedstate-ktx:1.2.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    // Bottom-screen companion UI (ported from tools/android-companion).
    // 2025.03.01 = Compose 1.7.8, the last before 1.8 (which needs compileSdk 35).
    val composeBom = platform("androidx.compose:compose-bom:2025.03.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.runtime:runtime")

    // ROMs in .7z archives (RomArchive; .zip is java.util.zip). xz is 7z's LZMA / LZMA2.
    implementation("org.apache.commons:commons-compress:1.28.0")
    implementation("org.tukaani:xz:1.12")


    // Crash reports, opt-in (CrashReports.kt). -ndk catches native crashes too (mGBA, JNI),
    // which is where most of this app's crashes have been.
    implementation(platform("com.google.firebase:firebase-bom:33.16.0"))
    implementation("com.google.firebase:firebase-crashlytics")
    implementation("com.google.firebase:firebase-crashlytics-ndk")

    // Decode-logic regression tests (app/src/test) - see scripts/capture_fixture.sh
    // for how the fixtures they read (test-fixtures/resources/fixtures/) get made.
    testImplementation("junit:junit:4.13.2")
    // CoopQrTest reads the invite codes back (the app draws them with its own encoder, CoopQr).
    testImplementation("com.google.zxing:core:3.5.3")
    // The real org.json (android.jar's is a stub in unit tests): ScreenScraperTest and DocsSearchTest parse JSON.
    testImplementation("org.json:json:20260814")
    // For src/relayTest's co-op relay.
    testImplementation("org.java-websocket:Java-WebSocket:1.6.0")
    testImplementation("org.slf4j:slf4j-nop:2.0.20")
    // The relay uses the JDK's HttpServer, which android.jar hides at compile time (the JDK has it at run time).
    testImplementation(files(jdkHttpServerJar))
    // Co-op transport crypto: X25519 (rfc7748) for keys and the Noise IK handshake is Bouncy Castle's own code, copied
    // into companion/coop/x25519/ (MIT); the whole library stays a test dependency, which X25519Test checks the copy against.
    testImplementation("org.bouncycastle:bcprov-jdk18on:1.87")
    // CLOUD SYNC's SIGN IN WITH GOOGLE: Android's account picker (Credential Manager, Apache 2.0). The rest of the cloud is
    // plain REST (cloud/), no Firebase SDK.
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    // The relay WebSocket (Apache 2.0, with Okio).
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // Byte buffers, files and hashes in the data code shared with the iPad app (okio is Kotlin Multiplatform).
    implementation("com.squareup.okio:okio:3.18.2")
    // Locks in the data code shared with the iPad app (atomicfu is Kotlin Multiplatform; the coroutines are above).
    implementation("org.jetbrains.kotlinx:atomicfu:0.23.1")
    // The local date and time in the data code shared with the iPad app (Kotlin Multiplatform).
    implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.7.1")
    // JSON in the code shared with the iPad app (the manual's API; Kotlin Multiplatform, no compiler plugin: the element API).
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")
}

