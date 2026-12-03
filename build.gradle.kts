import io.gitlab.arturbosch.detekt.extensions.DetektExtension

plugins {
    // this is necessary to avoid the plugins to be loaded multiple times
    // in each subproject's classloader
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidLibrary) apply false
    alias(libs.plugins.composeHotReload) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.detekt) apply false
}

// Static checks: `./gradlew detekt`. Each module's detekt-baseline.xml lists the findings in existing code,
// so only new code is checked; `./gradlew detektBaseline` rewrites it (only to accept findings on purpose).
subprojects {
    apply(plugin = "io.gitlab.arturbosch.detekt")
    extensions.configure<DetektExtension> {
        buildUponDefaultConfig = true
        parallel = true
        // All source sets of the multiplatform modules, tests included; generated code is under build/.
        source.setFrom(fileTree("src") { include("**/*.kt", "**/*.kts") })
        baseline = file("detekt-baseline.xml")
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
    }
}
