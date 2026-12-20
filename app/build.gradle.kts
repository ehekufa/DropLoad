import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.ehekufa.dropload"
    // androidx 2026.x requires API 37; targetSdk stays 36 (Android 16 behaviour).
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.ehekufa.dropload"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            // Hidden API access + reflection: keep R8 off until you add keep rules.
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Shizuku: binder of the shell (adb) user + helper provider
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)

    // Lets the app process touch hidden framework APIs (IPackageInstaller, PackageInstaller constructors)
    implementation(libs.hiddenapibypass)

    // Hidden framework classes (android.content.pm.IPackageInstaller, ...). Compile only!
    compileOnly(project(":hidden-api-stub"))
}
