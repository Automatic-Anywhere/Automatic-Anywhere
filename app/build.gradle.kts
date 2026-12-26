plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.automaticanywhere.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.automaticanywhere.app"
        minSdk = 24
        targetSdk = 34

        // Lấy từ biến môi trường CI, fallback về 1 nếu build local
        val ciVersionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1
        val ciVersionName = System.getenv("VERSION_NAME") ?: "1.0"

        versionCode = ciVersionCode
        versionName = ciVersionName
    }

    signingConfigs {
        create("release") {
            val ksBase64 = System.getenv("KEYSTORE_BASE64")
            if (!ksBase64.isNullOrBlank()) {
                val ksFile = file("${rootDir}/release-temp.jks")
                ksFile.writeBytes(android.util.Base64.decode(ksBase64, android.util.Base64.DEFAULT))
                storeFile = ksFile
                storePassword = System.getenv("KEYSTORE_PASSWORD") ?: "automatic123"
                keyAlias = System.getenv("KEY_ALIAS") ?: "automaticanywhere"
                keyPassword = System.getenv("KEY_PASSWORD") ?: "automatic123"
            }
        }
    }

    buildTypes {
        debug {
            // Ký debug bằng cùng keystore release để cài đè bản release không lỗi
            val ksBase64 = System.getenv("KEYSTORE_BASE64")
            if (!ksBase64.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (!System.getenv("KEYSTORE_BASE64").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.8"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.activity:activity-compose:1.8.2")

    implementation(platform("androidx.compose:compose-bom:2024.02.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.json:json:20231013")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("io.coil-kt:coil-compose:2.6.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
