// Documentation generator: reads the app's source text and writes documentation/generated/*
// (Mermaid diagrams, page list, mind map, A4 wall map) and the encrypted portal docs/dev/index.html.
// Run from the repository root: ./gradlew :tools:docgen:run
plugins {
    alias(libs.plugins.kotlinJvm)
    application
}

application {
    mainClass.set("tech.hookin.challengor.docgen.MainKt")
}

dependencies {
    testImplementation(libs.kotlin.testJunit)
}

val repoRoot: File = rootDir

tasks.named<JavaExec>("run") {
    workingDir = repoRoot
    args(repoRoot.absolutePath)
}
