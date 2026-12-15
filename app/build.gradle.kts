import java.security.KeyStore
import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("io.github.takahirom.roborazzi")
}

// Persistent signing key in the project's .local/ (never committed).
// When that keystore and signing.properties are both present, debug and
// release keep using it and the certificate pin below still refuses a
// swapped key. When either file is absent, the build falls back to the
// Android Gradle Plugin's default debug keystore so a machine without
// the project key can still compile and run tests. That fallback key is
// per-machine: an update over a build signed with the project key will
// not install until the app is uninstalled.
val signingPropsFile = rootProject.file(".local/signing.properties")
val signingProps = Properties().apply {
    if (signingPropsFile.exists()) signingPropsFile.inputStream().use { load(it) }
}
val hasPersistentSigning = signingPropsFile.exists() &&
    rootProject.file(".local/tenkinokotae.keystore").exists()

if (hasPersistentSigning) {
    // Pin the certificate of this app's dedicated key (public value). A swapped
    // keystore would still build, but updates would no longer install.
    val expectedCertSha256 = "e58a26fcc28fb2a2a9f934705fb9d8a457d78cb5b3a66d618691ab94ea0a967b"
    val actualCertSha256 = KeyStore.getInstance("PKCS12").run {
        rootProject.file(".local/tenkinokotae.keystore").inputStream().use {
            load(it, signingProps.getProperty("storePassword").toCharArray())
        }
        val cert = getCertificate(signingProps.getProperty("keyAlias"))
            ?: throw GradleException("Refusing to build: signing key alias not found.")
        MessageDigest.getInstance("SHA-256").digest(cert.encoded)
            .joinToString("") { "%02x".format(it) }
    }
    if (actualCertSha256 != expectedCertSha256) {
        throw GradleException(
            "Refusing to build: signing certificate SHA-256 is $actualCertSha256, " +
                "expected $expectedCertSha256. Restore the key from 1Password."
        )
    }
} else {
    logger.warn(
        "Project keystore is absent (.local/tenkinokotae.keystore / " +
            ".local/signing.properties). Using the default debug signing key. " +
            "Installs will not update a build signed with the project key."
    )
}

android {
    namespace = "com.taigashinohara.tenkinokotae"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.taigashinohara.tenkinokotae"
        minSdk = 26
        targetSdk = 35
        versionCode = 56
        versionName = "0.1.55"
    }

    signingConfigs {
        if (hasPersistentSigning) {
            create("persistent") {
                storeFile = rootProject.file(".local/tenkinokotae.keystore")
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            if (hasPersistentSigning) signingConfig = signingConfigs.getByName("persistent")
        }
        release {
            // R8 stays explicitly OFF (v0.1.51): ML Kit GenAI's
            // classes must not be rewritten — R8 conversion breaks
            // the AICore link and on-device generation fails only in
            // release builds (the house guide's hardest-won lesson,
            // docs/FEATURE_v0.1.51.md).
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = if (hasPersistentSigning) {
                signingConfigs.getByName("persistent")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }
    testOptions {
        // Pre-delivery UI verification on the JVM (user standard
        // 2026-11-23, AGENTS.md "Pre-delivery UI verification standard"):
        // Robolectric + Roborazzi screenshot tests need the merged
        // manifest/resources on the unit-test classpath.
        unitTests.isIncludeAndroidResources = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
}

dependencies {
    implementation("androidx.work:work-runtime:2.9.0")
    // On-device AI (v0.1.51): ML Kit GenAI Prompt (Gemini Nano via
    // AICore) for Home's 「今日のひとこと」 line only — the same
    // coordinates personal-color-check v1.9.0 ships. The client
    // talks to the on-device AICore service; generation never
    // leaves the device. Coroutines are pinned to the version
    // genai-prompt itself resolves against.
    implementation("com.google.mlkit:genai-prompt:1.0.0-beta5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    testImplementation("junit:junit:4.13.2")
    // Real org.json for local unit tests (android.jar's copy is a stub whose
    // methods throw); lets the MET adapter parse tests run on the JVM.
    testImplementation("org.json:json:20240303")
    // JVM screen verification (Robolectric + Roborazzi), the no-emulator
    // pre-delivery standard (2026-11-23). See docs/VERIFICATION_SETUP.md.
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.29.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-junit-rule:1.29.0")
}
