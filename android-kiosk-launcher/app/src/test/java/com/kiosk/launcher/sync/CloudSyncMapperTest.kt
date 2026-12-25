package com.kiosk.launcher.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kiosk.launcher.admin.DevicePolicyHelper
import com.kiosk.launcher.admin.KioskNetworkPolicy
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.HabitCategories
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import com.kiosk.launcher.selfimprovement.TaskPriorities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CloudSyncMapperTest {

    private lateinit var context: Context
    private lateinit var prefs: KioskPreferences
    private lateinit var policy: DevicePolicyHelper
    private lateinit var repo: SelfImprovementRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kiosk_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        prefs = KioskPreferences(context)
        policy = DevicePolicyHelper(context)
        repo = SelfImprovementRepository(context)
    }

    @Test
    fun configuredApiKeyAndGoogleWebClientIdEnableCloudAuthAndStartSignedOut() {
        assertTrue(CloudSyncManager.isConfigured(context))
        assertTrue(CloudSyncManager.isGoogleSignInConfigured(context))
        assertFalse(CloudSyncManager.isSignedIn(context))
    }

    @Test
    fun epochDayAndIsoRoundTripIsDeterministic() {
        val day = 20_400L
        val iso = CloudSyncMapper.epochDayToIso(day)
        assertTrue(Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(iso))
        assertEquals(day, CloudSyncMapper.isoToEpochDay(iso))
    }

    @Test
    fun devicePayloadIncludesStrictRequiredAndAllowedKeysOnly() {
        prefs.kioskEnabled = true
        prefs.kioskMode = KioskPreferences.MODE_MULTI
        prefs.setAllowedPackages(setOf("org.wikipedia", "com.android.dialer"))
        prefs.setDomains(setOf("wikipedia.org"))
        prefs.setInAppBrowserWhitelist(listOf("com.Slack", "org.example.bank"))
        prefs.privateDnsMode = KioskNetworkPolicy.DNS_MODE_CLOUDFLARE

        val payload = CloudSyncMapper.buildDevicePolicyPayload(
            context = context,
            uid = "user_123",
            prefs = prefs,
            policy = policy,
            deviceLabelOverride = "Pixel 9",
            nowMs = 1_750_000_000_000L
        )

        val required = setOf(
            "ownerId",
            "deviceId",
            "deviceLabel",
            "platform",
            "kioskMode",
            "kioskTitle",
            "allowedPackages",
            "allowedDomains",
            "lastModifiedBy",
            "updatedAtMs"
        )
        assertTrue(payload.keys.containsAll(required))
        assertEquals("user_123", payload["ownerId"])
        assertEquals("android", payload["platform"])
        assertEquals("multi_app", payload["kioskMode"])
        assertEquals("mobile_app", payload["lastModifiedBy"])
        assertEquals("Pixel 9", payload["deviceLabel"])

        @Suppress("UNCHECKED_CAST")
        val shields = payload["blockerShields"] as Map<String, Any?>
        assertEquals("cloudflare", shields["familyDnsMode"])
        assertEquals(listOf("com.Slack", "org.example.bank"), shields["inAppBrowserWhitelist"])
    }

    @Test
    fun selfImprovementPayloadMapsHabitsTasksAndStreaksAccurately() {
        repo.whyIStarted = "Clear mind every morning"
        repo.addHabit("Cold shower", HabitCategories.DISCIPLINE)
        repo.addTask("Read 20 pages", TaskPriorities.HIGH, "21:00")
        repo.markCleanDay()
        repo.logUrgeVictory()

        val payload = CloudSyncMapper.buildSelfImprovementPayload(
            uid = "user_123",
            prefs = prefs,
            repo = repo,
            nowMs = 1_750_000_000_000L
        )

        assertEquals("user_123", payload["ownerId"])
        assertEquals(1, payload["cleanStreakDays"])
        assertEquals(1, payload["urgeVictories"])
        assertEquals("Clear mind every morning", payload["whyIStarted"])
        assertEquals("mobile_app", payload["lastModifiedBy"])

        @Suppress("UNCHECKED_CAST")
        val habits = payload["habits"] as List<Map<String, Any?>>
        assertEquals(1, habits.size)
        assertEquals("Cold shower", habits[0]["title"])

        @Suppress("UNCHECKED_CAST")
        val tasks = payload["tasks"] as List<Map<String, Any?>>
        assertEquals(1, tasks.size)
        assertEquals("Read 20 pages", tasks[0]["title"])
    }

    @Test
    fun remotePolicyAppliesOnlyWhenNewerAndAuthoredByWebConsole() {
        val staleMobile = mapOf<String, Any?>(
            "lastModifiedBy" to "mobile_app",
            "updatedAtMs" to 999_999L,
            "kioskMode" to "kiosk_browser"
        )
        assertFalse(CloudSyncMapper.applyRemoteDevicePolicyIfNewer(prefs, staleMobile, lastSyncedMs = 100L))

        val staleWeb = mapOf<String, Any?>(
            "lastModifiedBy" to "web_simulator",
            "updatedAtMs" to 100L,
            "kioskMode" to "kiosk_browser"
        )
        assertFalse(CloudSyncMapper.applyRemoteDevicePolicyIfNewer(prefs, staleWeb, lastSyncedMs = 100L))

        val newerWeb = mapOf<String, Any?>(
            "lastModifiedBy" to "web_simulator",
            "updatedAtMs" to 2_000L,
            "kioskMode" to "kiosk_browser",
            "allowedPackages" to listOf("com.example.reader"),
            "allowedDomains" to listOf("khanacademy.org"),
            "blockerShields" to mapOf(
                "familyDnsMode" to "cleanbrowsing",
                "blockAllInAppBrowsers" to true,
                "blockShortFormFeeds" to true,
                "inAppBrowserWhitelist" to listOf("com.example.reader", "com.Slack")
            )
        )
        assertTrue(CloudSyncMapper.applyRemoteDevicePolicyIfNewer(prefs, newerWeb, lastSyncedMs = 100L))
        assertEquals(KioskPreferences.MODE_BROWSER, prefs.kioskMode)
        assertEquals(setOf("com.example.reader"), prefs.allowedPackages())
        assertEquals(setOf("khanacademy.org"), prefs.domains())
        assertEquals(KioskNetworkPolicy.DNS_MODE_CLEANBROWSING, prefs.privateDnsMode)
        assertTrue(prefs.blockAllInAppBrowsers)
        assertEquals(setOf("com.example.reader", "com.Slack"), prefs.inAppBrowserWhitelist())

        // Subsequent newer remote update still applies because runRemotePolicyApply kept floor at 2_000L.
        val newerSecondWeb = mapOf<String, Any?>(
            "lastModifiedBy" to "web_simulator",
            "updatedAtMs" to 3_000L,
            "hardwareLocks" to mapOf("blockPasswordClipboard" to true)
        )
        assertTrue(CloudSyncMapper.applyRemoteDevicePolicyIfNewer(prefs, newerSecondWeb, lastSyncedMs = 2_000L))
        assertTrue(prefs.blockPasswordClipboard)
    }

    @Test
    fun localPolicyToggleBeatsOlderOrEqualRemoteSnapshotAndDoesNotRevertClipboard() {
        val initialRemote = mapOf<String, Any?>(
            "lastModifiedBy" to "web_simulator",
            "updatedAtMs" to 5_000L,
            "hardwareLocks" to mapOf("blockPasswordClipboard" to true)
        )
        assertTrue(CloudSyncMapper.applyRemoteDevicePolicyIfNewer(prefs, initialRemote, lastSyncedMs = 0L))
        assertTrue(prefs.blockPasswordClipboard)

        // User disables clipboard blocking locally; monotonic policy timestamp exceeds remote 5_000L.
        prefs.blockPasswordClipboard = false
        assertFalse(prefs.blockPasswordClipboard)
        val localStamp = prefs.localPolicyUpdatedAtMs
        assertTrue(localStamp > 5_000L)

        // Re-delivery of remote doc at localStamp or earlier must NOT re-enable clipboard blocking.
        val staleOrEqualRemote = mapOf<String, Any?>(
            "lastModifiedBy" to "web_simulator",
            "updatedAtMs" to localStamp,
            "hardwareLocks" to mapOf("blockPasswordClipboard" to true)
        )
        assertFalse(CloudSyncMapper.applyRemoteDevicePolicyIfNewer(prefs, staleOrEqualRemote, lastSyncedMs = 5_000L))
        assertFalse(prefs.blockPasswordClipboard)

        // Transient non-policy flags like lockScreenPending do not advance policy timestamp.
        prefs.lockScreenPending = true
        assertEquals(localStamp, prefs.localPolicyUpdatedAtMs)
    }

    @Test
    fun richNoteRoundTripPreservesHtmlFontFamilyAndFontSize() {
        val richHtml =
            "<h1>Plan</h1><p><strong>Bold</strong> <em>Italic</em> <u>Under</u> <s>Strike</s></p>" +
                "<ul><li>One</li></ul><ol><li>First</li></ol>" +
                "<p><input type=\"checkbox\" checked> <span>Done</span></p>" +
                "<blockquote>Steady</blockquote><code>focus</code><hr>" +
                "<table><thead><tr><th>Item</th></tr></thead><tbody><tr><td>Walk</td></tr></tbody></table>"

        val id = repo.addNote(
            title = "Daily Blueprint",
            body = richHtml,
            notebook = "Goals & Vision",
            tags = listOf("focus"),
            fontFamily = "serif",
            fontSize = "lg"
        )!!
        val saved = repo.notes().first { it.id == id }
        assertEquals("serif", saved.fontFamily)
        assertEquals("lg", saved.fontSize)
        assertTrue(saved.body.contains("<table>"))
        assertTrue(saved.body.contains("<input type=\"checkbox\" checked>"))

        // Plain-text search finds content across tags without matching tag names.
        assertEquals(1, repo.notes("", "steady").size)
        assertEquals(0, repo.notes("", "blockquote").size)

        val payload = CloudSyncMapper.buildSelfImprovementPayload(
            uid = "user_123",
            prefs = prefs,
            repo = repo,
            nowMs = 1_750_000_000_000L
        )
        @Suppress("UNCHECKED_CAST")
        val notesOut = payload["notes"] as List<Map<String, Any?>>
        assertEquals(1, notesOut.size)
        assertEquals("serif", notesOut[0]["fontFamily"])
        assertEquals("lg", notesOut[0]["fontSize"])
        assertEquals(saved.body, notesOut[0]["htmlContent"])

        val remote = mapOf<String, Any?>(
            "lastModifiedBy" to "web_simulator",
            "updatedAtMs" to 9_999_999_999L,
            "notes" to listOf(
                mapOf(
                    "id" to "web_n1",
                    "title" to "Web Note",
                    "notebook" to "Diary",
                    "fontFamily" to "mono",
                    "fontSize" to "xl",
                    "htmlContent" to "<p><strong>Synced</strong> <script>bad()</script><code>ok</code></p>",
                    "pinned" to true,
                    "tags" to listOf("web"),
                    "updatedAt" to "2026-12-25"
                ),
                mapOf(
                    "id" to "legacy_n2",
                    "title" to "Legacy Size",
                    "notebook" to "Notes",
                    "fontSize" to "md",
                    "htmlContent" to "<p>Hello</p>",
                    "updatedAt" to "2026-12-25"
                )
            )
        )
        assertTrue(
            CloudSyncMapper.applyRemoteSelfImprovementIfNewer(
                prefs = prefs,
                repo = repo,
                remote = remote,
                lastSyncedMs = 0L
            )
        )
        val pulled = repo.notes()
        val webNote = pulled.first { it.id == "web_n1" }
        assertEquals("mono", webNote.fontFamily)
        assertEquals("xl", webNote.fontSize)
        assertTrue(webNote.body.contains("<strong>Synced</strong>"))
        assertTrue(webNote.body.contains("<code>ok</code>"))
        assertFalse(webNote.body.contains("<script"))

        val legacyNote = pulled.first { it.id == "legacy_n2" }
        assertEquals("sans", legacyNote.fontFamily)
        assertEquals("base", legacyNote.fontSize)
    }
}
