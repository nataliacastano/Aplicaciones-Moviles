package com.example.gestorempresa

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.gestorempresa.ui.quickregistration.openQuickRegistrationWeb
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QuickRegistrationBrowserTest {
    @Test fun invitationUsesBrowsableHttpsFragment() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var launched: Intent? = null
        val recording = object : ContextWrapper(context) {
            override fun startActivity(intent: Intent) { launched = intent }
        }
        val token = "A".repeat(26)
        openQuickRegistrationWeb(recording, token)
        val intent = requireNotNull(launched)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE))
        assertEquals("https", intent.data?.scheme)
        assertEquals("gestor-empresa-74d8b.web.app", intent.data?.host)
        assertEquals(token, intent.data?.fragment)
        assertNull(intent.data?.query)
    }

    @Test fun invalidInvitationDoesNotLaunchBrowser() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var launched = false
        val recording = object : ContextWrapper(context) {
            override fun startActivity(intent: Intent) { launched = true }
        }
        openQuickRegistrationWeb(recording, "invalid?token")
        assertFalse(launched)
    }
}
