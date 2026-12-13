import org.jetbrains.compose.desktop.application.dsl.TargetFormat
plugins { kotlin("jvm"); id("org.jetbrains.compose"); id("org.jetbrains.kotlin.plugin.compose") }
kotlin { jvmToolchain(21); sourceSets.main { kotlin.srcDir("../client/src/sharedUi/kotlin") } }
dependencies {
    implementation(project(":client"))
    implementation("androidx.sqlite:sqlite-bundled-jvm:2.5.2")
    implementation("net.java.dev.jna:jna-platform:5.16.0")
    implementation("org.apache.pdfbox:pdfbox:2.0.32")
    implementation(compose.desktop.currentOs)
    implementation(compose.material)
}
compose.desktop {
    application {
        mainClass = "story.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "DeepFantasy"
            packageVersion = "0.0.1"
            modules("java.naming", "jdk.crypto.ec", "java.management", "jdk.unsupported")
            windows { iconFile.set(project.file("icons/deepfantasy.ico")); upgradeUuid = "e64df700-7ba4-45fc-8a30-ce997b3e83a2" }
        }
    }
}
