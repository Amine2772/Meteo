package fr.meteomeru.app.util

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import fr.meteomeru.app.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight, lock-free ANR / Main-Thread Freeze Watchdog:
 * - Posts a tiny heartbeat runnable to the Main Looper every 400 ms from a MIN_PRIORITY daemon thread.
 * - Never acquires any application lock (zero risk of introducing freezes or deadlocks).
 * - Whenever the Main Thread stops pumping messages for >= 1.5 s (well before Android's 5 s ANR dialog),
 *   captures up to 3 spaced snapshots (1.5 s / 2.3 s / 3.5 s) of the Main Thread stack trace, thread state,
 *   active worker threads, heap usage, and recent UI/lifecycle breadcrumbs, and fsyncs them to disk immediately
 *   so the report survives even if the user taps "Fermer l'application" (SIGKILL).
 * - On Android 11+ (API 30+), also inspects [ActivityManager.getHistoricalProcessExitReasons] on startup
 *   to extract the OS-level ANR trace (`main` + `RenderThread`) when the system recorded an ANR kill.
 */
object MainThreadFreezeWatchdog {

    private const val TAG = "FreezeWatchdog"
    private const val REPORT_FILE_NAME = "last_freeze_report.txt"
    private const val PREFS_NAME = "freeze_watchdog_prefs"
    private const val KEY_DISMISSED_OS_ANR_TS = "dismissed_os_anr_timestamp"

    private const val TICK_INTERVAL_MS = 400L
    private const val FIRST_SNAPSHOT_MS = 1_500L
    private const val SECOND_SNAPSHOT_MS = 2_300L
    private const val THIRD_SNAPSHOT_MS = 3_500L
    private const val COLD_START_GRACE_MS = 2_500L
    private const val BACKGROUND_TAIL_WATCH_MS = 8_000L
    private const val MAX_BREADCRUMBS = 25
    private const val MAX_MAIN_FRAMES = 32
    private const val MAX_OTHER_THREADS = 6
    private const val MAX_OTHER_FRAMES = 14

    private val _latestReportFlow = MutableStateFlow<String?>(null)
    val latestReportFlow: StateFlow<String?> = _latestReportFlow.asStateFlow()

    private val _latestReportTimestampMs = MutableStateFlow(0L)
    val latestReportTimestampMs: StateFlow<Long> = _latestReportTimestampMs.asStateFlow()

    private val breadcrumbs = ConcurrentLinkedDeque<String>()
    private val isStarted = AtomicBoolean(false)
    private val isForeground = AtomicBoolean(true)
    private val awaitingTick = AtomicBoolean(false)
    private val tickPostedAtUptimeMs = AtomicLong(0L)
    private val lastBackgroundedUptimeMs = AtomicLong(0L)
    private val startUptimeMs = AtomicLong(0L)

    @Volatile
    private var appContextRef: Context? = null

    private val tickRunnable = Runnable {
        awaitingTick.set(false)
    }

    fun start(context: Context) {
        val appContext = context.applicationContext ?: context
        appContextRef = appContext
        if (!isStarted.compareAndSet(false, true)) return

        val nowUptime = safeUptimeMillis()
        startUptimeMs.set(nowUptime)
        recordEvent("Watchdog:start(v${BuildConfig.VERSION_NAME}/${BuildConfig.VERSION_CODE})")

        // Skip spawning live polling threads under Robolectric JVM tests
        if (isRobolectricRuntime()) return

        // Load any persisted freeze report + OS Android 11+ ANR exit trace off the Main Thread
        Thread({
            loadPersistedOrOsAnrReport(appContext)
        }, "MeteoMeru-AnrLoader").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
            start()
        }

        val mainLooper = Looper.getMainLooper()
        val mainHandler = Handler(mainLooper)
        val mainThread = mainLooper.thread

        Thread({
            runWatchdogLoop(appContext, mainHandler, mainThread)
        }, "MeteoMeru-FreezeWatchdog").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
            start()
        }
    }

    fun onForeground() {
        isForeground.set(true)
        awaitingTick.set(false)
        recordEvent("Lifecycle:onStart")
    }

    fun onBackground() {
        lastBackgroundedUptimeMs.set(safeUptimeMillis())
        isForeground.set(false)
        recordEvent("Lifecycle:onStop")
    }

    /**
     * Lock-free, sub-microsecond breadcrumb logger for UI/lifecycle switch points.
     */
    fun recordEvent(event: String) {
        val base = startUptimeMs.get()
        val now = safeUptimeMillis()
        val deltaSec = if (base > 0L && now >= base) (now - base) / 1000.0 else 0.0
        val entry = String.format(Locale.US, "+%.2fs | %s", deltaSec, event)
        breadcrumbs.addLast(entry)
        while (breadcrumbs.size > MAX_BREADCRUMBS) {
            breadcrumbs.pollFirst()
        }
    }

    fun clearReport(context: Context) {
        val appContext = context.applicationContext ?: context
        _latestReportFlow.value = null
        _latestReportTimestampMs.value = 0L
        Thread({
            runCatching {
                File(appContext.filesDir, REPORT_FILE_NAME).delete()
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putLong(KEY_DISMISSED_OS_ANR_TS, System.currentTimeMillis())
                }
            }
        }, "MeteoMeru-AnrClear").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
            start()
        }
    }

    fun copyReportToClipboard(context: Context, text: String): Boolean {
        return try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            clipboard.setPrimaryClip(ClipData.newPlainText("Rapport Freeze Météo Méru", text))
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Clipboard copy failed: ${t.message}")
            false
        }
    }

    /**
     * Returns the latest captured freeze report, or a live diagnostic snapshot (device info,
     * recent breadcrumbs, and OS ApplicationExitInfo history) if no freeze has been captured yet.
     */
    fun getShareableReport(context: Context): String {
        _latestReportFlow.value?.let { return it }
        val appContext = context.applicationContext ?: context
        val sb = StringBuilder(1024)
        sb.appendLine("=== METEO MERU DIAGNOSTIC (AUCUN FREEZE >1.5s CAPTURÉ) ===")
        appendEnvironmentHeader(sb)
        sb.appendLine()
        sb.appendLine("--- DERNIERS ÉVÉNEMENTS (BREADCRUMBS) ---")
        val crumbs = snapshotBreadcrumbs()
        if (crumbs.isEmpty()) {
            sb.appendLine("(aucun)")
        } else {
            crumbs.forEach { sb.appendLine(it) }
        }
        val osAnr = readRecentOsAnrSummary(appContext, ignoreDismissed = true)
        if (osAnr != null) {
            sb.appendLine()
            sb.appendLine(osAnr.second)
        }
        return sb.toString().trim()
    }

    private fun runWatchdogLoop(
        appContext: Context,
        mainHandler: Handler,
        mainThread: Thread
    ) {
        var stallSnapshotsTaken = 0
        val currentStallSnapshots = ArrayList<String>(3)
        var stallStartWallMs = 0L

        while (true) {
            try {
                val now = safeUptimeMillis()
                val inBackgroundLong = !isForeground.get() &&
                    (now - lastBackgroundedUptimeMs.get()) > BACKGROUND_TAIL_WATCH_MS

                if (inBackgroundLong || Debug.isDebuggerConnected() || (now - startUptimeMs.get()) < COLD_START_GRACE_MS) {
                    awaitingTick.set(false)
                    stallSnapshotsTaken = 0
                    currentStallSnapshots.clear()
                    Thread.sleep(if (inBackgroundLong) 1000L else TICK_INTERVAL_MS)
                    continue
                }

                if (awaitingTick.compareAndSet(false, true)) {
                    // Previous tick succeeded cleanly -> reset stall state & post next heartbeat
                    if (stallSnapshotsTaken > 0) {
                        val recoveredMs = now - tickPostedAtUptimeMs.get()
                        recordEvent("Watchdog:recovered(${recoveredMs}ms)")
                    }
                    stallSnapshotsTaken = 0
                    currentStallSnapshots.clear()
                    tickPostedAtUptimeMs.set(now)
                    mainHandler.post(tickRunnable)
                } else {
                    val blockedMs = now - tickPostedAtUptimeMs.get()
                    val shouldCapture = when (stallSnapshotsTaken) {
                        0 -> blockedMs >= FIRST_SNAPSHOT_MS
                        1 -> blockedMs >= SECOND_SNAPSHOT_MS
                        2 -> blockedMs >= THIRD_SNAPSHOT_MS
                        else -> false
                    }
                    if (shouldCapture) {
                        if (stallSnapshotsTaken == 0) {
                            stallStartWallMs = System.currentTimeMillis()
                        }
                        stallSnapshotsTaken++
                        val snap = captureThreadSnapshot(
                            snapshotIndex = stallSnapshotsTaken,
                            blockedMs = blockedMs,
                            mainThread = mainThread,
                            includeOtherThreads = (stallSnapshotsTaken == 2 || stallSnapshotsTaken == 1)
                        )
                        currentStallSnapshots.add(snap)

                        val fullReport = formatFreezeReport(
                            wallTimeMs = stallStartWallMs,
                            maxBlockedMs = blockedMs,
                            isForeground = isForeground.get(),
                            breadcrumbs = snapshotBreadcrumbs(),
                            snapshots = currentStallSnapshots.toList()
                        )
                        persistReportSync(appContext, fullReport)
                        _latestReportTimestampMs.value = stallStartWallMs
                        _latestReportFlow.value = fullReport
                        Log.w(TAG, "Captured Main-Thread freeze snapshot #$stallSnapshotsTaken (${blockedMs}ms)")
                    }
                }

                Thread.sleep(TICK_INTERVAL_MS)
            } catch (_: InterruptedException) {
                return
            } catch (t: Throwable) {
                Log.w(TAG, "Watchdog loop error: ${t.message}")
                runCatching { Thread.sleep(1000L) }
            }
        }
    }

    private fun captureThreadSnapshot(
        snapshotIndex: Int,
        blockedMs: Long,
        mainThread: Thread,
        includeOtherThreads: Boolean
    ): String {
        val sb = StringBuilder(2048)
        val mainState = mainThread.state
        val mainTrace = runCatching { mainThread.stackTrace }.getOrDefault(emptyArray())

        sb.appendLine("--- SNAPSHOT #$snapshotIndex (bloqué depuis ${blockedMs} ms | state=$mainState) ---")
        val limit = minOf(mainTrace.size, MAX_MAIN_FRAMES)
        for (i in 0 until limit) {
            sb.append("  at ").appendLine(mainTrace[i].toString())
        }
        if (mainTrace.size > limit) {
            sb.appendLine("  ... (${mainTrace.size - limit} frames supplémentaires)")
        }

        if (includeOtherThreads) {
            val others = runCatching { Thread.getAllStackTraces() }.getOrDefault(emptyMap())
            var dumped = 0
            for ((thread, trace) in others) {
                if (thread === mainThread || thread === Thread.currentThread()) continue
                if (dumped >= MAX_OTHER_THREADS) break
                val isInteresting = thread.state == Thread.State.BLOCKED ||
                    thread.name.contains("RenderThread", ignoreCase = true) ||
                    thread.name.contains("DefaultDispatcher", ignoreCase = true) ||
                    trace.any { it.className.startsWith("fr.meteomeru.app") }
                if (!isInteresting) continue

                dumped++
                sb.appendLine("  [Thread: ${thread.name} | state=${thread.state}]")
                val tLimit = minOf(trace.size, MAX_OTHER_FRAMES)
                for (i in 0 until tLimit) {
                    sb.append("    at ").appendLine(trace[i].toString())
                }
            }
        }
        return sb.toString().trimEnd()
    }

    internal fun formatFreezeReport(
        wallTimeMs: Long,
        maxBlockedMs: Long,
        isForeground: Boolean,
        breadcrumbs: List<String>,
        snapshots: List<String>
    ): String {
        val sb = StringBuilder(4096)
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(wallTimeMs))
        sb.appendLine("=== METEO MERU FREEZE REPORT ($dateStr) ===")
        sb.appendLine("Blocked: ${maxBlockedMs} ms | Foreground: $isForeground")
        appendEnvironmentHeader(sb)
        sb.appendLine()
        sb.appendLine("--- BREADCRUMBS (dernières actions avant freeze) ---")
        if (breadcrumbs.isEmpty()) {
            sb.appendLine("(aucun)")
        } else {
            breadcrumbs.forEach { sb.appendLine(it) }
        }
        sb.appendLine()
        snapshots.forEach { snap ->
            sb.appendLine(snap)
            sb.appendLine()
        }
        return sb.toString().trim()
    }

    private fun appendEnvironmentHeader(sb: StringBuilder) {
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
        val maxMb = rt.maxMemory() / (1024L * 1024L)
        val buildType = if (BuildConfig.DEBUG) "debug" else "release"
        val brand = runCatching { "${Build.MANUFACTURER} ${Build.MODEL}" }.getOrDefault("JVM")
        val sdk = runCatching { "API ${Build.VERSION.SDK_INT} (Android ${Build.VERSION.RELEASE})" }.getOrDefault("JVM")
        sb.appendLine("App: ${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE}, $buildType)")
        sb.appendLine("Device: $brand | $sdk")
        sb.appendLine("Heap: ${usedMb} MB / ${maxMb} MB")
    }

    private fun persistReportSync(appContext: Context, report: String) {
        runCatching {
            val file = File(appContext.filesDir, REPORT_FILE_NAME)
            FileOutputStream(file, false).use { fos ->
                fos.write(report.toByteArray(Charsets.UTF_8))
                fos.flush()
                runCatching { fos.fd.sync() }
            }
        }.onFailure { t ->
            Log.w(TAG, "Failed to persist freeze report: ${t.message}")
        }
    }

    private fun loadPersistedOrOsAnrReport(appContext: Context) {
        var existingText: String? = null
        var existingTs = 0L

        runCatching {
            val file = File(appContext.filesDir, REPORT_FILE_NAME)
            if (file.exists() && file.length() > 0L) {
                existingText = file.readText(Charsets.UTF_8).takeIf { it.isNotBlank() }
                existingTs = file.lastModified()
            }
        }

        val osAnr = readRecentOsAnrSummary(appContext, ignoreDismissed = false)
        val combined = when {
            existingText != null && osAnr != null && !existingText!!.contains("=== OS ANR EXIT TRACE ===") -> {
                "$existingText\n\n${osAnr.second}"
            }
            existingText != null -> existingText
            osAnr != null -> {
                existingTs = osAnr.first
                osAnr.second
            }
            else -> null
        }

        if (combined != null) {
            _latestReportTimestampMs.value = if (existingTs > 0L) existingTs else System.currentTimeMillis()
            _latestReportFlow.value = combined
        }
    }

    /**
     * On Android 11+ (API 30+), reads the most recent OS-recorded [ApplicationExitInfo.REASON_ANR]
     * and extracts the `main` and `RenderThread` stacks from the kernel/ART ANR dump.
     */
    private fun readRecentOsAnrSummary(
        appContext: Context,
        ignoreDismissed: Boolean
    ): Pair<Long, String>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return null
            val dismissedTs = if (ignoreDismissed) {
                0L
            } else {
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getLong(KEY_DISMISSED_OS_ANR_TS, 0L)
            }
            val reasons = am.getHistoricalProcessExitReasons(appContext.packageName, 0, 5)
            val anrExit = reasons.firstOrNull {
                it.reason == ApplicationExitInfo.REASON_ANR && it.timestamp > dismissedTs
            } ?: return null

            val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(anrExit.timestamp))
            val sb = StringBuilder(2048)
            sb.appendLine("=== OS ANR EXIT TRACE ===")
            sb.appendLine("Time: $dateStr | Reason: ${anrExit.description ?: "ANR"}")
            sb.appendLine("PSS: ${anrExit.pss / 1024} MB | RSS: ${anrExit.rss / 1024} MB | Importance: ${anrExit.importance}")

            val rawTrace = runCatching {
                anrExit.traceInputStream?.use { stream ->
                    BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
                        .lineSequence()
                        .take(4000)
                        .joinToString("\n")
                }
            }.getOrNull()

            if (!rawTrace.isNullOrBlank()) {
                sb.appendLine(extractRelevantAnrTraceLines(rawTrace))
            } else {
                sb.appendLine("(traceInputStream non fourni par le système)")
            }
            anrExit.timestamp to sb.toString().trim()
        }.getOrNull()
    }

    /**
     * Pure parser extracting strictly the high-signal sections (`main`, `RenderThread`, and app-frame
     * or blocked threads) from a multi-megabyte Android `traces.txt` ANR dump.
     */
    internal fun extractRelevantAnrTraceLines(rawTrace: String, maxLines: Int = 90): String {
        val lines = rawTrace.lineSequence().toList()
        val out = ArrayList<String>(maxLines)
        var i = 0
        var extraBlocks = 0

        while (i < lines.size && out.size < maxLines) {
            val line = lines[i]
            val isHeader = line.startsWith("Cmd line:") || line.startsWith("Subject:") || line.startsWith("Build fingerprint:")
            if (isHeader) {
                out.add(line)
                i++
                continue
            }
            if (line.startsWith("\"")) {
                // Collect full thread block up to next blank line or next thread header
                val block = ArrayList<String>(40)
                block.add(line)
                i++
                while (i < lines.size && lines[i].isNotBlank() && !lines[i].startsWith("\"")) {
                    block.add(lines[i])
                    i++
                }
                val isMain = line.startsWith("\"main\"")
                val isRender = line.startsWith("\"RenderThread\"")
                val isAppOrBlocked = !isMain && !isRender && extraBlocks < 3 && (
                    line.contains("Blocked", ignoreCase = true) ||
                        block.any { it.contains("fr.meteomeru.app") }
                    )
                if (isMain || isRender || isAppOrBlocked) {
                    if (isAppOrBlocked) extraBlocks++
                    val cap = if (isMain) 40 else 22
                    for (j in 0 until minOf(block.size, cap)) {
                        if (out.size >= maxLines) break
                        out.add(block[j])
                    }
                    if (out.size < maxLines) out.add("")
                }
                continue
            }
            i++
        }
        return if (out.isEmpty()) {
            lines.take(minOf(lines.size, maxLines)).joinToString("\n")
        } else {
            out.joinToString("\n").trim()
        }
    }

    private fun snapshotBreadcrumbs(): List<String> = breadcrumbs.toList()

    private fun safeUptimeMillis(): Long = try {
        SystemClock.uptimeMillis()
    } catch (_: Throwable) {
        System.currentTimeMillis()
    }

    private fun isRobolectricRuntime(): Boolean = try {
        Build.FINGERPRINT?.equals("robolectric", ignoreCase = true) == true
    } catch (_: Throwable) {
        true
    }
}
