package com.hxxp.sable.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import java.io.InputStream

/** The clean-up may remove a leftover empty file, and must never remove anything else. */
class EmptyDocumentTest {

    private var deletes = 0

    private fun discard(size: () -> Long?, open: () -> InputStream?) =
        EmptyDocument.discard(reportedSize = size, open = open, delete = { deletes++ })

    private val noBytes = { ByteArray(0).inputStream() }

    @Test
    fun aFileReportedAndReadAsEmpty_isDeleted() {
        discard({ 0L }, noBytes)
        assertEquals(1, deletes)
    }

    @Test
    fun aGoodBackupWhoseDownloadFails_isKept() {
        // An offline cloud provider: it knows the size, but its stream just ends.
        discard({ 190_493L }, noBytes)
        assertEquals(0, deletes)
    }

    @Test
    fun anUnknownSize_isKept() {
        discard({ null }, noBytes)
        assertEquals(0, deletes)
    }

    @Test
    fun aStaleZeroSize_withContentToRead_isKept() {
        discard({ 0L }, { byteArrayOf(0).inputStream() }) // a single zero byte is content
        assertEquals(0, deletes)
    }

    @Test
    fun anythingUnreadable_isKept_andNothingIsThrown() {
        discard({ 0L }, { null })
        discard({ 0L }, { throw IOException("offline") })
        discard({ throw SecurityException("no access") }, noBytes)
        assertEquals(0, deletes)
    }

    @Test
    fun aProviderThatRefusesToDelete_doesNotThrow() {
        EmptyDocument.discard({ 0L }, noBytes, { throw UnsupportedOperationException() })
    }
}
