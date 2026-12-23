package com.warrio.app

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions

class EmulatorApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Never reuse a Firebase instance configured for a cloud project.
        check(FirebaseApp.getApps(this).isEmpty())
        val options = FirebaseOptions.Builder()
            .setProjectId("demo-warranty-issuance")
            .setApplicationId("1:1234567890:android:1234567890abcdef")
            // Functions checks the format even for a demo project. This is a dummy value.
            .setApiKey("A" + "0".repeat(38))
            .build()
        val app = FirebaseApp.initializeApp(this, options)
        FirebaseAuth.getInstance(app).useEmulator(HOST, 9099)
        FirebaseFirestore.getInstance(app).useEmulator(HOST, 8080)
        FirebaseFunctions.getInstance(app).useEmulator(HOST, 5001)
    }

    private companion object {
        const val HOST = "10.0.2.2"
    }
}
