@file:Suppress("AvoidDuplicateDependencies")

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.t8rin.imagetoolbox.app"
    compileSdk = libs.versions.androidCompileSdk.get().toIntOrNull()
    compileSdkMinor = libs.versions.androidCompileSdkMinor.get().toIntOrNull()

    defaultConfig {
        applicationId = "com.t8rin.imagetoolbox.app"
        minSdk = libs.versions.androidMinSdk.get().toIntOrNull()
        targetSdk = libs.versions.androidTargetSdk.get().toIntOrNull()
        versionCode = 1
        versionName = libs.versions.libVersion.get()
    }
    buildFeatures {
        compose = true
    }

    packaging {
        jniLibs {
            pickFirsts.add("**/libc++_shared.so")
            useLegacyPackaging = true
        }
    }

    compileOptions {
        sourceCompatibility = javaVersion
        targetCompatibility = javaVersion
        isCoreLibraryDesugaringEnabled = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget(libs.versions.jvmTarget.get())
    }
}

dependencies {
    implementation(libs.androidxCore)
    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.ui)
    implementation(libs.androidx.material3)
    implementation(projects.libs.androidwm)
    implementation(projects.libs.awebp)
    implementation(projects.libs.qoiCoder)
    implementation(projects.libs.jp2decoder)
    implementation(projects.libs.psd)
    implementation(projects.libs.djvuCoder)
    implementation(projects.libs.fastNoise)
    implementation(projects.libs.histogram)
    implementation(projects.libs.advancedCrop)
    implementation(projects.libs.jhlabs)
    implementation(projects.libs.gifConverter)
    implementation(projects.libs.gmic)

    coreLibraryDesugaring(libs.desugaring)
    implementation(libs.coil.compose)
    implementation(libs.kotlin.reflect)
    implementation(libs.coil.gif)
}

val Project.javaVersion: JavaVersion
    get() = JavaVersion.toVersion(
        libs.versions.jvmTarget.get()
    )
