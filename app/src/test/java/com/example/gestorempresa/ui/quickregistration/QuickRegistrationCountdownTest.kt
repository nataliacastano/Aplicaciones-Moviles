package com.example.gestorempresa.ui.quickregistration

import org.junit.Assert.assertEquals
import org.junit.Test

class QuickRegistrationCountdownTest {
    @Test fun invitationUsesMinutesAndSecondsAndClampsExpiredTime() {
        assertEquals("04:59", invitationRemaining(299_000L, 0L))
        assertEquals("00:00", invitationRemaining(0L, 1L))
    }

    @Test fun sessionUsesHoursMinutesSeconds() {
        assertEquals("01:59:41", sessionRemaining(7_181_000L, 0L))
        assertEquals("00:29:59", sessionRemaining(1_799_000L, 0L))
        assertEquals("00:00:00", sessionRemaining(0L, 1L))
    }
}
