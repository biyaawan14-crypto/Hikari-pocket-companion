package com.hikari.pocketcompanion.data

import android.app.IntentService
import android.content.Intent
import android.util.Log

/**
 * Menerima callback hasil dari Termux RUN_COMMAND.
 *
 * Termux akan mengirim PendingIntent hasil dengan extras:
 * - stdout, stderr, exitCode, err, errmsg (sesuai kontrak RUN_COMMAND).
 * Bundle "result" juga didukung untuk kompatibilitas.
 */
class TermuxResultService : IntentService("HikariTermuxResult") {

    companion object {
        const val EXTRA_EXECUTION_ID = "execution_id"
        private const val TAG = "HikariTermuxResult"
    }

    override fun onHandleIntent(intent: Intent?) {
        if (intent == null) return

        val id = intent.getIntExtra(EXTRA_EXECUTION_ID, -1)
        if (id < 0) {
            Log.w(TAG, "Callback Termux tanpa execution_id")
            return
        }

        // Termux RUN_COMMAND menaruh hasil sebagai extras; beberapa implementasi
        // juga menaruhnya di dalam Bundle "result".
        val bundle = intent.getBundleExtra("result") ?: intent.extras
        if (bundle == null) {
            TermuxAgentBridge.completeError(id, "Hikari tidak menerima hasil dari Termux.")
            return
        }

        TermuxAgentBridge.complete(id, bundle)
    }
}
