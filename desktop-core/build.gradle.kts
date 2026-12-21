plugins {
    id("org.jetbrains.kotlin.jvm")
}

val supabaseUrl = providers.environmentVariable("SUPABASE_URL")
    .orElse(providers.gradleProperty("SUPABASE_URL")).getOrElse("")
val supabaseAnonKey = providers.environmentVariable("SUPABASE_ANON_KEY")
    .orElse(providers.gradleProperty("SUPABASE_ANON_KEY")).getOrElse("")

// The same two values the phone apps are built with, written into a plain Kotlin
// object so the desktop build reads its backend from the build, never from a file
// someone could swap after packaging.
val generatedConfig = layout.buildDirectory.dir("generated/config")
val generateConfig by tasks.registering {
    val url = supabaseUrl
    val key = supabaseAnonKey
    val out = generatedConfig
    inputs.property("url", url)
    inputs.property("key", key)
    outputs.dir(out)
    doLast {
        val f = out.get().file("com/frts/mps/desk/Config.kt").asFile
        f.parentFile.mkdirs()
        f.writeText(
            "package com.frts.mps.desk\n\n" +
            "object Config {\n" +
            "    const val SUPABASE_URL = \"" + url + "\"\n" +
            "    const val SUPABASE_ANON_KEY = \"" + key + "\"\n" +
            "}\n"
        )
    }
}

kotlin {
    jvmToolchain(17)
    sourceSets["main"].kotlin.srcDir(generateConfig)
}

dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.json:json:20240303")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
}
