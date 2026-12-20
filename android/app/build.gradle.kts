plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.afkeyboard"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.afkeyboard"
        minSdk = 33 // inserting through the accessibility service needs it
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

// The cleanup prompt is built from the one file both apps share (ADR 0005), never copied into this folder.
abstract class CleanupPrompt : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val prompt: RegularFileProperty
    @get:OutputDirectory abstract val resources: DirectoryProperty

    @TaskAction fun copy() {
        prompt.get().asFile.copyTo(resources.file("cleanup-prompt.txt").get().asFile, overwrite = true)
    }
}

val cleanupPrompt = tasks.register<CleanupPrompt>("cleanupPrompt") {
    prompt = rootProject.file("../AFKeyboard/Pipeline/cleanup-prompt.txt")
}

androidComponents.onVariants {
    it.sources.resources?.addGeneratedSourceDirectory(cleanupPrompt, CleanupPrompt::resources)
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("org.json:json:20250107") // Android's own org.json is only a stub off the phone
}
