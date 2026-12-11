package com.example.gestorempresa.ui.quickregistration

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class QuickRegistrationSharingTest {
    private val invitationId = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"

    @Test fun shareUsesAndroidSharesheetPayloadWithInvitationFragment() {
        val intent = QuickRegistrationSharing.shareIntent(invitationId)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()

        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("text/plain", intent.type)
        assertEquals("https://gestor-empresa-74d8b.web.app", QuickRegistrationSharing.PUBLIC_WEB_URL)
        assertTrue(text.contains("${QuickRegistrationSharing.PUBLIC_WEB_URL}/#$invitationId"))
    }

    @Test fun emailIntentUsesMailtoRecipientSubjectAndInvitationLink() {
        val intent = QuickRegistrationSharing.emailIntent(" admin@example.test ", invitationId)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()

        assertEquals(Intent.ACTION_SENDTO, intent.action)
        assertEquals("mailto", intent.data?.scheme)
        assertEquals("mailto:", intent.dataString)
        assertEquals("admin@example.test", intent.getStringArrayExtra(Intent.EXTRA_EMAIL)?.single())
        assertEquals(QuickRegistrationSharing.EMAIL_SUBJECT, intent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertTrue(text.contains("${QuickRegistrationSharing.PUBLIC_WEB_URL}/#$invitationId"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun emailIntentRejectsMissingRecipient() {
        QuickRegistrationSharing.emailIntent("   ", invitationId)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invitationLinkRejectsMalformedToken() {
        QuickRegistrationSharing.invitationUrl("123456")
    }
}
