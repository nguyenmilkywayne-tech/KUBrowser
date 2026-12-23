plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.example.uabrowser"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.example.uabrowser"
        minSdk = 24
        targetSdk = 34
        versionCode = System.getenv("VERSION_CODE")?.toInt() ?: 6
        versionName = "6.0"
        buildConfigField("String", "REPO", "\"${System.getenv("GITHUB_REPOSITORY") ?: ""}\"")
    }
    // khóa ký cố định (chỉ để test) giúp bản build sau cài đè được bản trước
    signingConfigs {
        getByName("debug") {
            storeFile = file("test.p12")
            storePassword = "android"
            keyAlias = "test"
            keyPassword = "android"
        }
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.webkit:webkit:1.11.0")
}
