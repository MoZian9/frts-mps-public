plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val supabaseUrl = providers.environmentVariable("SUPABASE_URL").orElse(providers.gradleProperty("SUPABASE_URL")).getOrElse("")
val supabaseAnonKey = providers.environmentVariable("SUPABASE_ANON_KEY").orElse(providers.gradleProperty("SUPABASE_ANON_KEY")).getOrElse("")
val fbAppId = System.getenv("FIREBASE_APP_ID") ?: ""
val fbApiKey = System.getenv("FIREBASE_API_KEY") ?: ""
val fbProject = System.getenv("FIREBASE_PROJECT_ID") ?: ""
val fbSender = System.getenv("FIREBASE_SENDER_ID") ?: ""

android {
    namespace = "com.frts.mps.core"
    compileSdk = 35
    defaultConfig {
        minSdk = 24
        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"$supabaseAnonKey\"")
        buildConfigField("String", "FIREBASE_APP_ID", "\"$fbAppId\"")
        buildConfigField("String", "FIREBASE_API_KEY", "\"$fbApiKey\"")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"$fbProject\"")
        buildConfigField("String", "FIREBASE_SENDER_ID", "\"$fbSender\"")
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")
}
