import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":desktop-core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.json:json:20240303")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.8.1")
}

compose.desktop {
    application {
        mainClass = "com.frts.mps.desk.admin.AdminMainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "FRTS MPS Admin"
            packageVersion = providers.gradleProperty("desktopVersion").getOrElse("1.0.36")
            windows {
                menu = true
                shortcut = true
                upgradeUuid = "c4d1e882-51a7-4f3b-9e0d-6a2b7c8f22d2"
            }
        }
    }
}
