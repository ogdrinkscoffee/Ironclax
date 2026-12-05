package com.kiosk.launcher.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kiosk.launcher.admin.KioskNetworkPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NetworkDnsDefaultsTest {

    @Test
    fun cleanBrowsingFamilyFilterIsEnabledByDefault() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KioskPreferences(context)

        assertEquals(KioskNetworkPolicy.DNS_MODE_CLEANBROWSING, prefs.privateDnsMode)
        assertTrue(prefs.isPrivateDnsEnabled)
        assertEquals(
            "family-filter-dns.cleanbrowsing.org",
            KioskNetworkPolicy.resolvedDnsHost(prefs.privateDnsMode, prefs.privateDnsHost)
        )
    }

    @Test
    fun disablingPrivateDnsRemembersLastActiveProviderPreset() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = KioskPreferences(context)

        prefs.privateDnsMode = KioskNetworkPolicy.DNS_MODE_CLOUDFLARE
        prefs.privateDnsMode = KioskNetworkPolicy.DNS_MODE_AUTO

        assertFalse(prefs.isPrivateDnsEnabled)
        assertNull(KioskNetworkPolicy.resolvedDnsHost(prefs.privateDnsMode, prefs.privateDnsHost))
        assertEquals(KioskNetworkPolicy.DNS_MODE_CLOUDFLARE, prefs.privateDnsLastPreset)

        // Turning it back on restores Cloudflare rather than losing the admin's choice.
        prefs.privateDnsMode = prefs.privateDnsLastPreset
        assertTrue(prefs.isPrivateDnsEnabled)
        assertEquals(
            KioskNetworkPolicy.CLOUDFLARE_FAMILY_HOST,
            KioskNetworkPolicy.resolvedDnsHost(prefs.privateDnsMode, prefs.privateDnsHost)
        )
    }
}
