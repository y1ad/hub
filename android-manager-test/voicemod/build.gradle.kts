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
        versionCode = 1
        versionName = "0.1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}

dependencies {
    compileOnly("de.robv.android.xposed:api:82")
}
