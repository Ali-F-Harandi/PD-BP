pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "PokeDaisy"
include(":app")
// Shared game rules, saves and emulator interfaces.
include(":shared")
// Shared companion screens and player-facing actions.
include(":shared-ui")

// 3DS games (Azahar, n3ds/): its own module, because Azahar's CMake wants 3.25+ and the app's native build is on 3.22.
// On since 1.7.0 (3DS games ship, Android only): `-Ppokedaisy.n3ds=false` or `pokedaisy.n3ds=false` in local.properties
// builds without it, skipping Azahar's many-minute build (FeatureFlags.n3ds).
val n3dsFlag = (providers.gradleProperty("pokedaisy.n3ds").orNull
    ?: file("local.properties").takeIf { it.isFile }?.readLines()
        ?.firstOrNull { it.trim().startsWith("pokedaisy.n3ds=") }?.substringAfter("="))
    ?.trim()?.toBoolean() ?: true
if (n3dsFlag) include(":n3ds")
// The second 3DS core (Azahar RF, n3dsrf/, docs/plans/azahar-rf-core.md): with the n3ds flag and `pokedaisy.n3dsRf`
// (on by default; `-Ppokedaisy.n3dsRf=false` skips its build, FeatureFlags.n3dsRf).
val n3dsRfFlag = n3dsFlag && ((providers.gradleProperty("pokedaisy.n3dsRf").orNull
    ?: file("local.properties").takeIf { it.isFile }?.readLines()
        ?.firstOrNull { it.trim().startsWith("pokedaisy.n3dsRf=") }?.substringAfter("="))
    ?.trim()?.toBoolean() ?: true)
if (n3dsRfFlag) include(":n3dsrf")

// Wii games (Dolphin, wii/): its own module, like n3ds, only with the flag (`-Ppokedaisy.wii=true` or `pokedaisy.wii=true`
// in local.properties): Dolphin takes many minutes to build (docs/plans/battle-revolution.md, FeatureFlags.wii).
val wiiFlag = (providers.gradleProperty("pokedaisy.wii").orNull
    ?: file("local.properties").takeIf { it.isFile }?.readLines()
        ?.firstOrNull { it.trim().startsWith("pokedaisy.wii=") }?.substringAfter("="))
    ?.trim()?.toBoolean() == true
if (wiiFlag) include(":wii")
