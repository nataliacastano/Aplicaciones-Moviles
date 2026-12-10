package com.example.gestorempresa.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FirebaseEnvironmentTest {
    @Test fun releaseNeverUsesAnEmulatorEvenIfAnOldHostIsPresent() {
        assertNull(firebaseEmulatorHostForVariant(isDebug = false, configuredHost = "127.0.0.1"))
        assertNull(firebaseEmulatorHostForVariant(isDebug = false, configuredHost = "10.0.2.2"))
    }

    @Test fun debugUsesEmulatorOnlyWhenAnExplicitGradleHostIsProvided() {
        assertNull(firebaseEmulatorHostForVariant(isDebug = true, configuredHost = ""))
        assertNull(firebaseEmulatorHostForVariant(isDebug = true, configuredHost = "   "))
        assertEquals("127.0.0.1", firebaseEmulatorHostForVariant(isDebug = true, configuredHost = " 127.0.0.1 "))
    }
}
