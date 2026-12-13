plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "story.android"
    compileSdk = 35
    defaultConfig { applicationId = "studio.deepfantasy"; minSdk = 31; targetSdk = 35; versionCode = 11; versionName = "0.0.1" }
    val releaseStore = providers.environmentVariable("DEEPFANTASY_KEYSTORE").orNull
    if (!releaseStore.isNullOrBlank()) {
        signingConfigs.create("distribution") {
            storeFile = file(releaseStore)
            storePassword = providers.environmentVariable("DEEPFANTASY_STORE_PASSWORD").get()
            keyAlias = providers.environmentVariable("DEEPFANTASY_KEY_ALIAS").get()
            keyPassword = providers.environmentVariable("DEEPFANTASY_KEY_PASSWORD").get()
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("distribution")
    }
    sourceSets["main"].java.srcDir("../client/src/sharedUi/kotlin")
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_11; targetCompatibility = JavaVersion.VERSION_11 }
    packaging.resources.excludes += setOf("META-INF/AL2.0","META-INF/LGPL2.1")
}
kotlin { compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) }
dependencies {
    implementation(project(":client"))
    implementation("androidx.sqlite:sqlite-bundled:2.5.2")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material:material:1.9.3")
}
