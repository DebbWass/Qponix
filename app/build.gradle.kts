import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
}

// סכמות Room מיוצאות ונשמרות בגיט (app/schemas/<db>/<version>.json) — בסיס לבדיקות מיגרציה עתידיות
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// חתימת release: הפרטים נקראים מ-keystore.properties בשורש הפרויקט (לא נכנס לגיט — ראה .gitignore).
// בלי הקובץ, assembleRelease בונה APK לא חתום. הוראות: docs/RELEASE.md
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}

android {
    namespace = "com.cupons.sms"
    // Android 16 (API 36). מותקנת פלטפורמת android-36.1 — לכן גרסה משנית 1.
    compileSdk = 36
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "com.cupons.sms"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // שפת אפליקציה לפי בחירה (עברית / אנגלית): ב-App Bundle Play מפצל משאבים לפי שפת המכשיר,
    // ואז משתמש בטלפון עברי שבוחר English לא היה מקבל את משאבי האנגלית. שתי השפות קטנות — בלי פיצול.
    bundle {
        language {
            enableSplit = false
        }
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true   // מונע RuntimeException מ-android.util.Log בטסטים
            isIncludeAndroidResources = true // נדרש ל-Robolectric (גישה למשאבים)
        }
    }
}

// שם קובץ הפלט: Qponix-<גרסה>-release.apk (נוח להעלאה ל-GitHub Releases)
base {
    archivesName = "Qponix-${android.defaultConfig.versionName}"
}

dependencies {
    // ─── Compose BOM ───
    val composeBom = platform(libs.compose.bom)
    implementation(composeBom)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)

    // ─── Activity & Lifecycle ───
    implementation(libs.activity.compose)
    // Per-app language (AppCompatDelegate.setApplicationLocales) — גם ב-API 26–32
    implementation(libs.appcompat)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)

    // ─── Navigation ───
    implementation(libs.navigation.compose)

    // ─── Room (Database) ───
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // ─── Hilt (Dependency Injection) ───
    implementation(libs.hilt.android)
    ksp(libs.hilt.android.compiler)
    implementation(libs.hilt.navigation.compose)

    // ─── Coroutines ───
    implementation(libs.coroutines.android)

    // ─── DataStore (preferences) ───
    implementation(libs.datastore.preferences)

    // ─── Core ───
    implementation(libs.core.ktx)

    // ─── WorkManager (התראות תזמון + גיבוי) ───
    implementation(libs.work.runtime.ktx)
    implementation(libs.hilt.work)
    ksp(libs.hilt.compiler)

    // ─── Unit Testing (JVM — כולל Robolectric, ללא צורך במכשיר) ───
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.room.testing)
    testImplementation(libs.robolectric)
    testImplementation(libs.mockk)
    testImplementation(libs.androidx.test.core.ktx)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.androidx.test.junit.ktx)
    testImplementation(libs.work.testing)

    // ─── Instrumented Testing (מכשיר/אמולטור) ───
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(composeBom)
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
