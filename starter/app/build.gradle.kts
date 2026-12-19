plugins { id("com.android.application") }

android {
    namespace = "com.hush.nib"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.hush.nib"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.2"
        ndk {
            abiFilters += "arm64-v8a"
            // gradlew "-Pnib.emulator=true" ...: also pack x86_64 so llama.cpp runs natively on a PC emulator.
            if (providers.gradleProperty("nib.emulator").isPresent) abiFilters += "x86_64"
        }
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation("io.github.ljcamargo:llamacpp-kotlin:0.5.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.camera:camera-core:1.7.0")
    implementation("androidx.camera:camera-camera2:1.7.0")
    implementation("androidx.camera:camera-lifecycle:1.7.0")
    implementation("androidx.camera:camera-view:1.7.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.mlkit:image-labeling:17.0.9")
    implementation("androidx.biometric:biometric:1.4.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
