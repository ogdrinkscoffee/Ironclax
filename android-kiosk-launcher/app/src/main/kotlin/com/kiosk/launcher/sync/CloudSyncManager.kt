package com.kiosk.launcher.sync

import android.app.Activity
import android.content.Context
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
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
import com.kiosk.launcher.diagnostics.AppFailure
import com.kiosk.launcher.diagnostics.AppResult
import com.kiosk.launcher.diagnostics.DiagnosticRingBuffer
import com.kiosk.launcher.diagnostics.ErrorCode
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Client-side Firebase Authentication (Google Sign-In via Credential Manager + Email/Password)
 * and Cloud Firestore synchronization for Ironclax OS.
 *
 * Strictly uses project `ironclaxos` and database `ai-studio-ironclax-767a50d9-b58b-47b6-ade8-38c3a8390426` from `res/values/cloud_config.xml`.
 * Hardened with explicit timeouts, bounded exponential backoff with jitter, idempotency keys,
 * pre-overwrite snapshot backups, and non-destructive conflict quarantine.
 */
object CloudSyncManager {

    private const val TAG = DiagnosticRingBuffer.TAG_SYNC
    private const val FIREBASE_APP_NAME = "ironclaxos-client"
    private const val READ_TIMEOUT_MS = 15_000L
    private const val WRITE_TIMEOUT_MS = 20_000L

    private val syncExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ironclax-cloud-sync").apply { isDaemon = true }
    }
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
        return try {
            FirebaseApp.initializeApp(context.applicationContext, options, FIREBASE_APP_NAME)
        } catch (e: Exception) {
            DiagnosticRingBuffer.recordError(
                context,
                AppFailure(
                    code = ErrorCode.UNEXPECTED,
                    tag = TAG,
                    message = "Failed initializing FirebaseApp",
                    causeName = e.javaClass.simpleName
                )
            )
            null
        }
    }

    fun getAuth(context: Context): FirebaseAuth? {
        val app = getFirebaseApp(context) ?: return null
        return try {
            FirebaseAuth.getInstance(app)
        } catch (e: Exception) {
            DiagnosticRingBuffer.recordError(
                context,
                AppFailure(
                    code = ErrorCode.UNEXPECTED,
                    tag = TAG,
                    message = "Failed acquiring FirebaseAuth",
                    causeName = e.javaClass.simpleName
                )
            )
            null
        }
    }

    fun getFirestore(context: Context): FirebaseFirestore? {
        val app = getFirebaseApp(context) ?: return null
        val databaseId = context.getString(R.string.firebase_database_id).trim()
            .ifEmpty { "ai-studio-ironclax-767a50d9-b58b-47b6-ade8-38c3a8390426" }
        return try {
            FirebaseFirestore.getInstance(app, databaseId)
        } catch (e: Exception) {
            DiagnosticRingBuffer.recordError(
                context,
                AppFailure(
                    code = ErrorCode.UNEXPECTED,
                    tag = TAG,
                    message = "Failed acquiring FirebaseFirestore",
                    causeName = e.javaClass.simpleName
                )
            )
            null
        }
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
                        val googleToken = try {
                            GoogleIdTokenCredential.createFrom(cred.data)
                        } catch (e: Exception) {
                            DiagnosticRingBuffer.recordError(
                                activity,
                                AppFailure(
                                    code = ErrorCode.SCHEMA_MISMATCH,
                                    tag = TAG,
                                    message = "Invalid Google ID token bundle",
                                    causeName = e.javaClass.simpleName
                                )
                            )
                            null
                        }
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
                            .addOnSuccessListener(syncExecutor) {
                                KioskPreferences(activity.applicationContext).cloudAccountEmail =
                                    it.user?.email ?: KioskPreferences(activity.applicationContext).cloudAccountEmail
                                syncAllNow(activity.applicationContext, reason = "google_signin", onComplete = onComplete)
                            }
                            .addOnFailureListener(syncExecutor) { err ->
                                val msg = err.localizedMessage
                                    ?: activity.getString(R.string.cloud_err_signin_failed)
                                KioskPreferences(activity.applicationContext).cloudLastError = msg.take(240)
                                DiagnosticRingBuffer.recordError(
                                    activity,
                                    AppFailure(
                                        code = ErrorCode.PERMISSION_DENIED,
                                        tag = TAG,
                                        message = "Google sign-in failed",
                                        causeName = err.javaClass.simpleName
                                    )
                                )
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
                    KioskPreferences(activity.applicationContext).cloudLastError = msg.take(240)
                    DiagnosticRingBuffer.recordError(
                        activity,
                        AppFailure(
                            code = ErrorCode.CANCELLED,
                            tag = TAG,
                            message = "CredentialManager sign-in error",
                            causeName = e.javaClass.simpleName
                        )
                    )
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
        val appCtx = context.applicationContext
        val auth = getAuth(appCtx)
        if (auth == null) {
            postResult(onComplete, SyncResult(false, appCtx.getString(R.string.cloud_err_api_key_missing)))
            return
        }
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty() || !cleanEmail.contains("@") || password.length < 6) {
            postResult(onComplete, SyncResult(false, appCtx.getString(R.string.cloud_err_invalid_credentials)))
            return
        }

        val task = if (createAccount) {
            auth.createUserWithEmailAndPassword(cleanEmail, password)
        } else {
            auth.signInWithEmailAndPassword(cleanEmail, password)
        }
        task.addOnSuccessListener(syncExecutor) { result ->
            KioskPreferences(appCtx).cloudAccountEmail = result.user?.email ?: cleanEmail
            syncAllNow(appCtx, reason = "email_signin", onComplete = onComplete)
        }.addOnFailureListener(syncExecutor) { err ->
            val msg = err.localizedMessage ?: appCtx.getString(R.string.cloud_err_signin_failed)
            KioskPreferences(appCtx).cloudLastError = msg.take(240)
            DiagnosticRingBuffer.recordError(
                appCtx,
                AppFailure(
                    code = ErrorCode.PERMISSION_DENIED,
                    tag = TAG,
                    message = "Email auth failed",
                    causeName = err.javaClass.simpleName
                )
            )
            postResult(onComplete, SyncResult(false, msg))
        }
    }

    /**
     * Signs out locally and clears Credential Manager active selection. Safe when offline or unconfigured.
     */
    fun signOut(context: Context, onComplete: (() -> Unit)? = null) {
        val appCtx = context.applicationContext
        syncExecutor.execute {
            try {
                val prefs = KioskPreferences(appCtx)
                prefs.cloudAccountEmail = ""
                prefs.cloudLastError = ""
                if (!isConfigured(appCtx)) {
                    if (onComplete != null) mainHandler.post(onComplete)
                    return@execute
                }
                getAuth(appCtx)?.signOut()
                CredentialManager.create(appCtx).clearCredentialStateAsync(
                    ClearCredentialStateRequest(),
                    CancellationSignal(),
                    syncExecutor,
                    object : CredentialManagerCallback<Void?, ClearCredentialException> {
                        override fun onResult(result: Void?) {
                            if (onComplete != null) mainHandler.post(onComplete)
                        }

                        override fun onError(e: ClearCredentialException) {
                            DiagnosticRingBuffer.recordError(
                                appCtx,
                                AppFailure(
                                    code = ErrorCode.UNEXPECTED,
                                    tag = TAG,
                                    message = "CredentialManager clear state error",
                                    causeName = e.javaClass.simpleName
                                )
                            )
                            if (onComplete != null) mainHandler.post(onComplete)
                        }
                    }
                )
            } catch (e: Exception) {
                DiagnosticRingBuffer.recordError(
                    appCtx,
                    AppFailure(
                        code = ErrorCode.UNEXPECTED,
                        tag = TAG,
                        message = "Sign-out failed",
                        causeName = e.javaClass.simpleName
                    )
                )
                if (onComplete != null) mainHandler.post(onComplete)
            }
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
     * Uses explicit timeouts, idempotency keys, version checks, pre-overwrite snapshot backups,
     * and non-destructive conflict quarantine.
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

            val nowMs = System.currentTimeMillis()
            val queueSnapshot = (SyncQueueStore.loadEntries(appCtx) as? AppResult.Ok)?.value.orEmpty()
            val isManual = reason == "manual" || reason.endsWith("signin")
            val deviceEntry = queueSnapshot[SyncQueueStore.RECORD_DEVICE_POLICY]
            val selfEntry = queueSnapshot[SyncQueueStore.RECORD_SELF_IMPROVEMENT]

            if (!isManual) {
                val deviceBlocked = deviceEntry != null &&
                    deviceEntry.state == SyncQueueState.PENDING &&
                    !SyncQueueStore.isRetryEligible(deviceEntry, nowMs)
                val selfBlocked = selfEntry != null &&
                    selfEntry.state == SyncQueueState.PENDING &&
                    !SyncQueueStore.isRetryEligible(selfEntry, nowMs)
                if (deviceBlocked && selfBlocked) {
                    DiagnosticRingBuffer.recordEvent(
                        appCtx,
                        tag = TAG,
                        code = "SYNC_BACKOFF_SKIP",
                        message = "reason=$reason skipped while awaiting backoff window"
                    )
                    return@execute
                }
            }

            val deviceCorrelation = deviceEntry?.idempotencyKey
                ?: SyncQueueStore.newIdempotencyKey(SyncQueueStore.RECORD_DEVICE_POLICY)
            val selfCorrelation = selfEntry?.idempotencyKey
                ?: SyncQueueStore.newIdempotencyKey(SyncQueueStore.RECORD_SELF_IMPROVEMENT)

            try {
                val uid = user.uid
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

                // 1. Ensure parent /users/{uid} exists with bounded timeout
                val userSnap = try {
                    Tasks.await(userRef.get(Source.SERVER), READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                } catch (e: Exception) {
                    DiagnosticRingBuffer.recordError(
                        appCtx,
                        classifyFailure(e, "user_doc_server_read_fallback_cache", deviceCorrelation)
                    )
                    Tasks.await(userRef.get(), READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                }
                if (!userSnap.exists()) {
                    Tasks.await(
                        userRef.set(CloudSyncMapper.buildUserAccountPayload(uid, displayName, nowMs)),
                        WRITE_TIMEOUT_MS,
                        TimeUnit.MILLISECONDS
                    )
                } else {
                    Tasks.await(
                        userRef.update(
                            mapOf(
                                "displayName" to displayName,
                                "updatedAtMs" to nowMs
                            )
                        ),
                        WRITE_TIMEOUT_MS,
                        TimeUnit.MILLISECONDS
                    )
                }

                // 2. Ensure /users/{uid}/private/profile
                val profileSnap = try {
                    Tasks.await(profileRef.get(Source.SERVER), READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                } catch (e: Exception) {
                    DiagnosticRingBuffer.recordError(
                        appCtx,
                        classifyFailure(e, "profile_doc_server_read_fallback_cache", deviceCorrelation)
                    )
                    Tasks.await(profileRef.get(), READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                }
                if (!profileSnap.exists()) {
                    Tasks.await(
                        profileRef.set(CloudSyncMapper.buildPrivateProfilePayload(uid, email, providerIds, nowMs)),
                        WRITE_TIMEOUT_MS,
                        TimeUnit.MILLISECONDS
                    )
                } else {
                    Tasks.await(
                        profileRef.update(
                            mapOf(
                                "email" to email,
                                "providerIds" to providerIds,
                                "updatedAtMs" to nowMs
                            )
                        ),
                        WRITE_TIMEOUT_MS,
                        TimeUnit.MILLISECONDS
                    )
                }

                val policy = DevicePolicyHelper(appCtx)
                val repo = SelfImprovementRepository(appCtx)
                var pulledRemote = false
                var conflictQuarantined = false

                val lastSynced = prefs.cloudLastSyncedAtMs
                val localPolicyTs = prefs.localPolicyUpdatedAtMs

                // 3. Device Policy: check remote version, back up local snapshot, and quarantine conflicts
                val localDevicePayload = CloudSyncMapper.buildDevicePolicyPayload(appCtx, uid, prefs, policy, nowMs = nowMs)
                val remoteDeviceSnap = try {
                    Tasks.await(deviceRef.get(Source.SERVER), READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                } catch (e: Exception) {
                    DiagnosticRingBuffer.recordError(
                        appCtx,
                        classifyFailure(e, "device_doc_server_read", deviceCorrelation)
                    )
                    null
                }
                val deviceQuarantined = deviceEntry?.state == SyncQueueState.CONFLICT
                if (remoteDeviceSnap != null && remoteDeviceSnap.exists()) {
                    val data = remoteDeviceSnap.data
                    val remoteUpdated = (data?.get("updatedAtMs") as? Number)?.toLong() ?: 0L
                    val remoteModifiedBy = data?.get("lastModifiedBy") as? String ?: ""
                    val bothModifiedSinceSync = lastSynced > 0L &&
                        localPolicyTs > lastSynced &&
                        remoteUpdated > lastSynced &&
                        (remoteModifiedBy == "web_simulator" || remoteModifiedBy == "pc_web")

                    if (data != null && bothModifiedSinceSync) {
                        // Conflict resolution: Newest timestamp wins automatically
                        if (remoteUpdated > localPolicyTs) {
                            // Remote is newer -> apply remote policy
                            SyncQueueStore.backupBeforeRemoteApply(
                                context = appCtx,
                                recordId = SyncQueueStore.RECORD_DEVICE_POLICY,
                                localSnapshotJson = JSONObject(localDevicePayload).toString(),
                                remoteRevision = remoteUpdated,
                                nowMs = nowMs
                            )
                            if (CloudSyncMapper.applyRemoteDevicePolicyIfNewer(prefs, data, lastSyncedMs = 0L)) {
                                pulledRemote = true
                                try {
                                    policy.applyPolicy()
                                } catch (e: Exception) {
                                    DiagnosticRingBuffer.recordError(
                                        appCtx,
                                        AppFailure(
                                            code = ErrorCode.UNEXPECTED,
                                            tag = DiagnosticRingBuffer.TAG_POLICY,
                                            message = "applyPolicy failed after remote sync",
                                            causeName = e.javaClass.simpleName
                                        )
                                    )
                                }
                            }
                            SyncQueueStore.markSynced(appCtx, SyncQueueStore.RECORD_DEVICE_POLICY, remoteUpdated, nowMs)
                            conflictQuarantined = false
                            DiagnosticRingBuffer.recordEvent(
                                appCtx,
                                tag = TAG,
                                code = "CONFLICT_RESOLVED_REMOTE_WINS",
                                message = "Auto-resolved conflict: remote ($remoteUpdated) is newer than local ($localPolicyTs)",
                                correlationId = deviceCorrelation
                            )
                        } else {
                            // Local policy is newer or equal -> local policy wins, mark pending so step 5 pushes local
                            SyncQueueStore.markPending(appCtx, SyncQueueStore.RECORD_DEVICE_POLICY, localPolicyTs, nowMs)
                            conflictQuarantined = false
                            DiagnosticRingBuffer.recordEvent(
                                appCtx,
                                tag = TAG,
                                code = "CONFLICT_RESOLVED_LOCAL_WINS",
                                message = "Auto-resolved conflict: local ($localPolicyTs) is newer than remote ($remoteUpdated)",
                                correlationId = deviceCorrelation
                            )
                        }
                    } else if (data != null) {
                        if (deviceQuarantined) {
                            conflictQuarantined = false
                        }
                        SyncQueueStore.backupBeforeRemoteApply(
                            context = appCtx,
                            recordId = SyncQueueStore.RECORD_DEVICE_POLICY,
                            localSnapshotJson = JSONObject(localDevicePayload).toString(),
                            remoteRevision = remoteUpdated,
                            nowMs = nowMs
                        )
                        if (CloudSyncMapper.applyRemoteDevicePolicyIfNewer(prefs, data, lastSynced)) {
                            pulledRemote = true
                            try {
                                policy.applyPolicy()
                            } catch (e: Exception) {
                                DiagnosticRingBuffer.recordError(
                                    appCtx,
                                    AppFailure(
                                        code = ErrorCode.UNEXPECTED,
                                        tag = DiagnosticRingBuffer.TAG_POLICY,
                                        message = "applyPolicy failed after remote sync",
                                        causeName = e.javaClass.simpleName
                                    )
                                )
                            }
                        }
                    }
                }
                        if (CloudSyncMapper.applyRemoteDevicePolicyIfNewer(prefs, data, lastSynced)) {
                            pulledRemote = true
                            try {
                                policy.applyPolicy()
                            } catch (e: Exception) {
                                DiagnosticRingBuffer.recordError(
                                    appCtx,
                                    AppFailure(
                                        code = ErrorCode.UNEXPECTED,
                                        tag = DiagnosticRingBuffer.TAG_POLICY,
                                        message = "applyPolicy failed after remote sync",
                                        causeName = e.javaClass.simpleName
                                    )
                                )
                            }
                        }
                    }
                }

                // 4. Self-Improvement State: check remote version and back up before applying
                val localSelfPayload = CloudSyncMapper.buildSelfImprovementPayload(uid, prefs, repo, nowMs = nowMs)
                val remoteSelfSnap = try {
                    Tasks.await(selfImpRef.get(Source.SERVER), READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                } catch (e: Exception) {
                    DiagnosticRingBuffer.recordError(
                        appCtx,
                        classifyFailure(e, "self_doc_server_read", selfCorrelation)
                    )
                    null
                }
                if (remoteSelfSnap != null && remoteSelfSnap.exists() && selfEntry?.state != SyncQueueState.CONFLICT) {
                    val data = remoteSelfSnap.data
                    val remoteUpdated = (data?.get("updatedAtMs") as? Number)?.toLong() ?: 0L
                    if (data != null && remoteUpdated > lastSynced) {
                        SyncQueueStore.backupBeforeRemoteApply(
                            context = appCtx,
                            recordId = SyncQueueStore.RECORD_SELF_IMPROVEMENT,
                            localSnapshotJson = JSONObject(localSelfPayload).toString(),
                            remoteRevision = remoteUpdated,
                            nowMs = nowMs
                        )
                        if (CloudSyncMapper.applyRemoteSelfImprovementIfNewer(prefs, repo, data, lastSynced)) {
                            pulledRemote = true
                        }
                    }
                }

                // 5. Push canonical snapshots ONLY when not quarantined in CONFLICT
                if (!conflictQuarantined) {
                    SyncQueueStore.markPending(appCtx, SyncQueueStore.RECORD_DEVICE_POLICY, nowMs, nowMs)
                    val refreshedDevicePayload = CloudSyncMapper.buildDevicePolicyPayload(appCtx, uid, prefs, policy, nowMs = nowMs)
                    Tasks.await(deviceRef.set(refreshedDevicePayload), WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    SyncQueueStore.markSynced(appCtx, SyncQueueStore.RECORD_DEVICE_POLICY, nowMs, nowMs)
                }

                if (selfEntry?.state != SyncQueueState.CONFLICT) {
                    SyncQueueStore.markPending(appCtx, SyncQueueStore.RECORD_SELF_IMPROVEMENT, nowMs, nowMs)
                    val refreshedSelfPayload = CloudSyncMapper.buildSelfImprovementPayload(uid, prefs, repo, nowMs = nowMs)
                    Tasks.await(selfImpRef.set(refreshedSelfPayload), WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    SyncQueueStore.markSynced(appCtx, SyncQueueStore.RECORD_SELF_IMPROVEMENT, nowMs, nowMs)
                }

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
                DiagnosticRingBuffer.recordEvent(
                    appCtx,
                    tag = TAG,
                    code = "SYNC_OK",
                    message = "reason=$reason pulled=$pulledRemote quarantined=$conflictQuarantined"
                )
                postOptionalResult(onComplete, SyncResult(true, okMsg, pulledRemote))
            } catch (e: Exception) {
                val failure = classifyFailure(e, "sync_$reason", deviceCorrelation)
                DiagnosticRingBuffer.recordError(appCtx, failure)
                if (failure.retryable) {
                    SyncQueueStore.markTransientFailure(appCtx, SyncQueueStore.RECORD_DEVICE_POLICY, failure, nowMs)
                    SyncQueueStore.markTransientFailure(appCtx, SyncQueueStore.RECORD_SELF_IMPROVEMENT, failure, nowMs)
                }
                val msg = e.localizedMessage ?: "Cloud sync failed"
                prefs.cloudLastError = msg.take(240)
                postOptionalResult(onComplete, SyncResult(false, msg))
            }
        }
    }

    private fun classifyFailure(error: Exception, contextLabel: String, correlationId: String): AppFailure {
        val isTimeout = error is TimeoutException ||
            error.cause is TimeoutException ||
            error.message?.contains("timeout", ignoreCase = true) == true
        val isPermission = error.message?.contains("PERMISSION_DENIED", ignoreCase = true) == true ||
            error is SecurityException
        val code = when {
            isTimeout -> ErrorCode.TRANSPORT_TIMEOUT
            isPermission -> ErrorCode.PERMISSION_DENIED
            else -> ErrorCode.HTTP_FAILURE
        }
        val retryable = code == ErrorCode.TRANSPORT_TIMEOUT || code == ErrorCode.HTTP_FAILURE
        return AppFailure(
            code = code,
            tag = TAG,
            message = "$contextLabel failed",
            correlationId = correlationId,
            retryable = retryable,
            causeName = error.javaClass.simpleName
        )
    }

    private fun postResult(callback: (SyncResult) -> Unit, result: SyncResult) {
        mainHandler.post { callback(result) }
    }

    private fun postOptionalResult(callback: ((SyncResult) -> Unit)?, result: SyncResult) {
        if (callback != null) mainHandler.post { callback(result) }
    }
}
