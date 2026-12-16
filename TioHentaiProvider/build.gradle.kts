version = 2

cloudstream {
    language = "es"
    description = "Hentai en español subtitulado en HD desde TioHentai"
    authors = listOf("fititoz")

    /**
     * Status int as the following:
     * 0: Down
     * 1: Ok
     * 2: Slow
     * 3: Beta only
     */
    status = 1

    tvTypes = listOf(
        "Anime"
    )

    iconUrl = "https://www.google.com/s2/favicons?domain=tiohentai.com&sz=%size%"
}

// parseJson<T> de cloudstream3 pre-release es una función inline compilada
// a JVM 11; con el jvmTarget 1.8 global el compilador rechaza inlinearla
// en este módulo ("Cannot inline bytecode built with JVM target 11...").
// Solo TioHentai usa parseJson, así que el override es local a este provider.
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile> {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

// Alinear javac con el jvmTarget 11 de arriba; si no, Kotlin aborta con
// "Inconsistent JVM Target Compatibility Between Java and Kotlin Tasks".
extensions.configure<com.android.build.gradle.BaseExtension>("android") {
    compileOptions.sourceCompatibility = JavaVersion.VERSION_11
    compileOptions.targetCompatibility = JavaVersion.VERSION_11
}
