package com.example.gestorempresa.data.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebaseInvalidRefreshTokenTest {
    @Test fun recognizesInvalidRefreshTokenThroughWrappedFirebaseCauses() {
        val error = IllegalStateException("Firebase authentication failed", RuntimeException("[ INVALID_REFRESH_TOKEN ]"))
        assertTrue(error.isInvalidRefreshTokenFailure())
    }

    @Test fun doesNotClassifyTransientNetworkErrorsAsInvalidCredentials() {
        assertFalse(IllegalStateException("Unable to resolve host").isInvalidRefreshTokenFailure())
    }
}
