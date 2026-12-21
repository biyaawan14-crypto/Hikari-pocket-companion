package com.hikari.pocketcompanion.data

import android.app.IntentService
import android.content.Intent

class TermuxResultService : IntentService("HikariTermuxResult") {
    override fun onHandleIntent(intent: Intent?) {
        intent ?: return

        val id = intent.getIntExtra("execution_id", -1)
        if (id < 0) return

        val bundle = intent.getBundleExtra("result")
        if (bundle == null) {
            TermuxAgentBridge.complete(
                id,
                "Hikari tidak menerima bundle hasil dari Termux."
            )
            return
        }

        val stdout = bundle.getString("stdout").orEmpty()
        val stderr = bundle.getString("stderr").orEmpty()
        val error = bundle.getString("errmsg").orEmpty()
        val err = bundle.getInt("err", android.app.Activity.RESULT_OK)
        val exitCode = bundle.getInt("exitCode", -1)

        val output = buildString {
            if (stdout.isNotBlank()) append(stdout.trim())
            if (stderr.isNotBlank()) {
                if (isNotEmpty()) append("\n")
                append(stderr.trim())
            }
            if (error.isNotBlank()) {
                if (isNotEmpty()) append("\n")
                append(error.trim())
            }
            if (err != android.app.Activity.RESULT_OK) append("\n[Termux error: ").append(err).append("]")
            if (exitCode != 0) append("\n[Exit code: ").append(exitCode).append("]")
        }.ifBlank {
            "Termux selesai tanpa mengembalikan teks."
        }

        TermuxAgentBridge.complete(id, output)
    }
}
