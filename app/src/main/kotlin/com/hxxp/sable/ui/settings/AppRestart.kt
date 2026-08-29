package com.hxxp.sable.ui.settings

import android.content.Context
import android.content.Intent

/**
 * Relaunches Sable into a clean first run and kills the current process.
 *
 * Used only by the true-delete flow. After [com.hxxp.sable.data.db.DataWipe] has removed the database
 * and destroyed the key, the live [com.hxxp.sable.SableApplication] still holds an open (now
 * file-less) database handle and every repository built over it. Restarting is the only way to
 * guarantee those are rebuilt from nothing rather than left pointing at storage that no longer
 * exists.
 *
 * It is also a security step in its own right: process death is what removes the decrypted SQLCipher
 * passphrase from heap memory. [com.hxxp.sable.data.crypto.DatabaseKeyManager] documents honestly
 * that the key necessarily lives in the heap for the life of the open database — this is the moment
 * that stops being true.
 */
object AppRestart {

    /**
     * Starts the launcher activity in a fresh task, then terminates this process.
     *
     * The `startActivity` is handed to the system before the process dies, so ActivityManager brings
     * the app back up on a clean [android.app.Application] instance. If the launch intent cannot be
     * resolved (it always can for an installed app, but the API is nullable) the process still exits
     * — coming back to a wiped-but-live UI would be worse than a cold restart.
     */
    fun restartToFirstRun(context: Context) {
        val appContext = context.applicationContext
        appContext.packageManager.getLaunchIntentForPackage(appContext.packageName)?.let { intent ->
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            appContext.startActivity(intent)
        }
        Runtime.getRuntime().exit(0)
    }
}
