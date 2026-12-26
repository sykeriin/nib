import java.security.SecureRandom
import java.util.Properties

plugins { id("com.android.application") }

// nib.cloudKey in local.properties (never committed) becomes the default cloud key, so a fresh install works at once.
val localProps = Properties().apply { rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
// The key ships encrypted with a fresh random one-time pad each build, so it can't be found by searching the APK.
// shortcut: the pad ships too, so someone who decompiles the app can still get the key; a server holding it is the real fix.
val cloudKeyBytes = localProps.getProperty("nib.cloudKey", "").toByteArray()
val cloudPad = ByteArray(cloudKeyBytes.size).also { SecureRandom().nextBytes(it) }
// nib.pcUrl and nib.pcKey (also never committed): a PC on the home network that runs the AI, for debug builds only.
fun pc(name: String) = "\"" + localProps.getProperty(name, "").trim() + "\""
fun javaBytes(b: ByteArray) = "new byte[]{" + b.joinToString(",") + "}"

android {
    namespace = "com.hush.nib"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.hush.nib"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.2"
        buildConfigField("byte[]", "CLOUD_KEY_A", javaBytes(ByteArray(cloudKeyBytes.size) { (cloudKeyBytes[it].toInt() xor cloudPad[it].toInt()).toByte() }))
        buildConfigField("byte[]", "CLOUD_KEY_B", javaBytes(cloudPad))
        ndk {
            abiFilters += "arm64-v8a"
            // gradlew "-Pnib.emulator=true" ...: also pack x86_64 so the model runs natively on a PC emulator.
            if (providers.gradleProperty("nib.emulator").isPresent) abiFilters += "x86_64"
        }
    }
    buildTypes {
        debug { buildConfigField("String", "PC_URL", pc("nib.pcUrl")); buildConfigField("String", "PC_KEY", pc("nib.pcKey")) }
        release { buildConfigField("String", "PC_URL", "\"\""); buildConfigField("String", "PC_KEY", "\"\"") }
    }
    buildFeatures { buildConfig = true }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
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
