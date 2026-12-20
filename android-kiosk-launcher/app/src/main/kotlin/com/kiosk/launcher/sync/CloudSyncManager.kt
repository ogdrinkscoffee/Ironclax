package com.kiosk.launcher.sync

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.credentials.CredentialManagerCallback
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.KioskNetworkPolicy
import com.kiosk.launcher.data.DailyUsageEntry
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.usage.DailyUsageTracker
import com.kiosk.launcher.selfimprovement.Goal
import com.kiosk.launcher.selfimprovement.GoalCategories
import com.kiosk.launcher.selfimprovement.Habit
import com.kiosk.launcher.selfimprovement.HabitCategories
import com.kiosk.launcher.selfimprovement.Milestone
import com.kiosk.launcher.selfimprovement.Note
import com.kiosk.launcher.selfimprovement.Notebooks
import com.kiosk.launcher.selfimprovement.RecoveryMilestones
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import com.kiosk.launcher.selfimprovement.SlipLog
import com.kiosk.launcher.selfimprovement.Task
import com.kiosk.launcher.selfimprovement.TaskPriorities
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Optional Email/Password + Google cloud authentication and two-way Firestore sync
 * with the Ironclax OS web dashboard. The kiosk remains 100% functional offline and
 * never requires an account to enforce local locks.
 */
class CloudSyncManager private constructor(private val appContext: Context) {

    interface StatusListener {
        fun onCloudStateChanged()
        fun onRemotePolicyApplied()
    }

    private val prefs = KioskPreferences(appContext)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<StatusListener>()
    private val syncInFlight = AtomicBoolean(false)

    private var firebaseApp: FirebaseApp? = null
    private var auth: FirebaseAuth? = null
    private var firestore: FirebaseFirestore? = null

    private var deviceRegistration: ListenerRegistration? = null
    private var growthRegistration: ListenerRegistration? = null
    private var activeListeningUid: String? = null
    private var lastAppliedRemoteDeviceUpdatedAtMs: Long = 0L
    private var lastAppliedRemoteGrowthUpdatedAtMs: Long = 0L
    @Volatile
    private var lastAutoVerifyCheckMs: Long = 0L

    @Volatile
    var lastError: String? = null
        private set

    @Volatile
    var syncBusy: Boolean = false
        private set

    private val debouncedSyncRunnable = Runnable {
        pushNow(onComplete = { _, _ -> })
    }

    private fun ensureInitialized(): Boolean {
        if (auth != null && firestore != null) return true
        return runCatching {
            val existing = FirebaseApp.getApps(appContext).firstOrNull()
            val app = existing ?: FirebaseApp.initializeApp(
                appContext,
                FirebaseOptions.Builder()
                    .setProjectId(appContext.getString(R.string.firebase_project_id))
                    .setApiKey(appContext.getString(R.string.firebase_api_key))
                    .setApplicationId(appContext.getString(R.string.firebase_app_id))
                    .setStorageBucket(appContext.getString(R.string.firebase_storage_bucket))
                    .setGcmSenderId(appContext.getString(R.string.firebase_sender_id))
                    .build()
            )
            firebaseApp = app
            auth = FirebaseAuth.getInstance(app)
            val dbId = appContext.getString(R.string.firestore_database_id).trim()
            firestore = if (dbId.isNotEmpty()) {
                FirebaseFirestore.getInstance(app, dbId)
            } else {
                FirebaseFirestore.getInstance(app)
            }
            true
        }.getOrElse { err ->
            lastError = err.message ?: appContext.getString(R.string.cloud_init_failed)
            false
        }
    }

    fun currentUser(): FirebaseUser? {
        if (!ensureInitialized()) return null
        return auth?.currentUser
    }

    fun isSignedIn(): Boolean = currentUser() != null

    fun isVerifiedSignedIn(): Boolean = currentUser()?.isEmailVerified == true

    fun addListener(listener: StatusListener) {
        listeners.add(listener)
    }

    fun removeListener(listener: StatusListener) {
        listeners.remove(listener)
    }

    fun startIfSignedIn() {
        val user = currentUser() ?: run {
            stopListeners()
            return
        }
        if (user.isEmailVerified) {
            ensureListeners(user)
        } else {
            autoRefreshVerificationIfPending(user)
        }
    }

    private fun autoRefreshVerificationIfPending(user: FirebaseUser) {
        val now = System.currentTimeMillis()
        if (now - lastAutoVerifyCheckMs < 5_000L) return
        lastAutoVerifyCheckMs = now
        user.reload().addOnSuccessListener {
            val refreshed = auth?.currentUser ?: return@addOnSuccessListener
            if (refreshed.isEmailVerified) {
                lastError = null
                syncAfterSignIn(refreshed) { _, _ -> }
                notifyStateChanged()
            }
        }
    }

    fun scheduleSyncIfSignedIn(delayMs: Long = 800L) {
        if (!isVerifiedSignedIn()) return
        mainHandler.removeCallbacks(debouncedSyncRunnable)
        mainHandler.postDelayed(debouncedSyncRunnable, delayMs)
    }

    // ------------------------------------------------------------ Email + Google Auth
    fun signInWithEmail(
        email: String,
        password: String,
        onComplete: (Boolean, String?) -> Unit
    ) {
        if (!ensureInitialized()) {
            onComplete(false, lastError)
            return
        }
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty() || password.length < 6) {
            onComplete(false, appContext.getString(R.string.cloud_invalid_credentials))
            return
        }
        lastError = null
        syncBusy = true
        notifyStateChanged()

        auth!!.signInWithEmailAndPassword(cleanEmail, password)
            .addOnSuccessListener { result ->
                syncBusy = false
                val user = result.user
                if (user != null && user.isEmailVerified) {
                    syncAfterSignIn(user) { _, _ -> }
                } else {
                    notifyStateChanged()
                }
                onComplete(true, null)
            }
            .addOnFailureListener { err ->
                syncBusy = false
                val msg = formatAuthError(err)
                lastError = msg
                notifyStateChanged()
                onComplete(false, msg)
            }
    }

    fun signUpWithEmail(
        email: String,
        password: String,
        onComplete: (Boolean, String?) -> Unit
    ) {
        if (!ensureInitialized()) {
            onComplete(false, lastError)
            return
        }
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty() || password.length < 6) {
            onComplete(false, appContext.getString(R.string.cloud_invalid_credentials))
            return
        }
        lastError = null
        syncBusy = true
        notifyStateChanged()

        auth!!.createUserWithEmailAndPassword(cleanEmail, password)
            .addOnSuccessListener { result ->
                syncBusy = false
                result.user?.sendEmailVerification()
                notifyStateChanged()
                onComplete(true, null)
            }
            .addOnFailureListener { err ->
                syncBusy = false
                val msg = formatAuthError(err)
                lastError = msg
                notifyStateChanged()
                onComplete(false, msg)
            }
    }

    fun sendVerificationEmail(onComplete: (Boolean, String?) -> Unit) {
        val user = currentUser()
        if (user == null) {
            onComplete(false, appContext.getString(R.string.cloud_not_signed_in))
            return
        }
        user.sendEmailVerification()
            .addOnSuccessListener {
                onComplete(true, null)
            }
            .addOnFailureListener { err ->
                val msg = formatAuthError(err)
                lastError = msg
                notifyStateChanged()
                onComplete(false, msg)
            }
    }

    fun refreshVerificationStatus(onComplete: (Boolean, String?) -> Unit) {
        val user = currentUser()
        if (user == null) {
            onComplete(false, appContext.getString(R.string.cloud_not_signed_in))
            return
        }
        syncBusy = true
        notifyStateChanged()
        user.reload()
            .addOnSuccessListener {
                syncBusy = false
                val refreshed = auth?.currentUser
                if (refreshed != null && refreshed.isEmailVerified) {
                    lastError = null
                    syncAfterSignIn(refreshed) { ok, err ->
                        onComplete(ok, err)
                    }
                } else {
                    notifyStateChanged()
                    onComplete(false, appContext.getString(R.string.cloud_verify_pending_toast))
                }
            }
            .addOnFailureListener { err ->
                syncBusy = false
                val msg = formatAuthError(err)
                lastError = msg
                notifyStateChanged()
                onComplete(false, msg)
            }
    }

    fun sendPasswordReset(email: String, onComplete: (Boolean, String?) -> Unit) {
        if (!ensureInitialized()) {
            onComplete(false, lastError)
            return
        }
        val cleanEmail = email.trim()
        if (cleanEmail.isEmpty()) {
            onComplete(false, appContext.getString(R.string.cloud_enter_email))
            return
        }
        auth!!.sendPasswordResetEmail(cleanEmail)
            .addOnSuccessListener { onComplete(true, null) }
            .addOnFailureListener { err -> onComplete(false, formatAuthError(err)) }
    }

    fun signInWithGoogle(activity: Activity, onComplete: (Boolean, String?) -> Unit) {
        if (!ensureInitialized()) {
            onComplete(false, lastError)
            return
        }
        val webClientId = appContext.getString(R.string.firebase_google_web_client_id).trim()
        if (webClientId.isEmpty()) {
            val msg = appContext.getString(R.string.cloud_google_client_id_missing)
            lastError = msg
            notifyStateChanged()
            onComplete(false, msg)
            return
        }

        lastError = null
        syncBusy = true
        notifyStateChanged()

        requestGoogleCredential(
            activity = activity,
            webClientId = webClientId,
            useFallbackGoogleIdOption = false,
            onComplete = onComplete
        )
    }

    private fun requestGoogleCredential(
        activity: Activity,
        webClientId: String,
        useFallbackGoogleIdOption: Boolean,
        onComplete: (Boolean, String?) -> Unit
    ) {
        val option = if (!useFallbackGoogleIdOption) {
            GetSignInWithGoogleOption.Builder(webClientId).build()
        } else {
            GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(false)
                .build()
        }

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()

        runCatching {
            val credentialManager = CredentialManager.create(activity)
            credentialManager.getCredentialAsync(
                activity,
                request,
                null,
                ContextCompat.getMainExecutor(activity),
                object : CredentialManagerCallback<GetCredentialResponse, GetCredentialException> {
                    override fun onResult(result: GetCredentialResponse) {
                        val cred = result.credential
                        if (cred is CustomCredential &&
                            cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                        ) {
                            val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                            val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
                            auth!!.signInWithCredential(firebaseCred)
                                .addOnSuccessListener { authResult ->
                                    syncBusy = false
                                    val user = authResult.user
                                    if (user != null && user.isEmailVerified) {
                                        syncAfterSignIn(user) { _, _ -> }
                                    } else {
                                        notifyStateChanged()
                                    }
                                    onComplete(true, null)
                                }
                                .addOnFailureListener { err ->
                                    syncBusy = false
                                    val msg = formatAuthError(err)
                                    lastError = msg
                                    notifyStateChanged()
                                    onComplete(false, msg)
                                }
                        } else {
                            syncBusy = false
                            val msg = appContext.getString(R.string.cloud_google_signin_failed)
                            lastError = msg
                            notifyStateChanged()
                            onComplete(false, msg)
                        }
                    }

                    override fun onError(e: GetCredentialException) {
                        val shouldRetryWithFallback = !useFallbackGoogleIdOption &&
                            (e is NoCredentialException || e is GetCredentialUnsupportedException)
                        if (shouldRetryWithFallback) {
                            requestGoogleCredential(
                                activity = activity,
                                webClientId = webClientId,
                                useFallbackGoogleIdOption = true,
                                onComplete = onComplete
                            )
                            return
                        }
                        syncBusy = false
                        val msg = formatGoogleCredentialError(e)
                        lastError = msg
                        notifyStateChanged()
                        onComplete(false, msg)
                    }
                }
            )
        }.onFailure { err ->
            syncBusy = false
            val msg = if (err is GetCredentialException) {
                formatGoogleCredentialError(err)
            } else {
                appContext.getString(R.string.cloud_google_signin_failed)
            }
            lastError = msg
            notifyStateChanged()
            onComplete(false, msg)
        }
    }

    private fun formatGoogleCredentialError(e: GetCredentialException): String {
        if (e is GetCredentialCancellationException) {
            return appContext.getString(R.string.cloud_google_cancelled)
        }
        val rawDetail = listOfNotNull(e.errorMessage?.toString(), e.message)
            .joinToString(" ")
            .lowercase(Locale.US)
        if (rawDetail.contains("developer") ||
            rawDetail.contains("sha") ||
            rawDetail.contains("signature") ||
            rawDetail.contains("10:") ||
            rawDetail.contains("16:") ||
            rawDetail.contains("caller not whitelisted") ||
            rawDetail.contains("reauth")
        ) {
            return appContext.getString(R.string.cloud_google_config_error)
        }
        return when (e) {
            is NoCredentialException -> appContext.getString(R.string.cloud_google_no_account)
            is GetCredentialProviderConfigurationException,
            is GetCredentialUnsupportedException ->
                appContext.getString(R.string.cloud_google_provider_unavailable)
            else -> appContext.getString(R.string.cloud_google_signin_failed)
        }
    }

    /**
     * On a fresh Android install (cloudLastSyncedAtMs == 0), pulls existing cloud Growth &
     * PC-authored device state before pushing so signing in on a new phone does not
     * overwrite habits, notes, goals, or clean streak already saved from the website.
     */
    private fun syncAfterSignIn(
        user: FirebaseUser,
        onComplete: (Boolean, String?) -> Unit
    ) {
        val db = firestore
        if (db == null) {
            onComplete(false, appContext.getString(R.string.cloud_init_failed))
            return
        }
        ensureListeners(user)
        if (prefs.cloudLastSyncedAtMs > 0L) {
            pushNow(onComplete)
            return
        }

        val uid = user.uid
        val deviceId = sanitizeFirestoreId(prefs.cloudDeviceId, "android-device")
        val userRef = db.collection("users").document(uid)
        val growthRef = userRef.collection("growth").document(DEFAULT_PROFILE_ID)
        val deviceRef = userRef.collection("devices").document(deviceId)

        growthRef.get()
            .addOnSuccessListener { growthSnap ->
                if (growthSnap.exists()) {
                    val updatedAtMs = growthSnap.getTimestamp("updatedAt")?.toDate()?.time ?: System.currentTimeMillis()
                    if (updatedAtMs > lastAppliedRemoteGrowthUpdatedAtMs) {
                        lastAppliedRemoteGrowthUpdatedAtMs = updatedAtMs
                    }
                    applyRemoteGrowth(growthSnap.data)
                }
                deviceRef.get()
                    .addOnSuccessListener { devSnap ->
                        if (devSnap.exists() && devSnap.getString("lastModifiedBy") == "pc_web") {
                            val devUpdatedAtMs = devSnap.getTimestamp("updatedAt")?.toDate()?.time ?: System.currentTimeMillis()
                            if (devUpdatedAtMs > lastAppliedRemoteDeviceUpdatedAtMs) {
                                lastAppliedRemoteDeviceUpdatedAtMs = devUpdatedAtMs
                            }
                            applyRemoteDevicePolicy(devSnap.data)
                        }
                        pushNow(onComplete)
                    }
                    .addOnFailureListener {
                        pushNow(onComplete)
                    }
            }
            .addOnFailureListener {
                pushNow(onComplete)
            }
    }

    fun signOut() {
        mainHandler.removeCallbacks(debouncedSyncRunnable)
        stopListeners()
        if (ensureInitialized()) {
            auth?.signOut()
        }
        lastError = null
        syncBusy = false
        notifyStateChanged()
    }

    /**
     * Purges the signed-in user's cloud documents across Firestore (devices and growth subcollections
     * plus parent user doc) and deletes their Firebase Authentication account.
     */
    fun deleteAccountAndData(onComplete: (Boolean, String?) -> Unit) {
        val user = currentUser()
        val db = firestore
        if (user == null || db == null) {
            onComplete(false, appContext.getString(R.string.cloud_not_signed_in))
            return
        }

        syncBusy = true
        lastError = null
        notifyStateChanged()

        val uid = user.uid
        val userRef = db.collection("users").document(uid)

        userRef.collection("devices").get()
            .addOnSuccessListener { devSnap ->
                val batch = db.batch()
                devSnap.documents.forEach { doc -> batch.delete(doc.reference) }

                userRef.collection("growth").get()
                    .addOnSuccessListener { growthSnap ->
                        growthSnap.documents.forEach { doc -> batch.delete(doc.reference) }
                        batch.delete(userRef)

                        batch.commit()
                            .addOnSuccessListener {
                                user.delete()
                                    .addOnSuccessListener {
                                        mainHandler.removeCallbacks(debouncedSyncRunnable)
                                        stopListeners()
                                        prefs.cloudLastSyncedAtMs = 0L
                                        syncBusy = false
                                        lastError = null
                                        notifyStateChanged()
                                        onComplete(true, null)
                                    }
                                    .addOnFailureListener { authErr ->
                                        syncBusy = false
                                        val msg = formatAuthError(authErr)
                                        lastError = msg
                                        notifyStateChanged()
                                        onComplete(false, msg)
                                    }
                            }
                            .addOnFailureListener { commitErr ->
                                syncBusy = false
                                val msg = formatAuthError(commitErr)
                                lastError = msg
                                notifyStateChanged()
                                onComplete(false, msg)
                            }
                    }
                    .addOnFailureListener { err ->
                        syncBusy = false
                        val msg = formatAuthError(err)
                        lastError = msg
                        notifyStateChanged()
                        onComplete(false, msg)
                    }
            }
            .addOnFailureListener { err ->
                syncBusy = false
                val msg = formatAuthError(err)
                lastError = msg
                notifyStateChanged()
                onComplete(false, msg)
            }
    }

    // ------------------------------------------------------------ Two-way Sync
    fun pushNow(onComplete: (Boolean, String?) -> Unit) {
        val user = currentUser()
        val db = firestore
        if (user == null || db == null) {
            onComplete(false, appContext.getString(R.string.cloud_not_signed_in))
            return
        }
        if (!user.isEmailVerified) {
            val msg = appContext.getString(R.string.cloud_verify_required_short)
            lastError = msg
            notifyStateChanged()
            onComplete(false, msg)
            return
        }
        if (!syncInFlight.compareAndSet(false, true)) {
            onComplete(false, null)
            return
        }

        syncBusy = true
        lastError = null
        notifyStateChanged()

        val uid = user.uid
        val deviceId = sanitizeFirestoreId(prefs.cloudDeviceId, "android-device")
        val userRef = db.collection("users").document(uid)
        val deviceRef = userRef.collection("devices").document(deviceId)
        val growthRef = userRef.collection("growth").document(DEFAULT_PROFILE_ID)

        ensureUserDocument(userRef, user, deviceId) { userOk, userErr ->
            if (!userOk) {
                finishPushError(userErr ?: appContext.getString(R.string.cloud_sync_failed), onComplete)
                return@ensureUserDocument
            }
            pushDeviceDocument(deviceRef, uid, deviceId) { devOk, devErr ->
                if (!devOk) {
                    finishPushError(devErr ?: appContext.getString(R.string.cloud_sync_failed), onComplete)
                    return@pushDeviceDocument
                }
                pushGrowthDocument(growthRef, uid) { growthOk, growthErr ->
                    syncInFlight.set(false)
                    syncBusy = false
                    if (growthOk) {
                        prefs.cloudLastSyncedAtMs = System.currentTimeMillis()
                        lastError = null
                        ensureListeners(user)
                        notifyStateChanged()
                        onComplete(true, null)
                    } else {
                        val msg = growthErr ?: appContext.getString(R.string.cloud_sync_failed)
                        lastError = msg
                        notifyStateChanged()
                        onComplete(false, msg)
                    }
                }
            }
        }
    }

    private fun finishPushError(msg: String, onComplete: (Boolean, String?) -> Unit) {
        syncInFlight.set(false)
        syncBusy = false
        lastError = msg
        notifyStateChanged()
        onComplete(false, msg)
    }

    private fun ensureUserDocument(
        userRef: DocumentReference,
        user: FirebaseUser,
        deviceId: String,
        done: (Boolean, String?) -> Unit
    ) {
        userRef.get()
            .addOnSuccessListener { snap ->
                val email = (user.email ?: "").take(254)
                val displayName = (user.displayName ?: "Kiosk Owner").ifBlank { "Kiosk Owner" }.take(100)
                if (!snap.exists()) {
                    val data = hashMapOf<String, Any>(
                        "uid" to user.uid,
                        "email" to email,
                        "displayName" to displayName,
                        "lastActiveDeviceId" to deviceId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    userRef.set(data)
                        .addOnSuccessListener { done(true, null) }
                        .addOnFailureListener { e -> done(false, e.message) }
                } else {
                    val updates = hashMapOf<String, Any>(
                        "email" to email,
                        "displayName" to displayName,
                        "lastActiveDeviceId" to deviceId,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    userRef.update(updates)
                        .addOnSuccessListener { done(true, null) }
                        .addOnFailureListener { e -> done(false, e.message) }
                }
            }
            .addOnFailureListener { e -> done(false, e.message) }
    }

    private fun pushDeviceDocument(
        deviceRef: DocumentReference,
        uid: String,
        deviceId: String,
        done: (Boolean, String?) -> Unit
    ) {
        val policy = DevicePolicyHelper(appContext)
        val (salt, hash) = prefs.adminPinSaltAndHash()
        val allowedList = prefs.allowedPackagesNow().map { it.trim().take(160) }.filter { it.isNotEmpty() }.distinct().take(120)
        val allowedSet = allowedList.toSet()
        val protectedList = prefs.passwordProtectedPackages()
            .filter { it in allowedSet }
            .map { it.trim().take(160) }
            .distinct()
            .take(120)
        val domainsList = prefs.domains().map { it.trim().take(160) }.filter { it.isNotEmpty() }.distinct().take(120)
        val keywordsList = prefs.blockedKeywords().map { it.trim().take(160) }.filter { it.isNotEmpty() }.distinct().take(100)

        val kioskModeWeb = when (prefs.kioskMode) {
            KioskPreferences.MODE_SINGLE -> "single_app"
            KioskPreferences.MODE_BROWSER -> "kiosk_browser"
            else -> "multi_app"
        }
        val familyDnsWeb = when (KioskNetworkPolicy.normalizeDnsMode(prefs.privateDnsMode)) {
            KioskNetworkPolicy.DNS_MODE_AUTO -> "off"
            KioskNetworkPolicy.DNS_MODE_CLOUDFLARE -> "cloudflare"
            else -> "cleanbrowsing"
        }
        val deviceLabel = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()
            .take(80)
            .ifEmpty { "Android Kiosk" }
        val tamperCount = prefs.tamperWarningsCount.coerceIn(0, 100_000)
        val tamperTier = when {
            tamperCount >= 5 -> 2
            tamperCount >= 2 -> 1
            else -> 0
        }
        val todayAppUsage = DailyUsageTracker.queryTodayPackageUsageSeconds(appContext)
        val usageHistorySync = DailyUsageTracker.buildHistoryForSync(appContext, prefs)
        val todayDate = KioskPreferences.localDateIso()
        val blockedToday = usageHistorySync.firstOrNull { it.date == todayDate }?.blockedEvents
            ?: prefs.todayBlockedEvents()
        val dailyUsageHistoryPayload = usageHistorySync.takeLast(14).map { entry ->
            hashMapOf<String, Any>(
                "date" to entry.date,
                "screenTimeSeconds" to entry.screenTimeSeconds.coerceIn(0, KioskPreferences.MAX_DAILY_SCREEN_TIME_SECONDS),
                "blockedEvents" to entry.blockedEvents.coerceIn(0, KioskPreferences.MAX_DAILY_BLOCK_EVENTS)
            )
        }

        val updatable = hashMapOf<String, Any>(
            "deviceLabel" to deviceLabel,
            "platform" to "android",
            "isOnline" to true,
            "isDeviceOwner" to policy.isDeviceOwner,
            "kioskMode" to kioskModeWeb,
            "singleAppPackage" to (if (kioskModeWeb == "single_app") allowedList.firstOrNull().orEmpty() else ""),
            "kioskTitle" to "Ironclax OS",
            "activeScreen" to "home",
            "buttonStyle" to prefs.buttonStyle,
            "lockTaskActive" to policy.isInLockTaskMode(),
            "adminPinSalt" to salt,
            "adminPinHash" to hash,
            "allowedPackages" to allowedList,
            "protectedPackages" to protectedList,
            "allowedDomains" to domainsList,
            "adminRestrictions" to hashMapOf(
                "DISALLOW_SAFE_BOOT" to prefs.disallowSafeBoot,
                "DISALLOW_FACTORY_RESET" to prefs.disallowFactoryReset,
                "DISALLOW_ADD_USER" to prefs.disallowAddUser,
                "DISALLOW_APPS_CONTROL" to prefs.disallowAppsControl
            ),
            "hardwareLocks" to hashMapOf(
                "statusBarDisabled" to prefs.statusBarLocked,
                "keyguardDisabled" to prefs.keyguardDisabled,
                "cameraDisabled" to prefs.cameraDisabled,
                "usbTransferBlocked" to prefs.usbLocked,
                "dateTimeLocked" to prefs.dateTimeLocked,
                "screenCaptureDisabled" to prefs.screenCaptureDisabled,
                "keepScreenAwake" to prefs.stayAwake,
                "blockPasswordClipboard" to prefs.blockPasswordClipboard
            ),
            "blockerShields" to hashMapOf(
                "disablePornOnBrowsers" to true,
                "blockInAppBrowsers" to true,
                "blockAllInAppBrowsers" to prefs.blockAllInAppBrowsers,
                "inAppBrowserWhitelist" to emptyList<String>(),
                "blockUnsupportedBrowsers" to prefs.blockUnsupportedBrowsers,
                "blockShortFormFeeds" to prefs.blockShortFormFeeds,
                "familyDnsMode" to familyDnsWeb,
                "blockedKeywords" to keywordsList,
                "strictShieldLockUntilMs" to 0L
            ),
            "appTimeLimits" to emptyMap<String, Long>(),
            "appUsageSeconds" to todayAppUsage,
            "downtimeSchedule" to hashMapOf(
                "enabled" to prefs.scheduleEnabled,
                "startHour" to 22L,
                "endHour" to 7L,
                "simulateActiveNow" to false
            ),
            "focusBlockUntilMs" to 0L,
            "panicLockUntilMs" to prefs.panicLockUntilMs.coerceAtLeast(0L),
            "panicCount" to prefs.panicCount.coerceIn(0, 100_000),
            "blockedAttemptsToday" to blockedToday.coerceIn(0, KioskPreferences.MAX_DAILY_BLOCK_EVENTS),
            "dailyUsageHistory" to dailyUsageHistoryPayload,
            "tamperWarningsCount" to tamperCount,
            "tamperEscalationTier" to tamperTier,
            "pinLockedUntilMs" to prefs.pinLockedUntilMs.coerceAtLeast(0L),
            "releaseMode" to prefs.releaseMode,
            "coolOffDelayMinutes" to prefs.coolOffDelayMinutes,
            "vpnDnsEnabled" to prefs.vpnDnsEnabled,
            "essentialUtilityExemptions" to prefs.essentialUtilityExemptions,
            "monochromeLauncher" to prefs.monochromeLauncher,
            "trustedWifiSsids" to prefs.trustedWifiSsids().toList().take(20),
            "lastHeartbeatMs" to prefs.launcherHeartbeatMs.coerceAtLeast(0L),
            "auditEvents" to prefs.auditEvents().take(60).map { evt ->
                hashMapOf<String, Any>(
                    "id" to evt.optString("id", "evt").take(80),
                    "type" to evt.optString("type", "policy").take(40),
                    "detail" to evt.optString("detail", "").take(240),
                    "atMs" to evt.optLong("atMs", 0L).coerceAtLeast(0L)
                )
            },
            "lastModifiedBy" to "mobile_app",
            "updatedAt" to FieldValue.serverTimestamp()
        )
        val pendingDisable = parsePendingDisableMap(prefs.pendingProtectionDisableJson)
        if (pendingDisable != null) {
            updatable["pendingProtectionDisable"] = pendingDisable
        }

        deviceRef.get()
            .addOnSuccessListener { snap ->
                if (!snap.exists()) {
                    val full = HashMap(updatable).apply {
                        put("ownerId", uid)
                        put("deviceId", deviceId)
                        put("createdAt", FieldValue.serverTimestamp())
                    }
                    deviceRef.set(full)
                        .addOnSuccessListener { done(true, null) }
                        .addOnFailureListener { e -> done(false, e.message) }
                } else {
                    if (pendingDisable == null && snap.contains("pendingProtectionDisable")) {
                        updatable["pendingProtectionDisable"] = FieldValue.delete()
                    }
                    deviceRef.update(updatable)
                        .addOnSuccessListener { done(true, null) }
                        .addOnFailureListener { e -> done(false, e.message) }
                }
            }
            .addOnFailureListener { e -> done(false, e.message) }
    }

    private fun pushGrowthDocument(
        growthRef: DocumentReference,
        uid: String,
        done: (Boolean, String?) -> Unit
    ) {
        val repo = SelfImprovementRepository(appContext)
        val cleanDates = repo.cleanDays().map { epochDayToIso(it) }.distinct().sorted().take(400)
        val lastCheckInIso = if (prefs.lastCleanDay > 0L) epochDayToIso(prefs.lastCleanDay) else ""

        val focusSessions = repo.focusSessionsRaw().takeLast(200).mapIndexed { idx, obj ->
            val at = obj.optLong("at", System.currentTimeMillis())
            val mins = obj.optInt("minutes", 25).coerceIn(1, 360)
            hashMapOf<String, Any>(
                "id" to "android-focus-$at-$idx",
                "startedAt" to isoDateTimeFromMs(at),
                "durationMinutes" to mins,
                "label" to "Mobile Focus Block"
            )
        }

        val habits = repo.habits().take(80).map { h ->
            hashMapOf<String, Any>(
                "id" to h.id.ifBlank { UUID.randomUUID().toString() }.take(80),
                "title" to h.title.take(120),
                "category" to h.category.take(40),
                "completedDates" to h.days.map { epochDayToIso(it) }.distinct().sorted()
            )
        }

        val tasks = repo.tasks().take(150).map { t ->
            hashMapOf<String, Any>(
                "id" to t.id.ifBlank { UUID.randomUUID().toString() }.take(80),
                "title" to t.title.take(160),
                "priority" to t.priority.lowercase(Locale.US),
                "category" to "General",
                "completed" to t.done,
                "createdAt" to isoDateTimeFromMs(System.currentTimeMillis()),
                "dueTime" to t.dueTime.take(20)
            )
        }

        val goals = repo.goals().take(50).map { g ->
            hashMapOf<String, Any>(
                "id" to g.id.ifBlank { UUID.randomUUID().toString() }.take(80),
                "title" to g.title.take(160),
                "category" to g.category.take(60),
                "targetDate" to g.targetDate.take(20),
                "why" to g.why.take(500),
                "milestones" to g.milestones.map { m ->
                    hashMapOf<String, Any>(
                        "id" to m.id.ifBlank { UUID.randomUUID().toString() }.take(80),
                        "title" to m.title.take(160),
                        "completed" to m.done
                    )
                }
            )
        }

        val notes = repo.notes().take(100).map { n ->
            val updatedMs = if (n.updatedDay > 0L) n.updatedDay * 86_400_000L else System.currentTimeMillis()
            val html = if (n.body.contains('<')) n.body else plainTextToHtml(n.body)
            hashMapOf<String, Any>(
                "id" to n.id.ifBlank { UUID.randomUUID().toString() }.take(80),
                "title" to n.title.take(160),
                "htmlContent" to html.take(50_000),
                "notebook" to n.notebook.take(40),
                "pinned" to n.pinned,
                "createdAt" to isoDateTimeFromMs(updatedMs),
                "updatedAt" to isoDateTimeFromMs(updatedMs)
            )
        }

        val slipLogs = repo.slipLogs().take(100).map { s ->
            hashMapOf<String, Any>(
                "id" to s.id.ifBlank { UUID.randomUUID().toString() }.take(80),
                "atMs" to s.atMs.coerceAtLeast(0L),
                "trigger" to s.trigger.take(120),
                "reflection" to s.reflection.take(600),
                "previousStreakDays" to s.previousStreakDays.coerceAtLeast(0)
            )
        }
        val milestones = RecoveryMilestones.unlockedFor(maxOf(prefs.bestStreak, prefs.streak))

        val updatable = hashMapOf<String, Any>(
            "cleanStreakDays" to prefs.streak.coerceIn(0, 36_500),
            "longestCleanStreakDays" to prefs.bestStreak.coerceIn(0, 36_500),
            "lastCleanCheckInDate" to lastCheckInIso.take(20),
            "cleanCheckInDates" to cleanDates,
            "urgeVictories" to repo.urgeVictories.coerceIn(0, 1_000_000),
            "whyIStarted" to repo.whyIStarted.take(2_000),
            "focusSessions" to focusSessions,
            "habits" to habits,
            "tasks" to tasks,
            "goals" to goals,
            "notes" to notes,
            "slipLogs" to slipLogs,
            "unlockedMilestones" to milestones,
            "lastUpdatedSource" to "mobile_app",
            "updatedAt" to FieldValue.serverTimestamp()
        )

        growthRef.get()
            .addOnSuccessListener { snap ->
                if (!snap.exists()) {
                    val full = HashMap(updatable).apply {
                        put("ownerId", uid)
                        put("profileId", DEFAULT_PROFILE_ID)
                        put("createdAt", FieldValue.serverTimestamp())
                    }
                    growthRef.set(full)
                        .addOnSuccessListener { done(true, null) }
                        .addOnFailureListener { e -> done(false, e.message) }
                } else {
                    growthRef.update(updatable)
                        .addOnSuccessListener { done(true, null) }
                        .addOnFailureListener { e -> done(false, e.message) }
                }
            }
            .addOnFailureListener { e -> done(false, e.message) }
    }

    private fun ensureListeners(user: FirebaseUser) {
        val db = firestore ?: return
        if (!user.isEmailVerified) return
        if (activeListeningUid == user.uid && deviceRegistration != null && growthRegistration != null) {
            return
        }
        stopListeners()
        activeListeningUid = user.uid

        val deviceId = sanitizeFirestoreId(prefs.cloudDeviceId, "android-device")
        val userRef = db.collection("users").document(user.uid)

        deviceRegistration = userRef.collection("devices").document(deviceId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    lastError = error.message
                    notifyStateChanged()
                    return@addSnapshotListener
                }
                if (snapshot == null || !snapshot.exists()) return@addSnapshotListener
                val modifiedBy = snapshot.getString("lastModifiedBy")
                val updatedAtMs = snapshot.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
                if (modifiedBy == "pc_web" && updatedAtMs > lastAppliedRemoteDeviceUpdatedAtMs) {
                    lastAppliedRemoteDeviceUpdatedAtMs = updatedAtMs
                    applyRemoteDevicePolicy(snapshot.data)
                }
            }

        growthRegistration = userRef.collection("growth").document(DEFAULT_PROFILE_ID)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                if (snapshot == null || !snapshot.exists()) return@addSnapshotListener
                val source = snapshot.getString("lastUpdatedSource")
                val updatedAtMs = snapshot.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
                if (source != null && source != "mobile_app" && updatedAtMs > lastAppliedRemoteGrowthUpdatedAtMs) {
                    lastAppliedRemoteGrowthUpdatedAtMs = updatedAtMs
                    applyRemoteGrowth(snapshot.data)
                }
            }
    }

    private fun stopListeners() {
        deviceRegistration?.remove()
        deviceRegistration = null
        growthRegistration?.remove()
        growthRegistration = null
        activeListeningUid = null
    }

    @Suppress("UNCHECKED_CAST")
    private fun applyRemoteDevicePolicy(data: Map<String, Any>?) {
        if (data == null) return
        when (data["kioskMode"] as? String) {
            "single_app" -> prefs.kioskMode = KioskPreferences.MODE_SINGLE
            "kiosk_browser" -> prefs.kioskMode = KioskPreferences.MODE_BROWSER
            "multi_app" -> prefs.kioskMode = KioskPreferences.MODE_MULTI
        }

        val remoteAllowed = (data["allowedPackages"] as? List<*>)
            ?.mapNotNull { it as? String }
            ?.filter { it.isNotBlank() }
            ?.toSet()
        if (remoteAllowed != null) {
            prefs.setAllowedPackages(remoteAllowed)
        }

        val remoteProtected = (data["protectedPackages"] as? List<*>)
            ?.mapNotNull { it as? String }
            ?.filter { it.isNotBlank() }
            ?.toSet()
        if (remoteProtected != null) {
            prefs.setPasswordProtectedPackages(remoteProtected)
        }

        val remoteDomains = (data["allowedDomains"] as? List<*>)
            ?.mapNotNull { it as? String }
            ?.filter { it.isNotBlank() }
            ?.toSet()
        if (remoteDomains != null) {
            prefs.setDomains(remoteDomains)
        }

        (data["adminRestrictions"] as? Map<*, *>)?.let { ar ->
            (ar["DISALLOW_SAFE_BOOT"] as? Boolean)?.let { prefs.disallowSafeBoot = it }
            (ar["DISALLOW_FACTORY_RESET"] as? Boolean)?.let { prefs.disallowFactoryReset = it }
            (ar["DISALLOW_ADD_USER"] as? Boolean)?.let { prefs.disallowAddUser = it }
            (ar["DISALLOW_APPS_CONTROL"] as? Boolean)?.let { prefs.disallowAppsControl = it }
        }

        (data["hardwareLocks"] as? Map<*, *>)?.let { hw ->
            (hw["statusBarDisabled"] as? Boolean)?.let { prefs.statusBarLocked = it }
            (hw["keyguardDisabled"] as? Boolean)?.let { prefs.keyguardDisabled = it }
            (hw["cameraDisabled"] as? Boolean)?.let { prefs.cameraDisabled = it }
            (hw["usbTransferBlocked"] as? Boolean)?.let { prefs.usbLocked = it }
            (hw["dateTimeLocked"] as? Boolean)?.let { prefs.dateTimeLocked = it }
            (hw["screenCaptureDisabled"] as? Boolean)?.let { prefs.screenCaptureDisabled = it }
            (hw["keepScreenAwake"] as? Boolean)?.let { prefs.stayAwake = it }
            (hw["blockPasswordClipboard"] as? Boolean)?.let { prefs.blockPasswordClipboard = it }
        }

        (data["blockerShields"] as? Map<*, *>)?.let { bs ->
            (bs["blockAllInAppBrowsers"] as? Boolean)?.let { prefs.blockAllInAppBrowsers = it }
            (bs["blockUnsupportedBrowsers"] as? Boolean)?.let { prefs.blockUnsupportedBrowsers = it }
            (bs["blockShortFormFeeds"] as? Boolean)?.let { prefs.blockShortFormFeeds = it }
            (bs["familyDnsMode"] as? String)?.let { dns ->
                prefs.privateDnsMode = when (dns) {
                    "cloudflare" -> KioskNetworkPolicy.DNS_MODE_CLOUDFLARE
                    "off" -> KioskNetworkPolicy.DNS_MODE_AUTO
                    else -> KioskNetworkPolicy.DNS_MODE_CLEANBROWSING
                }
            }
            (bs["blockedKeywords"] as? List<*>)
                ?.mapNotNull { it as? String }
                ?.filter { it.isNotBlank() }
                ?.toSet()
                ?.let { prefs.setBlockedKeywords(it) }
        }

        val remotePanicUntil = (data["panicLockUntilMs"] as? Number)?.toLong()
        if (remotePanicUntil == 0L && prefs.isPanicLocked()) {
            prefs.clearPanicLockdown()
        }
        val remotePinLockUntil = (data["pinLockedUntilMs"] as? Number)?.toLong()
        if (remotePinLockUntil == 0L) {
            prefs.resetPinFailures()
        }

        val remoteSalt = data["adminPinSalt"] as? String
        val remoteHash = data["adminPinHash"] as? String
        if (!remoteSalt.isNullOrBlank() && !remoteHash.isNullOrBlank()) {
            prefs.applySyncedPinHash(remoteSalt, remoteHash)
        }

        (data["buttonStyle"] as? String)?.let { style ->
            prefs.buttonStyle = com.kiosk.launcher.admin.AppearancePolicy.normalizeButtonStyle(style)
        }

        (data["releaseMode"] as? String)?.let { prefs.releaseMode = it }
        (data["coolOffDelayMinutes"] as? Number)?.toInt()?.let { prefs.coolOffDelayMinutes = it }
        (data["vpnDnsEnabled"] as? Boolean)?.let { prefs.vpnDnsEnabled = it }
        (data["essentialUtilityExemptions"] as? Boolean)?.let { prefs.essentialUtilityExemptions = it }
        (data["monochromeLauncher"] as? Boolean)?.let { prefs.monochromeLauncher = it }
        (data["trustedWifiSsids"] as? List<*>)
            ?.mapNotNull { it as? String }
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?.let { prefs.setTrustedWifiSsids(it) }
        if (data.containsKey("pendingProtectionDisable")) {
            val rawPending = data["pendingProtectionDisable"] as? Map<*, *>
            if (rawPending == null) {
                prefs.pendingProtectionDisableJson = null
            } else {
                val obj = JSONObject()
                rawPending.forEach { (k, v) -> if (k is String && v != null) obj.put(k, v) }
                prefs.pendingProtectionDisableJson = obj.toString()
            }
        }
        val remoteDailyHistory = (data["dailyUsageHistory"] as? List<*>)?.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val date = (map["date"] as? String)?.trim().orEmpty()
            if (date.length != 10) return@mapNotNull null
            val screenSecs = (map["screenTimeSeconds"] as? Number)?.toInt() ?: 0
            val blocks = (map["blockedEvents"] as? Number)?.toInt() ?: 0
            DailyUsageEntry(date = date, screenTimeSeconds = screenSecs, blockedEvents = blocks)
        }
        if (!remoteDailyHistory.isNullOrEmpty()) {
            prefs.mergeDailyUsageHistory(remoteDailyHistory)
        }

        prefs.cloudLastSyncedAtMs = System.currentTimeMillis()
        prefs.logPolicy(appContext.getString(R.string.cloud_log_remote_applied))
        DevicePolicyHelper(appContext).applyPolicy()
        notifyRemotePolicyApplied()
    }

    private fun applyRemoteGrowth(data: Map<String, Any>?) {
        if (data == null) return
        val repo = SelfImprovementRepository(appContext)
        val cleanEpochDays = (data["cleanCheckInDates"] as? List<*>)
            ?.mapNotNull { iso -> (iso as? String)?.let(::isoToEpochDay) }
            ?.toSet()
            ?: emptySet()
        val streak = (data["cleanStreakDays"] as? Number)?.toInt() ?: prefs.streak
        val best = (data["longestCleanStreakDays"] as? Number)?.toInt() ?: prefs.bestStreak
        val lastCleanIso = data["lastCleanCheckInDate"] as? String
        val lastCleanDay = lastCleanIso?.let(::isoToEpochDay) ?: 0L
        repo.replaceCleanDaysFromCloud(cleanEpochDays, streak, best, lastCleanDay)

        (data["urgeVictories"] as? Number)?.toInt()?.let { repo.urgeVictories = it }
        (data["whyIStarted"] as? String)?.let { repo.whyIStarted = it }

        val remoteFocus = (data["focusSessions"] as? List<*>)?.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val mins = (map["durationMinutes"] as? Number)?.toInt() ?: return@mapNotNull null
            val startedMs = (map["startedAt"] as? String)?.let(::parseIsoDateTimeMs) ?: System.currentTimeMillis()
            val day = KioskPreferences.localEpochDay(startedMs)
            JSONObject()
                .put("day", day)
                .put("minutes", mins.coerceIn(1, 360))
                .put("at", startedMs)
        }
        if (remoteFocus != null) {
            repo.replaceFocusSessionsFromCloud(remoteFocus)
        }

        val remoteHabits = (data["habits"] as? List<*>)?.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val id = (map["id"] as? String).orEmpty().ifBlank { return@mapNotNull null }
            val title = (map["title"] as? String).orEmpty()
            val category = (map["category"] as? String).orEmpty().ifBlank { HabitCategories.RECOVERY }
            val days = (map["completedDates"] as? List<*>)
                ?.mapNotNull { (it as? String)?.let(::isoToEpochDay) }
                ?: emptyList()
            Habit(id = id, title = title, category = category, days = days)
        }
        if (remoteHabits != null) {
            repo.replaceHabitsFromCloud(remoteHabits)
        }

        val remoteTasks = (data["tasks"] as? List<*>)?.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val id = (map["id"] as? String).orEmpty().ifBlank { return@mapNotNull null }
            val title = (map["title"] as? String).orEmpty()
            val prio = when ((map["priority"] as? String)?.lowercase(Locale.US)) {
                "high" -> TaskPriorities.HIGH
                "low" -> TaskPriorities.LOW
                else -> TaskPriorities.MEDIUM
            }
            val dueTime = (map["dueTime"] as? String).orEmpty()
            val done = (map["completed"] as? Boolean) ?: false
            Task(id = id, title = title, priority = prio, dueTime = dueTime, done = done)
        }
        if (remoteTasks != null) {
            repo.replaceTasksFromCloud(remoteTasks)
        }

        val remoteGoals = (data["goals"] as? List<*>)?.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val id = (map["id"] as? String).orEmpty().ifBlank { return@mapNotNull null }
            val title = (map["title"] as? String).orEmpty()
            val cat = (map["category"] as? String).orEmpty().ifBlank { GoalCategories.RECOVERY }
            val target = (map["targetDate"] as? String).orEmpty()
            val why = (map["why"] as? String).orEmpty()
            val milestones = (map["milestones"] as? List<*>)?.mapNotNull { m ->
                val mMap = m as? Map<*, *> ?: return@mapNotNull null
                val mId = (mMap["id"] as? String).orEmpty().ifBlank { return@mapNotNull null }
                val mTitle = (mMap["title"] as? String).orEmpty()
                val mDone = (mMap["completed"] as? Boolean) ?: false
                Milestone(id = mId, title = mTitle, done = mDone)
            } ?: emptyList()
            Goal(id = id, title = title, category = cat, targetDate = target, why = why, milestones = milestones)
        }
        if (remoteGoals != null) {
            repo.replaceGoalsFromCloud(remoteGoals)
        }

        val remoteNotes = (data["notes"] as? List<*>)?.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val id = (map["id"] as? String).orEmpty().ifBlank { return@mapNotNull null }
            val title = (map["title"] as? String).orEmpty()
            val html = (map["htmlContent"] as? String).orEmpty()
            val body = stripHtmlSimple(html)
            val notebook = (map["notebook"] as? String).orEmpty().ifBlank { Notebooks.DIARY }
            val pinned = (map["pinned"] as? Boolean) ?: false
            val updatedMs = (map["updatedAt"] as? String)?.let(::parseIsoDateTimeMs) ?: System.currentTimeMillis()
            Note(
                id = id,
                title = title,
                body = body,
                notebook = notebook,
                pinned = pinned,
                updatedDay = KioskPreferences.localEpochDay(updatedMs)
            )
        }
        if (remoteNotes != null) {
            repo.replaceNotesFromCloud(remoteNotes)
        }

        val remoteSlips = (data["slipLogs"] as? List<*>)?.mapNotNull { item ->
            val map = item as? Map<*, *> ?: return@mapNotNull null
            val id = (map["id"] as? String).orEmpty().ifBlank { return@mapNotNull null }
            val atMs = (map["atMs"] as? Number)?.toLong() ?: 0L
            val trigger = (map["trigger"] as? String).orEmpty()
            val reflection = (map["reflection"] as? String).orEmpty()
            val prevStreak = (map["previousStreakDays"] as? Number)?.toInt() ?: 0
            SlipLog(
                id = id,
                atMs = atMs,
                trigger = trigger,
                reflection = reflection,
                previousStreakDays = prevStreak
            )
        }
        if (remoteSlips != null) {
            repo.replaceSlipLogsFromCloud(remoteSlips)
        }

        prefs.cloudLastSyncedAtMs = System.currentTimeMillis()
        notifyStateChanged()
    }

    private fun notifyStateChanged() {
        mainHandler.post {
            listeners.forEach { it.onCloudStateChanged() }
        }
    }

    private fun notifyRemotePolicyApplied() {
        mainHandler.post {
            listeners.forEach {
                it.onRemotePolicyApplied()
                it.onCloudStateChanged()
            }
        }
    }

    fun formatAuthError(err: Exception): String {
        if (err is FirebaseNetworkException) {
            return appContext.getString(R.string.cloud_network_error)
        }
        if (err is FirebaseAuthRecentLoginRequiredException) {
            return appContext.getString(R.string.cloud_delete_account_recent_login)
        }
        if (err is FirebaseFirestoreException) {
            return when (err.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    appContext.getString(R.string.cloud_error_permission_denied)
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                    appContext.getString(R.string.cloud_network_error)
                else -> appContext.getString(R.string.cloud_sync_failed)
            }
        }
        if (err is FirebaseAuthException) {
            return when (err.errorCode) {
                "ERROR_INVALID_EMAIL" -> appContext.getString(R.string.cloud_error_invalid_email)
                "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL", "ERROR_USER_NOT_FOUND" ->
                    appContext.getString(R.string.cloud_error_wrong_credentials)
                "ERROR_EMAIL_ALREADY_IN_USE" -> appContext.getString(R.string.cloud_error_email_exists)
                "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" ->
                    appContext.getString(R.string.cloud_error_different_provider)
                "ERROR_USER_DISABLED" -> appContext.getString(R.string.cloud_error_user_disabled)
                "ERROR_USER_TOKEN_EXPIRED", "ERROR_INVALID_USER_TOKEN" ->
                    appContext.getString(R.string.cloud_error_session_expired)
                "ERROR_WEAK_PASSWORD" -> appContext.getString(R.string.cloud_error_weak_password)
                "ERROR_TOO_MANY_REQUESTS" -> appContext.getString(R.string.cloud_error_too_many_requests)
                "ERROR_OPERATION_NOT_ALLOWED" -> appContext.getString(R.string.cloud_error_email_disabled)
                "ERROR_REQUIRES_RECENT_LOGIN" -> appContext.getString(R.string.cloud_delete_account_recent_login)
                else -> appContext.getString(R.string.cloud_auth_failed)
            }
        }
        return appContext.getString(R.string.cloud_auth_failed)
    }

    companion object {
        private const val DEFAULT_PROFILE_ID = "main"

        @Volatile
        private var instance: CloudSyncManager? = null

        fun getInstance(context: Context): CloudSyncManager {
            return instance ?: synchronized(this) {
                instance ?: CloudSyncManager(context.applicationContext).also { instance = it }
            }
        }

        fun scheduleSyncIfSignedIn(context: Context) {
            getInstance(context).scheduleSyncIfSignedIn()
        }

        private fun sanitizeFirestoreId(raw: String, fallback: String): String {
            val cleaned = raw.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
            return if (cleaned.isNotEmpty()) cleaned else fallback
        }

        private fun utcDateFormat(): SimpleDateFormat =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }

        private fun utcDateTimeFormat(): SimpleDateFormat =
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }

        private fun epochDayToIso(epochDay: Long): String =
            utcDateFormat().format(Date(epochDay * 86_400_000L))

        private fun isoToEpochDay(iso: String): Long? {
            val trimmed = iso.trim()
            if (trimmed.length < 10) return null
            val datePart = trimmed.substring(0, 10)
            return runCatching {
                val parsed = utcDateFormat().parse(datePart) ?: return@runCatching null
                parsed.time / 86_400_000L
            }.getOrNull()
        }

        private fun isoDateTimeFromMs(ms: Long): String =
            utcDateTimeFormat().format(Date(ms))

        private fun parseIsoDateTimeMs(iso: String): Long? =
            runCatching { utcDateTimeFormat().parse(iso.trim())?.time }.getOrNull()

        private fun plainTextToHtml(text: String): String {
            if (text.isBlank()) return "<p></p>"
            return text.split('\n').joinToString("") { line ->
                val escaped = line
                    .replace("&", "&amp;")
                    .replace("<", "&lt;")
                    .replace(">", "&gt;")
                "<p>$escaped</p>"
            }
        }

        private fun stripHtmlSimple(html: String): String =
            html.replace(Regex("</p\\s*>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("<[^>]+>"), "")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&nbsp;", " ")
                .trim()

        private fun parsePendingDisableMap(rawJson: String?): HashMap<String, Any>? {
            if (rawJson.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(rawJson)
                val map = hashMapOf<String, Any>(
                    "id" to obj.optString("id", "pending").take(80),
                    "actionType" to obj.optString("actionType", "disable_device_owner").take(40),
                    "label" to obj.optString("label", "Protection unlock").take(120),
                    "requestedAtMs" to obj.optLong("requestedAtMs", 0L).coerceAtLeast(0L),
                    "readyAtMs" to obj.optLong("readyAtMs", 0L).coerceAtLeast(0L)
                )
                val shield = obj.optString("shieldKey", "")
                if (shield.isNotBlank()) map["shieldKey"] = shield.take(40)
                val mode = obj.optString("mode", "")
                if (mode.isNotBlank()) map["mode"] = mode.take(30)
                map
            }.getOrNull()
        }
    }
}
