import groovy.json.JsonSlurper

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Firebase settings come from google-services.json: either the GOOGLE_SERVICES_JSON
// environment variable (GitHub secret) or a local app/google-services.json file.
// Without them the app still builds and shows a "setup needed" screen.
val pkg = "com.drgenius.courses"
val gsText: String? = System.getenv("GOOGLE_SERVICES_JSON")?.takeIf { it.isNotBlank() }
    ?: file("google-services.json").takeIf { it.exists() }?.readText()

var fbApiKey = ""
var fbAppId = ""
var fbProject = ""
var fbBucket = ""
if (gsText != null) {
    val j = JsonSlurper().parseText(gsText) as Map<*, *>
    val info = j["project_info"] as Map<*, *>
    fbProject = info["project_id"] as String
    fbBucket = (info["storage_bucket"] as? String) ?: ""
    val clients = (j["client"] as List<*>).map { it as Map<*, *> }
    val client = clients.firstOrNull {
        val ci = it["client_info"] as Map<*, *>
        (ci["android_client_info"] as Map<*, *>)["package_name"] == pkg
    } ?: clients.first()
    fbAppId = (client["client_info"] as Map<*, *>)["mobilesdk_app_id"] as String
    fbApiKey = ((client["api_key"] as List<*>).first() as Map<*, *>)["current_key"] as String
}
val teacherEmail = (System.getenv("TEACHER_EMAIL") ?: (findProperty("teacherEmail") as String?) ?: "").trim()

fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

// Optional stable signing key (SIGNING_KEY_FILE), so new versions install over old ones.
val signingFile = System.getenv("SIGNING_KEY_FILE")?.let { file(it) }?.takeIf { it.exists() }

android {
    namespace = pkg
    compileSdk = 34
    defaultConfig {
        applicationId = pkg
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        buildConfigField("String", "FB_API_KEY", q(fbApiKey))
        buildConfigField("String", "FB_APP_ID", q(fbAppId))
        buildConfigField("String", "FB_PROJECT_ID", q(fbProject))
        buildConfigField("String", "FB_BUCKET", q(fbBucket))
        buildConfigField("String", "TEACHER_EMAIL", q(teacherEmail))
    }
    signingConfigs {
        if (signingFile != null) {
            create("stable") {
                storeFile = signingFile
                storePassword = "drcourse-key"
                keyAlias = "drcourse"
                keyPassword = "drcourse-key"
            }
        }
    }
    buildTypes {
        debug { if (signingFile != null) signingConfig = signingConfigs.getByName("stable") }
        release { isMinifyEnabled = false }
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")
    implementation(platform("com.google.firebase:firebase-bom:33.1.2"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-storage")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
}
