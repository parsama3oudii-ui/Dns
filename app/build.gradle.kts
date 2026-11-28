plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.parsa.dnsgame"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.parsa.dnsgame"
        minSdk = 23
        targetSdk = 34
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        versionCode = 48
        versionName = "12.2"
    }
    signingConfigs {
        getByName("debug") {
            storeFile = file("../gta-debug.keystore")
            storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android"
            enableV1Signing = true; enableV2Signing = true
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging { jniLibs { useLegacyPackaging = true } }
    androidResources { ignoreAssetsPattern = "!geoip.dat:!geosite.dat:!geoip-only-cn-private.dat" }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(files("libs/libv2ray.aar"))
    implementation(files("libs/hev-socks5-tunnel.aar"))
    implementation(files("libs/zxing-core.jar"))
}
