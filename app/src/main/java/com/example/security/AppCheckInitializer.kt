package com.example.security

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

// Authoritative App Check contract keys expected by Firebase SDK and runtime harness
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

object AppCheckStatus {
    @Volatile
    var isConfigured: Boolean = false
        internal set

    @Volatile
    var providerMode: String = "Initializing"
        internal set

    @Volatile
    var lastError: String? = null
        internal set
}

/**
 * Configures Firebase App Check before any UI rendering, ViewModel initialization, or Firebase AI calls.
 * - Debug builds: persists FIREBASE_APPCHECK_DEBUG_TOKEN synchronously via .commit() and installs DebugAppCheckProviderFactory.
 * - Release builds: safely resolves recaptcha_site_key and installs RecaptchaAppCheckProviderFactory.
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            try {
                FirebaseApp.initializeApp(context)
            } catch (e: Exception) {
                Log.w(TAG, "FirebaseApp initialization skipped (google-services.json not provisioned): ${e.message}")
                AppCheckStatus.isConfigured = false
                AppCheckStatus.providerMode = "Not Initialized (No Firebase)"
                AppCheckStatus.lastError = e.localizedMessage
                return
            }
        }

        if (FirebaseApp.getApps(context).isEmpty()) {
            AppCheckStatus.isConfigured = false
            AppCheckStatus.providerMode = "Not Initialized"
            return
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Synchronous commit() ensures the debug secret is flushed before DebugAppCheckProviderFactory reads it
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret persisted synchronously.")
            } else {
                Log.w(TAG, "No debug token extra supplied in launch Intent; relying on stored/generated debug token.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            AppCheckStatus.isConfigured = true
            AppCheckStatus.providerMode = "Debug App Check Provider"
            AppCheckStatus.lastError = null
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    AppCheckStatus.isConfigured = true
                    AppCheckStatus.providerMode = "reCAPTCHA Enterprise (Release)"
                    AppCheckStatus.lastError = null
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    AppCheckStatus.isConfigured = false
                    AppCheckStatus.providerMode = "Missing Site Key"
                    AppCheckStatus.lastError = "recaptcha_site_key resource string is blank."
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                AppCheckStatus.isConfigured = false
                AppCheckStatus.providerMode = "Missing Site Key Resource"
                AppCheckStatus.lastError = "recaptcha_site_key string resource not found."
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        AppCheckStatus.isConfigured = false
        AppCheckStatus.providerMode = "Error"
        AppCheckStatus.lastError = e.localizedMessage ?: "App Check initialization failed"
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
