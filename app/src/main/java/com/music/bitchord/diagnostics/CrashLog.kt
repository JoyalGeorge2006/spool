package com.music.bitchord.diagnostics

import android.content.Context
import android.content.SharedPreferences
import com.music.bitchord.data.CrashPolicy
import com.music.bitchord.data.TrackLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * A crash log that survives the crash.
 *
 * Until now the app's log lived only in memory (see [TrackLog]), so a crash
 * took with it the one thing that could say why. This writes warnings and
 * errors to a small file as they happen, writes the stack trace of an
 * uncaught crash before the process dies, and counts crashes so a loop can
 * switch on [safeMode].
 *
 * Everything here is best-effort and never throws into the caller: the log
 * must not be the thing that crashes the app.
 */
object CrashLog {
    private const val FILE = "crash-log.txt"
    private const val PREFS = "crash_log"
    private const val KEY_TIMES = "crash_times"

    private val lock = Any()
    @Volatile private var file: File? = null
    /** Kept for the storage block in [report], which needs a context to measure folders. */
    @Volatile private var appContext: Context? = null
    @Volatile private var prefs: SharedPreferences? = null

    private val _safeMode = MutableStateFlow(false)

    /** True after three crashes in fifteen minutes, until the window passes or it is left. */
    val safeMode: StateFlow<Boolean> = _safeMode.asStateFlow()

    /** Plain read of [safeMode] for code that is not collecting a flow. */
    val isSafeMode: Boolean get() = _safeMode.value

    /** Call first thing in Application.onCreate, before anything that could crash. */
    fun init(context: Context) {
        runCatching {
            val app = context.applicationContext
            appContext = app
            file = File(File(app.filesDir, "diagnostics").apply { mkdirs() }, FILE)
            prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            _safeMode.value = CrashPolicy.safeMode(crashTimes(), System.currentTimeMillis())
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                runCatching { recordCrash(thread, error) }
                // Hand on to whatever was there, so the system still ends the process as before.
                previous?.uncaughtException(thread, error)
            }
        }
    }

    /** One warning or error line, from the app's own logging. */
    fun note(level: Char, tag: String, message: String, error: Throwable?) {
        runCatching {
            val text = buildString {
                append(CrashPolicy.line(System.currentTimeMillis(), level, tag, message))
                if (error != null) append(error.stackTraceToString().take(4_000)).append('\n')
            }
            append(text)
        }
    }

    /** The saved log with a header naming the build and device, ready to share. */
    fun report(): String = runCatching {
        val head = runCatching { TrackLog.headerLines() }.getOrDefault(emptyList())
        val body = synchronized(lock) { file?.takeIf { it.exists() }?.readText().orEmpty() }
        buildString {
            head.forEach { appendLine(it) }
            appendLine("crashes in the last 15 minutes: ${CrashPolicy.recent(crashTimes(), System.currentTimeMillis()).size}")
            appendLine("safe mode: $isSafeMode")
            // What the app's user data is made of: the one question a single
            // total in Settings cannot answer.
            appContext?.let { context -> runCatching { append(StorageSizes.block(context)) } }
            appendLine()
            append(body.ifBlank { "(no entries saved yet)\n" })
        }
    }.getOrDefault("(the log could not be read)\n")

    /** Empties the saved log. */
    fun clear() {
        runCatching { synchronized(lock) { file?.writeText("") } }
    }

    /** Turns safe mode off now and forgets the crash count. */
    fun leaveSafeMode() {
        runCatching { prefs?.edit()?.remove(KEY_TIMES)?.apply() }
        _safeMode.value = false
    }

    private fun crashTimes(): List<Long> = CrashPolicy.decode(prefs?.getString(KEY_TIMES, null))

    private fun recordCrash(thread: Thread, error: Throwable) {
        val now = System.currentTimeMillis()
        append(
            CrashPolicy.line(now, 'E', "CRASH", "uncaught on thread ${thread.name}") +
                error.stackTraceToString().take(8_000) + "\n",
        )
        // commit, not apply: the process is about to die.
        val times = (CrashPolicy.recent(crashTimes(), now) + now)
        prefs?.edit()?.putString(KEY_TIMES, CrashPolicy.encode(times))?.commit()
    }

    private fun append(text: String) {
        val target = file ?: return
        synchronized(lock) {
            target.appendText(text)
            if (target.length() > CrashPolicy.MAX_LOG_CHARS) {
                target.writeText(CrashPolicy.trimmed(target.readText()))
            }
        }
    }
}
