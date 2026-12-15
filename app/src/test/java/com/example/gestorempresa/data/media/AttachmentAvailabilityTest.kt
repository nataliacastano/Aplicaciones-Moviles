package com.example.gestorempresa.data.media

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Test

class AttachmentAvailabilityTest {
    @Test fun distinguishesLocalMissingEmptyAndOutsideCompany() {
        val root = Files.createTempDirectory("attachment-test").toFile()
        try {
            val company = root.resolve("company").apply { mkdirs() }
            val local = company.resolve("document.pdf").apply { writeText("%PDF-test") }
            val empty = company.resolve("empty.pdf").apply { writeText("") }
            val outside = root.resolve("other.pdf").apply { writeText("%PDF-other") }
            assertEquals(AttachmentAvailability.LOCAL, attachmentAvailability(local.path, company))
            assertEquals(AttachmentAvailability.NOT_ON_DEVICE, attachmentAvailability("", company))
            assertEquals(AttachmentAvailability.NOT_ON_DEVICE, attachmentAvailability(company.resolve("missing.pdf").path, company))
            assertEquals(AttachmentAvailability.NOT_ON_DEVICE, attachmentAvailability(outside.path, company))
            assertEquals(AttachmentAvailability.UNREADABLE, attachmentAvailability(empty.path, company))
            assertEquals(AttachmentAvailability.UNREADABLE, attachmentAvailability(company.path, company))
        } finally { root.deleteRecursively() }
    }

    @Test fun sameNameInDifferentFoldersDoesNotGrantAccess() {
        val root = Files.createTempDirectory("attachment-test").toFile()
        try {
            val company = root.resolve("company").apply { mkdirs() }
            val other = root.resolve("company-other").apply { mkdirs() }
            val file = other.resolve("contract.pdf").apply { writeText("%PDF-test") }
            assertEquals(AttachmentAvailability.NOT_ON_DEVICE, attachmentAvailability(file.path, company))
            assertEquals(AttachmentAvailability.NOT_ON_DEVICE, attachmentAvailability(company.resolve("../company-other/contract.pdf").path, company))
        } finally { root.deleteRecursively() }
    }
}
