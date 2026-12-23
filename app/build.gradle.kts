plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val releaseKeystorePath = System.getenv("RELEASE_KEYSTORE_FILE")
    ?: (findProperty("RELEASE_KEYSTORE_FILE") as String?)
val releaseKeystorePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
    ?: (findProperty("RELEASE_KEYSTORE_PASSWORD") as String?)
val releaseKeyAlias = System.getenv("RELEASE_KEY_ALIAS")
    ?: (findProperty("RELEASE_KEY_ALIAS") as String?)
val releaseKeyPassword = System.getenv("RELEASE_KEY_PASSWORD")
    ?: (findProperty("RELEASE_KEY_PASSWORD") as String?)
val hasReleaseKeystore = !releaseKeystorePath.isNullOrBlank() &&
    file(releaseKeystorePath).exists() &&
    !releaseKeystorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()
val requireReleaseSigning = (System.getenv("REQUIRE_RELEASE_SIGNING")
    ?: findProperty("REQUIRE_RELEASE_SIGNING")?.toString()) == "1"

if (requireReleaseSigning && !hasReleaseKeystore) {
    throw GradleException(
        "REQUIRE_RELEASE_SIGNING=1 is set, but release signing credentials are incomplete " +
            "(RELEASE_KEYSTORE_FILE=${releaseKeystorePath ?: "<unset>"}). " +
            "Refusing to fall back to debug signing."
    )
}

android {
    namespace = "com.aeropad.console"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.aeropad.console"
        // Android 10+ — BluetoothHidDevice needs API 28; 29 confirmed by
        // product decision (matches in-code API guards).
        minSdk = 29
        targetSdk = 36
        versionCode = 3
        versionName = "1.0.2"
        manifestPlaceholders["aeropadSigning"] = "debug"
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("${rootProject.projectDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (hasReleaseKeystore) {
            create("release") {
                val ksFile = file(releaseKeystorePath!!)
                storeFile = ksFile
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                storeType = if (
                    ksFile.name.endsWith(".p12", ignoreCase = true) ||
                    ksFile.name.endsWith(".pfx", ignoreCase = true)
                ) {
                    "pkcs12"
                } else {
                    "jks"
                }
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
            manifestPlaceholders["aeropadSigning"] = "debug"
        }
        release {
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            manifestPlaceholders["aeropadSigning"] = if (hasReleaseKeystore) "release" else "debug"
            isMinifyEnabled = false
            vcsInfo {
                // Reproducible builds: skip embedding the git commit in
                // META-INF so published APKs are deterministic.
                include = false
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        dex {
            // minSdk >= 28 makes AGP store DEX uncompressed (53 MB APK).
            // Releases are distributed as raw APKs from GitHub, so keep the
            // legacy compressed DEX — 16 MB download instead of 53 MB.
            useLegacyPackaging = true
        }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "1100m"
            it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.01.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")

    implementation("androidx.activity:activity-compose:1.12.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")

    implementation("androidx.navigation:navigation-compose:2.9.7")

    implementation("androidx.core:core-ktx:1.15.0")

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")

    implementation("androidx.datastore:datastore-preferences:1.2.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.15.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
