plugins {
    id("com.android.application")
}
android {
    namespace = "th.cameraguide"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    defaultConfig {
        applicationId = "th.cameraguide"
        minSdk = 30
        targetSdk = 37
        versionCode = 19
        versionName = "1.18"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // คีย์สำหรับเซ็นชื่อแอป (keystore) ไม่ได้เก็บไว้ในโปรเจกต์นี้
    // ถ้าจะสร้างเวอร์ชัน release ให้ตั้ง signingConfig ในเครื่องของคุณเอง
    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
}
dependencies {
    implementation("androidx.activity:activity:1.9.3")
    implementation("androidx.camera:camera-camera2:1.7.0")
    implementation("androidx.camera:camera-lifecycle:1.7.0")
    implementation("androidx.camera:camera-view:1.7.0")
    implementation("com.google.mlkit:face-detection:16.1.7")
}
