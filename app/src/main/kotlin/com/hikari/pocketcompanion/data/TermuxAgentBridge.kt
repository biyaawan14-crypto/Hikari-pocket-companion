package com.hikari.pocketcompanion.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicInteger

object TermuxAgentBridge {
    private const val TERMUX_HOME = "/data/data/com.termux/files/home"
    private const val TERMUX_PREFIX = "/data/data/com.termux/files/usr"
    private val ids = AtomicInteger(1000)
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<String>>()

    suspend fun ask(context: Context, prompt: String): String {
        val id = ids.incrementAndGet()
        val result = CompletableDeferred<String>()
        pending[id] = result

        try {
            val callback = Intent(context, TermuxResultService::class.java)
                .putExtra("execution_id", id)

            val flags = PendingIntent.FLAG_ONE_SHOT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                    PendingIntent.FLAG_MUTABLE else 0

            val pendingIntent = PendingIntent.getService(context, id, callback, flags)

            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", "$TERMUX_PREFIX/bin/bash")
                putExtra(
                    "com.termux.RUN_COMMAND_ARGUMENTS",
                    arrayOf("$TERMUX_HOME/ai-agent/hikari-bridge.sh")
                )
                putExtra("com.termux.RUN_COMMAND_STDIN", prompt)
                putExtra("com.termux.RUN_COMMAND_WORKDIR", TERMUX_HOME)
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
                putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", pendingIntent)
                putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", "Hikari AI")
            }

            context.startService(intent)
            return withTimeout(120_000L) { result.await() }
        } finally {
            pending.remove(id)
        }
    }

    internal fun complete(id: Int, output: String) {
        pending.remove(id)?.complete(output)
    }
}
