package com.hikari.pocketcompanion.data

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Jembatan ke AI Agent yang berjalan di Termux.
 *
 * Arsitektur:
 * Hikari -> RUN_COMMAND -> ~/ai-agent/hikari-bridge.sh -> hikari-agent-chat.sh
 * -> provider AI Termux (Groq/dll) -> stdout -> TermuxResultService -> sini.
 *
 * Tidak ada API key/provider/model Hikari. Semua konfigurasi AI ada di Termux.
 */
object TermuxAgentBridge {
    const val TERMUX_PACKAGE = "com.termux"
    private const val RUN_COMMAND_SERVICE = "com.termux.app.RunCommandService"
    private const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
    private const val TERMUX_HOME = "/data/data/com.termux/files/home"
    private const val TERMUX_PREFIX = "/data/data/com.termux/files/usr"
    private const val AGENT_DIR = "$TERMUX_HOME/ai-agent"
    private const val BRIDGE_SCRIPT_NAME = "hikari-bridge.sh"
    const val TTS_SCRIPT_NAME = "hikari-tts.sh"
    const val VISION_SCRIPT_NAME = "hikari-vision.sh"
    private val SCRIPT_NAME = Regex("^[a-z0-9-]+\\.sh$")
    /** Izin Termux (protection level dangerous): harus diminta saat runtime. */
    const val RUN_COMMAND_PERMISSION = "com.termux.permission.RUN_COMMAND"
    /** Obrolan: jangan sampai jawaban datang terlalu telat dan terasa nyasar. */
    const val DEFAULT_TIMEOUT_MS = 45_000L

    private val ids = AtomicInteger(1000)
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<Result>>()

    data class Result(
        val text: String,
        val exitCode: Int?,
        val errCode: Int?,
        val stderr: String = "",
        val errmsg: String = "",
        val timedOut: Boolean = false
    ) {
        val isSuccess: Boolean
            get() = !timedOut && errCode == null && (exitCode == null || exitCode == 0) && text.isNotBlank()
    }

    class BridgeException(message: String) : Exception(message)

    fun isTermuxInstalled(context: Context): Boolean {
        return try {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(TERMUX_PACKAGE, android.content.pm.PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(TERMUX_PACKAGE, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun hasRunCommandPermission(context: Context): Boolean =
        androidx.core.content.ContextCompat.checkSelfPermission(
            context, RUN_COMMAND_PERMISSION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** Termux terpasang DAN izin RUN_COMMAND sudah diberikan ke Hikari. */
    fun isReady(context: Context): Boolean =
        isTermuxInstalled(context) && hasRunCommandPermission(context)

    /**
     * Kirim prompt ke AI Agent Termux dan tunggu jawaban teks.
     *
     * @throws BridgeException bila Termux tidak siap / izin ditolak / timeout / hasil kosong.
     */
    suspend fun ask(
        context: Context,
        prompt: String,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS
    ): String {
        if (prompt.isBlank()) throw BridgeException("Prompt kosong.")
        return runScript(context, BRIDGE_SCRIPT_NAME, emptyList(), prompt, timeoutMs, "Hikari AI")
    }

    /**
     * Jalankan script di `~/ai-agent/` lewat RUN_COMMAND dan tunggu stdout-nya.
     * Dipakai otak chat (hikari-bridge.sh), suara Edge TTS (hikari-tts.sh), dan
     * Bagikan Layar Live (hikari-vision.sh). [stdin] dikirim lewat extra resmi
     * `RUN_COMMAND_STDIN`; jangan isi data sensitif.
     */
    suspend fun runScript(
        context: Context,
        scriptName: String,
        args: List<String>,
        stdin: String,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        label: String = "Hikari"
    ): String {
        require(SCRIPT_NAME.matches(scriptName)) { "Nama script tidak valid" }

        val app = context.applicationContext
        if (!isTermuxInstalled(app)) {
            throw BridgeException(
                "Termux belum terpasang. Instal Termux lalu siapkan ~/ai-agent/$scriptName."
            )
        }

        if (!hasRunCommandPermission(app)) {
            throw BridgeException(
                "Izin \"Jalankan perintah di Termux\" belum diberikan ke Hikari. " +
                    "Buka Hikari lalu tekan tombol izin Termux."
            )
        }

        val id = ids.incrementAndGet()
        val deferred = CompletableDeferred<Result>()
        pending[id] = deferred

        try {
            val callbackIntent = Intent(app, TermuxResultService::class.java).apply {
                putExtra(TermuxResultService.EXTRA_EXECUTION_ID, id)
            }

            val flags = PendingIntent.FLAG_ONE_SHOT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0

            // Mutable PendingIntent agar Termux bisa mengisi extras hasil.
            val pendingIntent = PendingIntent.getService(app, id, callbackIntent, flags)

            val intent = Intent(ACTION_RUN_COMMAND).apply {
                setClassName(TERMUX_PACKAGE, RUN_COMMAND_SERVICE)
                putExtra("com.termux.RUN_COMMAND_PATH", "$TERMUX_PREFIX/bin/bash")
                putExtra(
                    "com.termux.RUN_COMMAND_ARGUMENTS",
                    (listOf("$AGENT_DIR/$scriptName") + args).toTypedArray()
                )
                putExtra("com.termux.RUN_COMMAND_STDIN", stdin)
                putExtra("com.termux.RUN_COMMAND_WORKDIR", TERMUX_HOME)
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
                // Termux RUN_COMMAND expects milliseconds.
                putExtra("com.termux.RUN_COMMAND_TIMEOUT", timeoutMs.toInt().coerceAtLeast(1000))
                putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
                putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", label)
                putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", pendingIntent)
            }

            try {
                app.startService(intent)
            } catch (se: SecurityException) {
                throw BridgeException(
                    "Termux menolak perintah dari Hikari. Tambahkan allow-external-apps=true di " +
                        "~/.termux/termux.properties, jalankan termux-reload-settings, lalu coba lagi."
                )
            } catch (e: Exception) {
                throw BridgeException(
                    "Gagal memanggil Termux: ${e.message ?: e.javaClass.simpleName}. " +
                        "Pastikan Termux terpasang dan izin RUN_COMMAND aktif."
                )
            }

            // withTimeoutOrNull: timeout -> null; cancellation eksternal -> tetap propagate.
            val result = withTimeoutOrNull(timeoutMs) { deferred.await() }
                ?: throw BridgeException("AI Termux tidak merespons dalam ${timeoutMs / 1000} detik.")

            return unwrap(result)
        } finally {
            pending.remove(id)
            deferred.cancel()
        }
    }

    /**
     * Jalankan script di sesi terminal Termux yang TAMPIL (bukan latar belakang), supaya User
     * bisa membaca dan menjawab sendiri pertanyaan konfirmasi AI Agent. Hasilnya tidak dikirim
     * balik ke Hikari.
     */
    fun openInTerminal(context: Context, scriptName: String, args: List<String>): Boolean {
        require(SCRIPT_NAME.matches(scriptName)) { "Nama script tidak valid" }
        val app = context.applicationContext
        if (!isReady(app)) return false
        val intent = Intent(ACTION_RUN_COMMAND).apply {
            setClassName(TERMUX_PACKAGE, RUN_COMMAND_SERVICE)
            putExtra("com.termux.RUN_COMMAND_PATH", "$TERMUX_PREFIX/bin/bash")
            putExtra("com.termux.RUN_COMMAND_ARGUMENTS", (listOf("$AGENT_DIR/$scriptName") + args).toTypedArray())
            putExtra("com.termux.RUN_COMMAND_WORKDIR", TERMUX_HOME)
            putExtra("com.termux.RUN_COMMAND_BACKGROUND", false)
            // 0 = buat sesi baru, pindah ke sesi itu, dan buka layar Termux.
            putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
            putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", "Tugas dari Hikari")
        }
        return try {
            app.startService(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun unwrap(result: Result): String {
        val text = result.text.trim()
        if (result.errCode != null && result.errCode != 0) {
            val detail = listOf(result.errmsg, result.stderr, text)
                .firstOrNull { it.isNotBlank() }?.trim()
            throw BridgeException(
                "Termux RUN_COMMAND error (${result.errCode}): ${detail ?: "tidak ada detail"}"
            )
        }
        if (result.exitCode == 127 || result.stderr.contains("No such file")) {
            throw BridgeException(
                "Script Termux tidak ditemukan. Cek folder ~/ai-agent (lihat termux/README.md)."
            )
        }
        if (result.exitCode != null && result.exitCode != 0) {
            val detail = listOf(result.stderr, result.errmsg, text)
                .firstOrNull { it.isNotBlank() }?.trim()
            throw BridgeException(
                "AI Agent Termux gagal (exit ${result.exitCode}): ${detail ?: "tanpa pesan"}"
            )
        }
        if (text.isBlank()) {
            val detail = listOf(result.stderr, result.errmsg)
                .firstOrNull { it.isNotBlank() }?.trim()
            throw BridgeException(detail ?: "AI Agent Termux mengembalikan jawaban kosong.")
        }
        return text
    }

    internal fun complete(id: Int, bundle: Bundle?) {
        val deferred = pending.remove(id) ?: return
        if (deferred.isCompleted) return

        if (bundle == null) {
            deferred.complete(
                Result(
                    text = "",
                    exitCode = null,
                    errCode = -1,
                    errmsg = "Hikari tidak menerima bundle hasil dari Termux."
                )
            )
            return
        }

        val stdout = bundle.getString("stdout", "").orEmpty().trim()
        val stderr = bundle.getString("stderr", "").orEmpty().trim()
        val errmsg = bundle.getString("errmsg", "").orEmpty().trim()
        val exitCode = if (bundle.containsKey("exitCode")) bundle.getInt("exitCode") else null
        val errCode = if (bundle.containsKey("err")) bundle.getInt("err") else null
        val err = errCode ?: 0

        val normalizedErr = when {
            errCode == null -> null
            err == Activity.RESULT_OK -> null
            else -> err
        }

        deferred.complete(
            Result(
                text = stdout,
                exitCode = exitCode,
                errCode = normalizedErr,
                stderr = stderr,
                errmsg = errmsg
            )
        )
    }

    internal fun completeError(id: Int, message: String) {
        pending.remove(id)?.complete(
            Result(text = "", exitCode = null, errCode = -1, errmsg = message)
        )
    }
}
