package com.kiosk.launcher.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.KioskNetworkPolicy
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.service.KioskDnsVpnService
import com.kiosk.launcher.service.KioskGuardAccessibilityService
import com.kiosk.launcher.sync.CloudSyncManager

/**
 * 6-Step real device readiness checklist covering Device Owner, Default Launcher,
 * Accessibility Guard, Draw Over Apps, Battery Optimization exemption, and DNS Shield.
 */
class OnboardingChecklistActivity : AppCompatActivity() {

    private lateinit var prefs: KioskPreferences
    private lateinit var policy: DevicePolicyHelper

    private lateinit var scoreText: TextView
    private lateinit var progressBar: LinearProgressIndicator
    private lateinit var rowsContainer: LinearLayout
    private lateinit var completeButton: MaterialButton

    private val homePickerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            policy.applyPolicy()
            renderChecklist()
        }

    private val vpnConsentLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            if (res.resultCode == RESULT_OK) {
                prefs.vpnDnsEnabled = true
                runCatching { startService(Intent(this, KioskDnsVpnService::class.java)) }
                policy.applyPolicy()
            }
            renderChecklist()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_onboarding_checklist)

        prefs = KioskPreferences(this)
        policy = DevicePolicyHelper(this)

        val toolbar = findViewById<MaterialToolbar>(R.id.checklistToolbar)
        toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        toolbar.setNavigationOnClickListener { finish() }

        scoreText = findViewById(R.id.checklistScoreText)
        progressBar = findViewById(R.id.checklistProgressBar)
        rowsContainer = findViewById(R.id.checklistRowsContainer)
        completeButton = findViewById(R.id.checklistCompleteButton)

        completeButton.setOnClickListener {
            policy.applyPolicy()
            CloudSyncManager.scheduleSyncIfSignedIn(this)
            Toast.makeText(this, R.string.checklist_applied_toast, Toast.LENGTH_SHORT).show()
            finish()
        }

        AppearanceController.applyGlobalTheme(this, prefs)
    }

    override fun onResume() {
        super.onResume()
        renderChecklist()
    }

    private data class CheckStep(
        val title: String,
        val detail: String,
        val passed: Boolean,
        val actionLabel: String,
        val onFix: () -> Unit
    )

    private fun renderChecklist() {
        val powerManager = getSystemService(PowerManager::class.java)
        val hasDeviceOwner = policy.isDeviceOwner
        val isHome = policy.isDefaultLauncher
        val hasAccessibility = isAccessibilityEnabled()
        val hasOverlay = Settings.canDrawOverlays(this)
        val hasBattery = powerManager?.isIgnoringBatteryOptimizations(packageName) == true
        val hasDnsShield = KioskNetworkPolicy.normalizeDnsMode(prefs.privateDnsMode) !=
            KioskNetworkPolicy.DNS_MODE_AUTO || prefs.vpnDnsEnabled

        val steps = listOf(
            CheckStep(
                title = getString(R.string.check_step_owner_title),
                detail = if (hasDeviceOwner) getString(R.string.check_step_owner_ok)
                else getString(R.string.check_step_owner_missing),
                passed = hasDeviceOwner,
                actionLabel = getString(R.string.copy_command),
                onFix = {
                    val cb = getSystemService(ClipboardManager::class.java)
                    cb?.setPrimaryClip(
                        ClipData.newPlainText("adb", DevicePolicyHelper.PROVISION_COMMAND)
                    )
                    Toast.makeText(this, R.string.provision_copied, Toast.LENGTH_SHORT).show()
                }
            ),
            CheckStep(
                title = getString(R.string.check_step_home_title),
                detail = if (isHome) getString(R.string.check_step_home_ok)
                else getString(R.string.check_step_home_missing),
                passed = isHome,
                actionLabel = getString(R.string.check_fix_button),
                onFix = {
                    if (policy.pinAsHomeLauncher()) {
                        prefs.kioskEnabled = true
                        policy.applyPolicy()
                        renderChecklist()
                    } else {
                        prefs.grantTemporaryAdminWindow(prefs.adminUnlockMinutes)
                        policy.applyPolicy()
                        runCatching { homePickerLauncher.launch(policy.homePickerIntent()) }
                    }
                }
            ),
            CheckStep(
                title = getString(R.string.check_step_access_title),
                detail = if (hasAccessibility) getString(R.string.check_step_access_ok)
                else getString(R.string.check_step_access_missing),
                passed = hasAccessibility,
                actionLabel = getString(R.string.check_fix_button),
                onFix = {
                    prefs.grantTemporaryAdminWindow(prefs.adminUnlockMinutes)
                    policy.applyPolicy()
                    runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                }
            ),
            CheckStep(
                title = getString(R.string.check_step_overlay_title),
                detail = if (hasOverlay) getString(R.string.check_step_overlay_ok)
                else getString(R.string.check_step_overlay_missing),
                passed = hasOverlay,
                actionLabel = getString(R.string.check_fix_button),
                onFix = {
                    prefs.grantTemporaryAdminWindow(prefs.adminUnlockMinutes)
                    policy.applyPolicy()
                    runCatching {
                        startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:$packageName")
                            )
                        )
                    }
                }
            ),
            CheckStep(
                title = getString(R.string.check_step_battery_title),
                detail = if (hasBattery) getString(R.string.check_step_battery_ok)
                else getString(R.string.check_step_battery_missing),
                passed = hasBattery,
                actionLabel = getString(R.string.check_fix_button),
                onFix = {
                    prefs.grantTemporaryAdminWindow(prefs.adminUnlockMinutes)
                    policy.applyPolicy()
                    val intent = Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:$packageName")
                    )
                    if (!runCatching { startActivity(intent); true }.getOrDefault(false)) {
                        runCatching {
                            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        }
                    }
                }
            ),
            CheckStep(
                title = getString(R.string.check_step_dns_title),
                detail = if (hasDnsShield) getString(R.string.check_step_dns_ok)
                else getString(R.string.check_step_dns_missing),
                passed = hasDnsShield,
                actionLabel = getString(R.string.check_enable_dns_button),
                onFix = {
                    prefs.privateDnsMode = KioskNetworkPolicy.DNS_MODE_CLEANBROWSING
                    val prep = if (!policy.isDeviceOwner) {
                        runCatching { VpnService.prepare(this) }.getOrNull()
                    } else null
                    if (prep != null) {
                        vpnConsentLauncher.launch(prep)
                    } else {
                        prefs.vpnDnsEnabled = true
                        policy.applyPolicy()
                        renderChecklist()
                    }
                }
            )
        )

        val passedCount = steps.count { it.passed }
        scoreText.text = getString(R.string.checklist_score_fmt, passedCount, steps.size)
        progressBar.max = steps.size
        progressBar.progress = passedCount

        rowsContainer.removeAllViews()
        steps.forEachIndexed { idx, step ->
            val card = MaterialCardView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) topMargin = dp(10)
                }
                radius = dp(16).toFloat()
                strokeWidth = dp(1)
                strokeColor = ContextCompat.getColor(this@OnboardingChecklistActivity, R.color.divider_rim)
                setCardBackgroundColor(ContextCompat.getColor(this@OnboardingChecklistActivity, R.color.surface_elevated))
                cardElevation = 0f
            }

            val inner = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
            }

            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val titleView = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                text = "${idx + 1}. ${step.title}"
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@OnboardingChecklistActivity, R.color.text_primary))
            }

            val statusView = TextView(this).apply {
                text = if (step.passed) getString(R.string.perm_status_granted) else getString(R.string.perm_status_missing)
                textSize = 12f
                setTextColor(
                    ContextCompat.getColor(
                        this@OnboardingChecklistActivity,
                        if (step.passed) android.R.color.holo_green_dark else android.R.color.holo_red_dark
                    )
                )
            }

            header.addView(titleView)
            header.addView(statusView)
            inner.addView(header)

            inner.addView(TextView(this).apply {
                text = step.detail
                textSize = 12f
                setPadding(0, dp(6), 0, 0)
                setTextColor(ContextCompat.getColor(this@OnboardingChecklistActivity, R.color.text_secondary))
            })

            if (!step.passed) {
                inner.addView(MaterialButton(this).apply {
                    text = step.actionLabel
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(10) }
                    setOnClickListener { step.onFix() }
                })
            }

            card.addView(inner)
            rowsContainer.addView(card)
        }
    }

    private fun isAccessibilityEnabled(): Boolean {
        val enabled = Settings.Secure.getInt(contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1
        if (!enabled) return false
        val services = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        val expected = ComponentName(this, KioskGuardAccessibilityService::class.java).flattenToString()
        return services.contains(expected, ignoreCase = true)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
