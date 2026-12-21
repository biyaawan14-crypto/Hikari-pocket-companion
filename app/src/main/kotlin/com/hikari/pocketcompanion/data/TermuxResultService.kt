package com.hikari.pocketcompanion.data

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.IBinder
import android.util.Log

/**
 * Menerima callback hasil dari Termux RUN_COMMAND.
 *
 * Termux mengirim PendingIntent hasil dengan Bundle "result" berisi
 * stdout, stderr, exitCode, err, errmsg. Extras langsung juga didukung.
 *
 * Service biasa (bukan IntentService yang sudah deprecated). Pekerjaannya cuma
 * menyalin Bundle dan menyelesaikan CompletableDeferred, jadi aman di main thread.
 */
class TermuxResultService : Service() {

    companion object {
        const val EXTRA_EXECUTION_ID = "execution_id"
        private const val TAG = "HikariTermuxResult"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            handle(intent)
        } finally {
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun handle(intent: Intent?) {
        if (intent == null) return

        val id = intent.getIntExtra(EXTRA_EXECUTION_ID, -1)
        if (id < 0) {
            Log.w(TAG, "Callback Termux tanpa execution_id")
            return
        }

        val bundle = intent.getBundleExtra("result") ?: intent.extras
        if (bundle == null) {
            TermuxAgentBridge.completeError(id, "Hikari tidak menerima hasil dari Termux.")
            return
        }
        TermuxAgentBridge.complete(id, Bundle(bundle))
    }
}
