plugins { kotlin("jvm") }
kotlin { jvmToolchain(21); compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) }
java { sourceCompatibility = JavaVersion.VERSION_11; targetCompatibility = JavaVersion.VERSION_11 }
tasks.test {
    val model = providers.environmentVariable("DEEPFANTASY_TEST_MODEL").orElse("")
    inputs.property("localIntegrationModel", model)
    environment("DEEPFANTASY_TEST_MODEL", model.get())
}
dependencies {
    api(project(":domain"))
    compileOnly("androidx.sqlite:sqlite-bundled-jvm:2.5.2")
    testImplementation("androidx.sqlite:sqlite-bundled-jvm:2.5.2")
    testImplementation(kotlin("test-junit"))
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-tls:4.12.0")
}
