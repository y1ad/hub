plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.y1ad.voicemod"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.y1ad.voicemod"
        minSdk = 28
        targetSdk = 36
        versionCode = 2
        versionName = "0.2"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        externalNativeBuild { cmake { arguments += "-DANDROID_STL=c++_static" } }
    }
    buildFeatures { prefab = true }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt") } }
    packaging { jniLibs { useLegacyPackaging = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}

dependencies {
    implementation("com.bytedance.android:shadowhook:1.0.10")
    compileOnly("de.robv.android.xposed:api:82")
}
