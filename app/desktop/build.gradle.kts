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
    @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
    testImplementation(compose.desktop.uiTestJUnit4)
}

compose.desktop {
    application {
        mainClass = "com.jurisgames.toma.desktop.MainKt"
        nativeDistributions {
            // the font for every platform; ffmpeg's LGPL build for Windows (scripts/fetch-ffmpeg.sh)
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))
            targetFormats(org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi)
            packageName = "Toma"
            packageVersion = "1.0.2"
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

// Tests run the ffmpeg the app ships (scripts/fetch-ffmpeg.sh puts it in resources/windows; -Pffmpeg=<folder> for
// another one, PATH when neither is there) and its font (resources/common).
tasks.test {
    val shipped = layout.projectDirectory.dir("resources/windows").asFile
    systemProperty("toma.ffmpeg", (project.findProperty("ffmpeg") as String?) ?: if (File(shipped, "ffmpeg.exe").exists()) shipped.path else "")
    systemProperty("toma.res", layout.projectDirectory.dir("resources/common").asFile.path)
    // store screenshots (StoreShots): -Pstore=1 -Plang=en|es
    (project.findProperty("store") as String?)?.let { systemProperty("toma.store", it) }
    (project.findProperty("lang") as String?)?.let { systemProperty("toma.lang", it) }
}
