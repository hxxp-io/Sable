package com.hxxp.sable.ui.settings

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.InputStream

/**
 * Cleans up after a backup that never got written.
 *
 * The system "save as" picker creates the file the moment the user taps Save, before Sable has written
 * a byte. If the export then can't go ahead, what is left is a 0-byte file with a perfectly ordinary
 * backup name - and someone who trusts it finds out only after their data is gone (Part F honesty).
 *
 * The file may equally be an older, GOOD backup the user picked to overwrite, so this errs towards
 * keeping: it deletes only on two independent signs of emptiness. It is best effort, which is why the
 * failure messages also tell the user not to rely on the file.
 */
internal object EmptyDocument {

    /** Delete the document at [uri] if it is certainly empty. Never throws. Blocking; call off-main. */
    fun discard(resolver: ContentResolver, uri: Uri) = discard(
        reportedSize = { reportedSize(resolver, uri) },
        open = { resolver.openInputStream(uri) },
        delete = { DocumentsContract.deleteDocument(resolver, uri) },
    )

    /**
     * The rule, separated from Android so it can be tested. Both signs are required: the size a provider
     * reports can be missing, and a cloud provider that fails to fetch a file can hand back a stream that
     * simply ends, which on its own looks just like an empty file.
     */
    fun discard(reportedSize: () -> Long?, open: () -> InputStream?, delete: () -> Unit) {
        runCatching {
            if (reportedSize() != 0L) return // has content, or the provider doesn't say
            val readsAsEmpty = open()?.use { it.read() == -1 } ?: false
            if (readsAsEmpty) delete()
        }
    }

    private fun reportedSize(resolver: ContentResolver, uri: Uri): Long? =
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (column >= 0 && cursor.moveToFirst() && !cursor.isNull(column)) cursor.getLong(column) else null
        }
}
