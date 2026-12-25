import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Raise appBuild by one for every release. Android refuses to install a lower number over a higher one.
val appVersion = "1.1.0"
val appBuild = 2

// Names the output NoteWorks-v1.1.0-build2-release.apk
base.archivesName = "NoteWorks-v$appVersion-build$appBuild"

android {
    namespace = "noteworks.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "noteworks.app"
        minSdk = 28
        targetSdk = 36
        versionCode = appBuild
        versionName = appVersion
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Signed with this PC's debug key so it installs directly. Use your own key for Play Store.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_17 } }

dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
}
