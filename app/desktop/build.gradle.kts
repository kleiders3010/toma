plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

sourceSets["main"].kotlin.srcDir("../shared/src")

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
}

compose.desktop {
    application {
        mainClass = "com.jurisgames.toma.desktop.MainKt"
        nativeDistributions {
            targetFormats(org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi)
            packageName = "Toma"
            packageVersion = "0.1.0"
            vendor = "Juris Games"
            description = "Video editor on your own device, no watermark, no accounts"
            windows {
                menuGroup = "Toma"
                perUserInstall = true
                shortcut = true
                upgradeUuid = "8d3c2a71-4f0e-4b6a-9e15-6c2b7d9a0f43"
            }
        }
    }
}

// Export tests run ffmpeg/ffprobe: -Pffmpeg=<folder with ffmpeg.exe and ffprobe.exe> (default: PATH)
tasks.test {
    systemProperty("toma.ffmpeg", (project.findProperty("ffmpeg") as String?) ?: "")
}
