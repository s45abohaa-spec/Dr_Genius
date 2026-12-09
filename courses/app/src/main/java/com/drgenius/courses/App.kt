package com.drgenius.courses

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        configured = BuildConfig.FB_API_KEY.isNotEmpty() && BuildConfig.FB_APP_ID.isNotEmpty() &&
            BuildConfig.FB_PROJECT_ID.isNotEmpty() && BuildConfig.FB_BUCKET.isNotEmpty() &&
            BuildConfig.TEACHER_EMAIL.isNotEmpty()
        if (configured && FirebaseApp.getApps(this).isEmpty()) {
            FirebaseApp.initializeApp(
                this,
                FirebaseOptions.Builder()
                    .setApiKey(BuildConfig.FB_API_KEY)
                    .setApplicationId(BuildConfig.FB_APP_ID)
                    .setProjectId(BuildConfig.FB_PROJECT_ID)
                    .setStorageBucket(BuildConfig.FB_BUCKET)
                    .build()
            )
        }
    }

    companion object {
        var configured = false
    }
}
