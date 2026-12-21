package com.kiosk.launcher.sync

import android.app.Activity
import android.content.Context
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CredentialManagerCallback
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.gms.tasks.Tasks
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import java.util.concurrent.Executors

/**
 * Client-side Firebase Authentication (Google Sign-In via Credential Manager + Email/Password)
 * and Cloud Firestore synchronization for Ironclax OS.
 *
 * Strictly uses project `ironclaxos` and database `ai-studio-ironclax-767a50d9-b58b-47b6-ade8-38c3a8390426` from `res/values/cloud_config.xml`.
 * When unconfigured (placeholder API key), signed out, or offline, every operation no-ops cleanly
 * so the local-first kiosk mode keeps working with zero interruptions.
 */
object CloudSyncManager {

    private const val TAG = "CloudSyncManager"
    private const val FIREBASE_APP_NAME = "ironclaxos-client"

    private val syncExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    data class SyncResult(
        val success: Boolean,
        val message: String,
        val pulledRemotePolicy: Boolean = false
    )

    fun isConfigured(context: Context): Boolean {
        val apiKey = context.getString(R.string.firebase_api_key).trim()
        val projectId = context.getString(R.string.firebase_project_id).trim()
        val appId = context.getString(R.string.firebase_app_id).trim()
        return apiKey.isNotEmpty() &&
            !apiKey.startsWith("PASTE_") &&
            projectId.isNotEmpty() &&
            appId.isNotEmpty()
    }

    fun isGoogleSignInConfigured(context: Context): Boolean {
        if (!isConfigured(context)) return false
        val clientId = context.getString(R.string.firebase_google_web_client_id).trim()
        return clientId.isNotEmpty() &&
            !clientId.startsWith("PASTE_") &&
            !clientId.startsWith("AIza") &&
            clientId.endsWith(".apps.googleusercontent.com")
    }

    @Synchronized
    fun getFirebaseApp(context: Context): FirebaseApp? {
        if (!isConfigured(context)) return null
        val existing = FirebaseApp.getApps(context.applicationContext)
            .firstOrNull { it.name == FIREBASE_APP_NAME || it.name == FirebaseApp.DEFAULT_APP_NAME }
        if (existing != null) return existing

        val options = FirebaseOptions.Builder()
            .setApiKey(context.getString(R.string.firebase_api_key).trim())
            .setApplicationId(context.getString(R.string.firebase_app_id).trim())
            .setProjectId(context.getString(R.string.firebase_project_id).trim())
            .setStorageBucket(context.getString(R.string.firebase_storage_bucket).trim())
            .build()
        return runCatching {
            FirebaseApp.initializeApp(context.applicationContext, options, FIREBASE_APP_NAME)
        }.onFailure {
            Log.w(TAG, "Failed to initialize FirebaseApp: ${it.message}")
        }.getOrNull()
    }

    fun getAuth(context: Context): FirebaseAuth? {
        val app = getFirebaseApp(context) ?: return null
        return runCatching { FirebaseAuth.getInstance(app) }.getOrNull()
    }

    fun getFirestore(context: Context): FirebaseFirestore? {
        val app = getFirebaseApp(context) ?: return null
        val databaseId = context.getString(R.string.firebase_database_id).trim()
            .ifEmpty { "ai-studio-ironclax-767a50d9-b58b-47b6-ade8-38c3a8390426" }
        return runCatching { FirebaseFirestore.getInstance(app, databaseId) }.getOrNull()
    }

    fun currentUser(context: Context): FirebaseUser? = getAuth(context)?.currentUser

    fun isSignedIn(context: Context): Boolean = currentUser(context) != null

    /**
     * Google Sign-In using AndroidX Credential Manager + Google Identity Services.
     */
    fun signInWithGoogle(
        activity: Activity,
        onComplete: (SyncResult) -> Unit
    ) {
        val auth = getAuth(activity)
        if (auth == null) {
            postResult(onComplete, SyncResult(false, activity.getString(R.string.cloud_err_api_key_missing)))
            return
        }
        val webClientId = activity.getString(R.string.firebase_google_web_client_id).trim()
        if (webClientId.isEmpty() ||
            webClientId.startsWith("PASTE_") ||
            webClientId.startsWith("AIza") ||
            !webClientId.endsWith(".apps.googleusercontent.com")
        ) {
            postResult(onComplete, SyncResult(false, activity.getString(R.string.cloud_err_web_client_id_missing)))
            return
        }

        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(false)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        val credentialManager = CredentialManager.create(activity)
        credentialManager.getCredentialAsync(
            activity,
            request,
            CancellationSignal(),
            syncExecutor,
            object : CredentialManagerCallback<GetCredentialResponse, GetCredentialException> {
                override fun onResult(result: GetCredentialResponse) {
                    val cred = result.credential
                    if (cred is CustomCredential &&
                        cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                    ) {
                        val googleToken = runCatching {
                            GoogleIdTokenCredential.createFrom(cred.data)
                        }.getOrNull()
                        val idToken = googleToken?.idToken
                        if (idToken.isNullOrBlank()) {
                            postResult(
                                onComplete,
                                SyncResult(false, activity.getString(R.string.cloud_err_google_token))
                            )
                            return
                        }
                        val firebaseCred = GoogleAuthProvider.getCredential(idToken, null)
                        auth.signInWithCredential(firebaseCred)
                            .addOnSuccessListener {
                                KioskPreferences(activity).cloudAccountEmail =
                                    it.user?.email ?: KioskPreferences(activity).cloudAccountEmail
                                syncAllNow(activity, reason = "google_signin", onComplete = onComplete)
                            }
                            .addOnFailureListener { err ->
                                val msg = err.localizedMessage
                                    ?: activity.getString(R.string.cloud_err_signin_failed)
                                KioskPreferences(activity).cloudLastError = msg
                                postResult(onComplete, SyncResult(false, msg))
                            }
                    } else {
                        postResult(
                            onComplete,
                            SyncResult(false, activity.getString(R.string.cloud_err_google_token))
                        )
                    }
                }

                override fun onError(e: GetCredentialException) {
                    val msg = e.localizedMessage
                        ?: activity.getString(R.string.cloud_err_signin_failed)
                    KioskPreferences(activity).cloudLastError = msg
                    postResult(onComplete, SyncResult(false, msg))
                }
            }
        )
    }

    /**
     * Email / Password sign-in or account creation.
     */
    fun signInWithEmail(
        context: Context,
        email: String,
        password: String,
        createAccount: Boolean,
        onComplete: (SyncResult) -> Unit
    ) {
        val auth = getAuth(context)
        if (auth == null) {
            postResult(onComplete, SyncResult(false, context.getString(R.string.cloud_err_api_key_missing)))
            return
        }
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty() || !cleanEmail.contains("@") || password.length < 6) {
            postResult(onComplete, SyncResult(false, context.getString(R.string.cloud_err_invalid_credentials)))
            return
        }

        val task = if (createAccount) {
            auth.createUserWithEmailAndPassword(cleanEmail, password)
        } else {
            auth.signInWithEmailAndPassword(cleanEmail, password)
        }
        task.addOnSuccessListener { result ->
            KioskPreferences(context).cloudAccountEmail = result.user?.email ?: cleanEmail
            syncAllNow(context, reason = "email_signin", onComplete = onComplete)
        }.addOnFailureListener { err ->
            val msg = err.localizedMessage ?: context.getString(R.string.cloud_err_signin_failed)
            KioskPreferences(context).cloudLastError = msg
            postResult(onComplete, SyncResult(false, msg))
        }
    }

    /**
     * Signs out locally and clears Credential Manager active selection. Safe when offline or unconfigured.
     */
    fun signOut(context: Context, onComplete: (() -> Unit)? = null) {
        runCatching {
            val prefs = KioskPreferences(context)
            prefs.cloudAccountEmail = ""
            prefs.cloudLastError = ""
            if (!isConfigured(context)) {
                if (onComplete != null) mainHandler.post(onComplete)
                return
            }
            getAuth(context)?.signOut()
            CredentialManager.create(context).clearCredentialStateAsync(
                ClearCredentialStateRequest(),
                CancellationSignal(),
                syncExecutor,
                object : CredentialManagerCallback<Void?, ClearCredentialException> {
                    override fun onResult(result: Void?) {
                        if (onComplete != null) mainHandler.post(onComplete)
                    }

                    override fun onError(e: ClearCredentialException) {
                        if (onComplete != null) mainHandler.post(onComplete)
                    }
                }
            )
        }.onFailure {
            if (onComplete != null) mainHandler.post(onComplete)
        }
    }

    /**
     * Background non-blocking sync trigger invoked by workers or policy updates.
     */
    fun syncIfSignedInBackground(context: Context, reason: String = "background") {
        if (!isConfigured(context)) return
        if (currentUser(context) == null) return
        syncAllNow(context.applicationContext, reason = reason, onComplete = null)
    }

    /**
     * Synchronizes parent `/users/{uid}`, `/users/{uid}/private/profile`,
     * `/users/{uid}/devices/{deviceId}`, and `/users/{uid}/selfImprovement/state`.
     */
    fun syncAllNow(
        context: Context,
        reason: String = "manual",
        onComplete: ((SyncResult) -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        syncExecutor.execute {
            val prefs = KioskPreferences(appCtx)
            val auth = getAuth(appCtx)
            val db = getFirestore(appCtx)
            val user = auth?.currentUser

            if (auth == null || db == null) {
                postOptionalResult(onComplete, SyncResult(false, appCtx.getString(R.string.cloud_err_api_key_missing)))
                return@execute
            }
            if (user == null) {
                postOptionalResult(onComplete, SyncResult(false, appCtx.getString(R.string.cloud_status_signed_out)))
                return@execute
            }

            try {
                val uid = user.uid
                val nowMs = System.currentTimeMillis()
                val displayName = (user.displayName ?: user.email?.substringBefore('@') ?: "Ironclax Operator")
                    .trim()
                    .ifEmpty { "Ironclax Operator" }
                    .take(80)
                val email = (user.email ?: "").trim().take(254)
                val providerIds = user.providerData
                    .mapNotNull { it.providerId.takeIf { pid -> pid.isNotBlank() && pid != "firebase" } }
                    .distinct()

                val userRef = db.collection("users").document(uid)
                val profileRef = userRef.collection("private").document("profile")
                val deviceId = prefs.cloudDeviceId
                val deviceRef = userRef.collection("devices").document(deviceId)
                val selfImpRef = userRef.collection("selfImprovement").document("state")

                // 1. Ensure parent /users/{uid} exists before subcollections (required by hasValidParentUser)
                val userSnap = runCatching { Tasks.await(userRef.get(Source.SERVER)) }
                    .getOrElse { Tasks.await(userRef.get()) }
                if (!userSnap.exists()) {
                    Tasks.await(userRef.set(CloudSyncMapper.buildUserAccountPayload(uid, displayName, nowMs)))
                } else {
                    Tasks.await(
                        userRef.update(
                            mapOf(
                                "displayName" to displayName,
                                "updatedAtMs" to nowMs
                            )
                        )
                    )
                }

                // 2. Ensure /users/{uid}/private/profile
                val profileSnap = runCatching { Tasks.await(profileRef.get(Source.SERVER)) }
                    .getOrElse { Tasks.await(profileRef.get()) }
                if (!profileSnap.exists()) {
                    Tasks.await(profileRef.set(CloudSyncMapper.buildPrivateProfilePayload(uid, email, providerIds, nowMs)))
                } else {
                    Tasks.await(
                        profileRef.update(
                            mapOf(
                                "email" to email,
                                "providerIds" to providerIds,
                                "updatedAtMs" to nowMs
                            )
                        )
                    )
                }

                val policy = DevicePolicyHelper(appCtx)
                val repo = SelfImprovementRepository(appCtx)
                var pulledRemote = false

                // 3. Check if web console wrote a strictly newer policy before pushing local snapshot
                val lastSynced = prefs.cloudLastSyncedAtMs
                val remoteDeviceSnap = runCatching { Tasks.await(deviceRef.get(Source.SERVER)) }.getOrNull()
                if (remoteDeviceSnap != null && remoteDeviceSnap.exists()) {
                    val data = remoteDeviceSnap.data
                    if (data != null && CloudSyncMapper.applyRemoteDevicePolicyIfNewer(prefs, data, lastSynced)) {
                        pulledRemote = true
                        runCatching { policy.applyPolicy() }
                    }
                }

                val remoteSelfSnap = runCatching { Tasks.await(selfImpRef.get(Source.SERVER)) }.getOrNull()
                if (remoteSelfSnap != null && remoteSelfSnap.exists()) {
                    val data = remoteSelfSnap.data
                    if (data != null && CloudSyncMapper.applyRemoteSelfImprovementIfNewer(prefs, repo, data, lastSynced)) {
                        pulledRemote = true
                    }
                }

                // 4. Push strict canonical snapshots
                val devicePayload = CloudSyncMapper.buildDevicePolicyPayload(appCtx, uid, prefs, policy, nowMs = nowMs)
                Tasks.await(deviceRef.set(devicePayload))

                val selfPayload = CloudSyncMapper.buildSelfImprovementPayload(uid, prefs, repo, nowMs = nowMs)
                Tasks.await(selfImpRef.set(selfPayload))

                prefs.cloudAccountEmail = email
                prefs.cloudLastSyncedAtMs = nowMs
                if (pulledRemote) {
                    prefs.cloudLastPulledAtMs = nowMs
                }
                prefs.cloudLastError = ""

                val okMsg = if (pulledRemote) {
                    appCtx.getString(R.string.cloud_sync_success_pulled)
                } else {
                    appCtx.getString(R.string.cloud_sync_success)
                }
                Log.d(TAG, "Cloud sync completed ($reason), pulledRemote=$pulledRemote")
                postOptionalResult(onComplete, SyncResult(true, okMsg, pulledRemote))
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Cloud sync failed"
                prefs.cloudLastError = msg.take(240)
                Log.w(TAG, "Cloud sync failed ($reason): $msg")
                postOptionalResult(onComplete, SyncResult(false, msg))
            }
        }
    }

    private fun postResult(callback: (SyncResult) -> Unit, result: SyncResult) {
        mainHandler.post { callback(result) }
    }

    private fun postOptionalResult(callback: ((SyncResult) -> Unit)?, result: SyncResult) {
        if (callback != null) mainHandler.post { callback(result) }
    }
}
