import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// מפתח החתימה של הרילייס לא נמצא במאגר. הערכים נקראים מ-keystore.properties
// בשורש המאגר (ראו .gitignore) או ממשתני סביבה ב-CI. בלי הקובץ,
// בניית release עדיין רצה - היא פשוט יוצאת לא חתומה, במקום להיכשל.
val keystoreProperties = Properties()
val keystorePropertiesFile = rootProject.file("../keystore.properties")
if (keystorePropertiesFile.exists()) {
    keystorePropertiesFile.inputStream().use { keystoreProperties.load(it) }
}

// כתובת שרת FutureOS נקראת מ-local.properties (לא נכנסת ל-git). בלי הערך - המחרוזת ריקה,
// והרישום מול השרת פשוט לא רץ. במכשיר האמיתי הכתובת מגיעה מ-ro.futureos.api_base.
val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.exists()) {
    localPropertiesFile.inputStream().use { localProperties.load(it) }
}
fun localProperty(name: String): String = localProperties.getProperty(name) ?: ""

android {
    namespace = "com.future.settings"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.future.settings"
        minSdk = 31
        targetSdk = 31
        // מספר גרסה עולה מה-CI (release-apks.yml), כדי שכל התקנה ועדכון OTA יהיו שדרוג. בבנייה אחרת: 1
        versionCode = System.getenv("FUTUREOS_VERSION_CODE")?.toIntOrNull()?.takeIf { it > 0 } ?: 1
        versionName = "beta"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // כתובת בסיס השרת (גיבוי לערך ב-ro.futureos.api_base). ריקה = אין רישום.
        buildConfigField("String", "FUTURE_API_BASE", "\"${localProperty("future.api.base")}\"")
        // המפתח הציבורי (SPKI, base64) שבודק את חתימת ה-manifest של העדכונים. ריק = מנוע העדכונים כבוי.
        // יוצרים זוג מפתחות ב-server/feedback/scripts/update-keys.mjs.
        val updatePubkey = localProperty("future.update.pubkey").filter { it.isLetterOrDigit() || it in "+/=" }
        buildConfigField("String", "FUTURE_UPDATE_PUBKEY", "\"$updatePubkey\"")
        // אתר ההפצה ב-Render (render.yaml): כתובת ומפתח ציבורי, מהקבצים dist-base.txt ו-dist-pubkey.txt
        // שליד הפרויקט. משמש לעדכונים כשאין שרת FutureOS. ריק = כבוי.
        fun repoText(name: String): String =
            rootProject.file(name).takeIf { it.exists() }?.readText()?.trim().orEmpty()
        val distBase = localProperty("future.dist.base").ifBlank { repoText("dist-base.txt") }
            .takeIf { Regex("^https://[a-z0-9.-]+(/[A-Za-z0-9._/-]*)?$").matches(it) }.orEmpty().trimEnd('/')
        val distPubkey = localProperty("future.dist.pubkey").ifBlank { repoText("dist-pubkey.txt") }
            .filter { it.isLetterOrDigit() || it in "+/=" }
        buildConfigField("String", "FUTURE_DIST_BASE", "\"$distBase\"")
        buildConfigField("String", "FUTURE_DIST_PUBKEY", "\"$distPubkey\"")
    }

    signingConfigs {
        if (keystoreProperties.getProperty("storeFile") != null) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8 היה מכובה בכל 27 האפליקציות ולא היה שום proguard-rules.pro
            // במאגר - כלומר לא הייתה דרך לייצר APK מוקטן וחתום להפצה, על
            // מכשיר שהאחסון בו כבר עמוס.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // בלי keystore.properties החתימה נופלת למפתח ה-debug של המחשב הזה,
            // ולא לבנייה לא-חתומה: זה מה שמאפשר להתקין release על המכשיר מעל
            // התקנת debug קיימת (אותה חתימה - בלי הסרה ובלי לאבד נתונים). על
            // המכשיר רץ release ולא debug כי debug של Compose איטי פי כמה: בלי
            // R8, ו-debuggable מבטל את הקומפילציה מראש של ART.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    // המכשיר הוא Android 12 (API 31) ו-targetSdk 31 בכוונה. ExpiredTargetSdkVersion
    // הוא כלל של Google Play, לא של אנדרואיד - האפליקציות מותקנות ישירות ולא
    // עוברות דרך Play - והוא הכלל היחיד שחוסם את בניית ה-release.
    lint {
        disable += "ExpiredTargetSdkVersion"
        // lintVital רץ בכל בניית release ומוסיף דקה לכל אפליקציה; ב-Assistant
        // וב-Messages הוא גם קורס על באג פנימי של lint (נתיב עם תווים לא
        // חוקיים ב-Windows) ומפיל את הבנייה. lint מלא עדיין זמין ב-./gradlew lint.
        checkReleaseBuilds = false
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":sharedkeypadnav"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}