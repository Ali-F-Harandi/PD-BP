plugins {
    id("com.android.application") version "8.5.2" apply false
    // Kotlin 2.4.21's lowest supported AGP is 8.5.2, this build's: a newer Kotlin needs an AGP bump with it.
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    // shared/: the companion's data and language code as a Kotlin Multiplatform module (Android + iOS).
    id("org.jetbrains.kotlin.multiplatform") version "2.4.21" apply false
    id("com.android.library") version "8.5.2" apply false
    // The Compose compiler ships with Kotlin since 2.0: always the same version as Kotlin.
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    // Screenshot tests for the Compose UI (app/src/test/.../ui/*ScreenshotTest.kt).
    // 1.3.5 is the last release on layoutlib for compileSdk 34; 2.x needs compileSdk 35+ (and a newer AGP).
    id("app.cash.paparazzi") version "1.3.5" apply false
    // Crash reports (opt-in, off by default): applied by app/ only when its
    // google-services.json is there - see CrashReports.kt.
    id("com.google.gms.google-services") version "4.4.4" apply false
    id("com.google.firebase.crashlytics") version "3.0.8" apply false
}

// ---- The everyday loop's speed (docs/notes/setup-testing.md, "Why the loop is fast"; measured 2026-12-24) ----

// Kotlin recompiles a whole multiplatform module when one common file changes (KT-62686's guard): ~100 s for shared/
// after a one-line change, 2 s without it. Off for named tests (-Pquick --tests) and for builds asked with -Pfast only.
val onCi = System.getenv("CI") != null
val namedTests = gradle.startParameter.taskRequests.any { r -> r.args.any { it == "--tests" || it.startsWith("--tests=") } }
val fastCompile = !onCi && !hasProperty("oneJvmPerClass") && (hasProperty("fast") || (hasProperty("quick") && namedTests))

subprojects {
    if (fastCompile) extra["kotlin.internal.incremental.enableUnsafeOptimizationsForMultiplatform"] = "true"

    // What a fast build compiled is never what a merge or a release tests: the first other build after one gets a new
    // number here, an input of every Kotlin compile, and so compiles those modules whole again.
    val state = layout.buildDirectory.dir("fast-compile").get().asFile
    val used = state.resolve("used")
    val round = state.resolve("round")
    if (!fastCompile && used.exists()) {
        round.writeText(((round.takeIf { it.isFile }?.readText()?.trim()?.toIntOrNull() ?: 0) + 1).toString())
        used.delete()
    }
    val roundNow = round.takeIf { it.isFile }?.readText()?.trim() ?: "0"
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        inputs.property("fastCompileRound", roundNow)
        // Added either way: an action more or less would itself make Gradle compile everything again.
        doFirst { if (fastCompile) { state.mkdirs(); used.writeText("") } }
    }

    // `--tests '*MoneyTest'`: Gradle can't tell from a leading star which classes it means, so it starts a JVM for every
    // class (24 s); the full name takes 2. A star that matches no class (a method's name) is left as it was written.
    tasks.withType<Test>().configureEach {
        doFirst {
            val asked = (filter as org.gradle.api.internal.tasks.testing.filter.DefaultTestFilter)
            if (asked.commandLineIncludePatterns.none { it.startsWith("*") }) return@doFirst
            val classes = testClassesDirs.files.flatMap { dir ->
                dir.walkTopDown().filter { it.extension == "class" && '$' !in it.name }
                    .map { it.relativeTo(dir).path.removeSuffix(".class").replace(File.separatorChar, '.') }.toList()
            }
            fun matching(pattern: String): List<String> {
                val rx = Regex(pattern.split("*").joinToString(".*") { Regex.escape(it) })
                return classes.filter { rx.matches(it) }
            }
            asked.setCommandLineIncludePatterns(asked.commandLineIncludePatterns.flatMap { p ->
                if (!p.startsWith("*")) return@flatMap listOf(p)
                matching(p).ifEmpty {
                    val dot = p.lastIndexOf('.')
                    if (dot <= 0) emptyList() else matching(p.substring(0, dot)).map { it + p.substring(dot) }
                }.ifEmpty { listOf(p) }
            }.toSet())
        }
    }
}
