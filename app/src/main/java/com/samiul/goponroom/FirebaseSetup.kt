package com.samiul.goponroom

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.json.JSONObject

/** Initializes Firebase manually from assets/google-services.json. */
object FirebaseSetup {

    fun init(context: Context): String? {
        if (FirebaseApp.getApps(context).isNotEmpty()) return null
        return try {
            val jsonText = context.assets.open("google-services.json")
                .bufferedReader().use { it.readText() }
            val root = JSONObject(jsonText)
            val projectInfo = root.getJSONObject("project_info")
            val projectId = projectInfo.getString("project_id")
            val senderId = projectInfo.getString("project_number")
            // Pick the client entry for this package if present.
            val clients = root.getJSONArray("client")
            var client = clients.getJSONObject(0)
            for (i in 0 until clients.length()) {
                val c = clients.getJSONObject(i)
                val pkg = c.getJSONObject("client_info")
                    .optJSONObject("android_client_info")?.optString("package_name")
                if (pkg == context.packageName) { client = c; break }
            }
            val appId = client.getJSONObject("client_info").getString("mobilesdk_app_id")
            val apiKey = client.getJSONArray("api_key").getJSONObject(0).getString("current_key")
            val options = FirebaseOptions.Builder()
                .setApplicationId(appId)
                .setApiKey(apiKey)
                .setProjectId(projectId)
                .setGcmSenderId(senderId)
                .build()
            FirebaseApp.initializeApp(context, options)
            null
        } catch (e: Exception) {
            "Firebase init failed: ${e.message}"
        }
    }
}
