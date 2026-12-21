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
        mainClass = "com.frts.mps.desk.client.ClientMainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "FRTS MPS Client"
            packageVersion = providers.gradleProperty("desktopVersion").getOrElse("1.0.36")
            windows {
                menu = true
                shortcut = true
                upgradeUuid = "7b2f4c31-9a55-4d0e-8b1a-2f6c9d0a11c1"
            }
        }
    }
}
