package com.example.gestorempresa.ui.home

import com.example.gestorempresa.domain.phone.InternationalPhones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneFormattingTest {
    @Test fun equivalentSpanishPhoneSpacingNormalizesToTheSameNumber() {
        val variants = listOf("611222333", "611 222 333", "611 22 23 33", "6112 22333")
        val normalized = variants.map { InternationalPhones.toE164(it, "ES") }

        assertEquals(listOf("+34611222333", "+34611222333", "+34611222333", "+34611222333"), normalized)
    }

    @Test fun rejectsTextAndExtensionsInsteadOfSilentlyChangingThePhone() {
        assertNull(InternationalPhones.toE164("611abc333", "ES"))
        assertNull(InternationalPhones.toE164("611222333 ext 2", "ES"))
        assertNull(InternationalPhones.toE164("000000000", "ES"))
    }

    @Test fun keepsItalySignificantLeadingZeroAndMatchesWebExamples() {
        assertEquals("+390669823318", InternationalPhones.toE164("06 6982 3318", "IT"))
        assertEquals("+33612345678", InternationalPhones.toE164("06 12 34 56 78", "FR"))
    }
}
