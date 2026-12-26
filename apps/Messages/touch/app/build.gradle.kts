// גרסת ניסיון של Messages לטלפון אנדרואיד רגיל, במגע. לא נכנסת לטלפון שנמכר: יש לה שם חבילה
// משלה, והיא יושבת בעומק שלוש תיקיות, כך ש-release-apks.yml, build.yml וה-ROM לא רואים אותה
// (נבנית רק ב-messages-touch.yml). הצ'אט עצמו הוא אותו קוד של הטלפון: apps/Messages/chatcore.
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// ר' apps/Messages/app/build.gradle.kts. בלי הקובץ האפליקציה נבנית, והצ'אט כבוי.
val googleServicesJson = file("google-services.json")
if (googleServicesJson.exists()) {
    apply(plugin = "com.google.gms.google-services")
}

android {
    // כמו Messages, כי הקוד המשותף משתמש ב-BuildConfig שלה
    namespace = "com.future.messages"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.future.messages.touch"
        // המפתחות של הצ'אט (ECDH ב-AndroidKeyStore) קיימים מאנדרואיד 12
        minSdk = 31
        targetSdk = 36
        versionCode = System.getenv("TOUCH_VERSION_CODE")?.toIntOrNull()?.takeIf { it > 0 } ?: 1
        versionName = "beta"
        buildConfigField("boolean", "FIREBASE_CONFIGURED", googleServicesJson.exists().toString())
    }
    sourceSets {
        getByName("main").kotlin.directories.add("../../chatcore/java")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    lint { checkReleaseBuilds = false }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.kotlinx.coroutines.play.services)
    // הרשמה לכתובת השכמה וקבלתה, וקבלת SMS הבקרה בלי הרשאת SMS
    implementation(libs.play.cloud.messaging)
    implementation(libs.play.auth.api.phone)
}
