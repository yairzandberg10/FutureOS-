// Future Transfer: the app for the OLD phone (Galaxy, Xiaomi, any Android 7+). Not a FutureOS app:
// it never goes on the Future Phone, and release-apks.yml doesn't pick it up (built by transfer.yml).
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.future.transfer"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.future.transfer"
        minSdk = 24
        targetSdk = 36
        versionCode = System.getenv("TRANSFER_VERSION_CODE")?.toIntOrNull()?.takeIf { it > 0 } ?: 1
        versionName = "beta"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // The store key is the owner's, and isn't in the repo. Until there is one, a test key.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    lint { checkReleaseBuilds = false }
    buildFeatures { compose = true }
}

dependencies {
    implementation(project(":protocol"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.zxing.core)
}
