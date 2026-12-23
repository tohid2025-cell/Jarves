package com.example.voice

import android.media.AudioRecord
import android.os.Looper
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock

enum class MicDiagnosticKind {
    LOCK_CONTENTION,
    THREAD_JOIN_TIMEOUT,
    STALE_FORCE_RELEASE,
    MAIN_THREAD_ACQUIRE,
    STARTUP_CLEANUP
}

/**
 * Enforces strict single-microphone ownership across WakeWordController,
 * LiveVoiceController, VoiceController, BargeInListener, and EnrollmentRecorder so
 * two Android AudioRecord / SpeechRecognizer instances NEVER contend for the microphone.
 *
 * ANR-safety guarantees:
 * - [release] uses a bounded `tryLock` timeout and returns immediately on contention,
 *   marking the owner as `stale` and logging the lock-holder thread & stack trace.
 * - On the next [acquireExclusive], any `stale` or previous owner's registered releaser,
 *   tracked [AudioRecord], and recording thread are stopped/closed BEFORE ownership is
 *   granted to the new owner.
 * - Recording-thread joins are bounded to [DEFAULT_THREAD_JOIN_TIMEOUT_MS] (500ms); on
 *   timeout the thread is interrupted, logged, and execution proceeds.
 * - [clearStaleOnStartup] cleans up any leftover/stale state on cold app startup.
 */
object MicOwnershipManager {

    const val DEFAULT_RELEASE_LOCK_TIMEOUT_MS = 250L
    const val DEFAULT_THREAD_JOIN_TIMEOUT_MS = 500L
    private const val MAX_STACK_FRAMES = 24

    class ActiveMicHandle(
        val ownerId: String,
        val closeAudioRecord: () -> Unit,
        val threadProvider: () -> Thread? = { null }
    )

    private val lock = ReentrantLock()
    private val releasers = ConcurrentHashMap<String, () -> Unit>()
    private val activeHandles = ConcurrentHashMap<String, ActiveMicHandle>()
    private val staleOwners: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val lockHolderThread = AtomicReference<Thread?>(null)

    @Volatile
    private var currentOwner: String? = null

    /**
     * Optional hook wired by `JarvisApplication` to persist lock contention,
     * thread-join timeouts, stale force-releases, and main-thread warnings into Diagnostics.
     */
    @Volatile
    var diagnosticLogger: ((kind: MicDiagnosticKind, ownerId: String, detail: String, stackTrace: String) -> Unit)? = null

    /**
     * Overridable in JVM unit tests where Android `Looper` may not be configured.
     */
    @Volatile
    internal var mainThreadCheck: () -> Boolean = {
        try {
            val mainLooper = Looper.getMainLooper()
            mainLooper != null && Thread.currentThread() === mainLooper.thread
        } catch (_: Throwable) {
            false
        }
    }

    fun registerReleaser(ownerId: String, stopAndReleaseSync: () -> Unit) {
        releasers[ownerId] = stopAndReleaseSync
    }

    /**
     * Tracks the active hardware closer and recording thread for [ownerId] so a future
     * stale force-release can directly shut down the AudioRecord & thread before transferring
     * ownership to another component.
     */
    fun registerActiveHandle(
        ownerId: String,
        closeAudioRecord: () -> Unit,
        threadProvider: () -> Thread? = { null }
    ) {
        activeHandles[ownerId] = ActiveMicHandle(
            ownerId = ownerId,
            closeAudioRecord = closeAudioRecord,
            threadProvider = threadProvider
        )
    }

    /**
     * Convenience wrapper that tracks an Android [AudioRecord] and optional recording [Thread]
     * via weak references so nothing leaks if a controller finishes normally.
     */
    fun registerActiveAudioRecord(
        ownerId: String,
        audioRecord: AudioRecord,
        thread: Thread? = null
    ) {
        val recRef = WeakReference(audioRecord)
        val threadRef = WeakReference(thread)
        registerActiveHandle(
            ownerId = ownerId,
            closeAudioRecord = {
                val rec = recRef.getAndClear()
                if (rec != null) {
                    closeAudioRecordSafely(rec)
                }
            },
            threadProvider = { threadRef.get() }
        )
    }

    fun clearActiveHandle(ownerId: String) {
        activeHandles.remove(ownerId)
    }

    /**
     * Joins [thread] for at most [timeoutMs] (default 500ms).
     * If the thread is still alive when the timeout expires, interrupts it, logs the event,
     * and returns `false` so callers proceed without stalling.
     */
    fun joinThreadBounded(
        thread: Thread?,
        ownerId: String,
        timeoutMs: Long = DEFAULT_THREAD_JOIN_TIMEOUT_MS,
        contextLabel: String = "release"
    ): Boolean {
        if (thread == null || thread === Thread.currentThread() || !thread.isAlive) {
            return true
        }
        val safeTimeout = timeoutMs.coerceAtLeast(1L)
        try {
            thread.join(safeTimeout)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        if (thread.isAlive) {
            try {
                thread.interrupt()
            } catch (_: Throwable) {
            }
            val (tName, tStack) = snapshotThread(thread)
            emitDiagnostic(
                kind = MicDiagnosticKind.THREAD_JOIN_TIMEOUT,
                ownerId = ownerId,
                detail = "Recording thread '$tName' did not exit within ${safeTimeout}ms during $contextLabel; interrupted and proceeding.",
                stackTrace = tStack
            )
            return false
        }
        return true
    }

    /**
     * Stops and closes any previous or `stale` owner's releaser, AudioRecord, and recording
     * thread BEFORE transferring microphone ownership to [ownerId].
     *
     * MUST be called from a background thread (e.g., `Dispatchers.IO`), never from Main.
     */
    fun acquireExclusive(
        ownerId: String,
        settleDelayMs: Long = 90L
    ): Boolean {
        if (mainThreadCheck()) {
            val (tName, tStack) = snapshotThread(Thread.currentThread())
            emitDiagnostic(
                kind = MicDiagnosticKind.MAIN_THREAD_ACQUIRE,
                ownerId = ownerId,
                detail = "acquireExclusive($ownerId) called on main thread '$tName'; refusing blocking acquire.",
                stackTrace = tStack
            )
            if (!lock.tryLock()) {
                staleOwners.add(ownerId)
                return false
            }
        } else {
            lock.lock()
        }

        lockHolderThread.set(Thread.currentThread())
        return try {
            val prevOwner = currentOwner
            val ownersToForceStop = LinkedHashSet<String>()
            ownersToForceStop.addAll(staleOwners)
            if (prevOwner != null && prevOwner != ownerId) {
                ownersToForceStop.add(prevOwner)
            }
            activeHandles.keys.forEach { id ->
                if (id != ownerId) ownersToForceStop.add(id)
            }

            var releasedPrevious = false
            for (targetId in ownersToForceStop) {
                val wasStale = staleOwners.contains(targetId)
                forceReleaseOwnerLocked(
                    ownerId = targetId,
                    reason = if (wasStale) "staleForceRelease->$ownerId" else "acquireExclusive->$ownerId",
                    logAsStale = wasStale
                )
                releasedPrevious = true
            }

            // Ensure any other registered holders without active handles are idle
            for ((otherId, stopper) in releasers) {
                if (otherId != ownerId && !ownersToForceStop.contains(otherId)) {
                    try {
                        stopper.invoke()
                    } catch (_: Throwable) {
                    }
                }
            }

            if (releasedPrevious && settleDelayMs > 0L) {
                try {
                    Thread.sleep(settleDelayMs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
            currentOwner = ownerId
            true
        } finally {
            lockHolderThread.set(null)
            lock.unlock()
        }
    }

    /**
     * Non-blocking/bounded idempotent release.
     *
     * Uses `tryLock(timeoutMs)`: if the lock is currently held by another thread beyond
     * [timeoutMs], does NOT wait — marks [ownerId] as `stale`, logs the lock-holder thread's
     * name and stack trace to Diagnostics, and returns `false`.
     */
    fun release(
        ownerId: String,
        timeoutMs: Long = DEFAULT_RELEASE_LOCK_TIMEOUT_MS
    ): Boolean {
        val acquired = try {
            lock.tryLock(timeoutMs.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }

        if (!acquired) {
            staleOwners.add(ownerId)
            val holder = lockHolderThread.get()
            val (holderName, holderStack) = snapshotThread(holder)
            emitDiagnostic(
                kind = MicDiagnosticKind.LOCK_CONTENTION,
                ownerId = ownerId,
                detail = "release($ownerId) tryLock(${timeoutMs}ms) failed; owner marked stale; lock held by thread '$holderName'.",
                stackTrace = holderStack
            )
            return false
        }

        lockHolderThread.set(Thread.currentThread())
        return try {
            staleOwners.remove(ownerId)
            activeHandles.remove(ownerId)
            if (currentOwner == ownerId) {
                currentOwner = null
            }
            true
        } finally {
            lockHolderThread.set(null)
            lock.unlock()
        }
    }

    /**
     * Clears any leftover/stale microphone ownership or active hardware handles at app startup.
     */
    fun clearStaleOnStartup() {
        val acquired = try {
            lock.tryLock(DEFAULT_RELEASE_LOCK_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            false
        }
        if (!acquired) {
            staleOwners.clear()
            return
        }
        lockHolderThread.set(Thread.currentThread())
        try {
            val hadLeftover = currentOwner != null || staleOwners.isNotEmpty() || activeHandles.isNotEmpty()
            val previousOwner = currentOwner
            val oldStale = staleOwners.toList()
            val targets = LinkedHashSet<String>().apply {
                previousOwner?.let(::add)
                addAll(oldStale)
                addAll(activeHandles.keys)
            }
            targets.forEach { id ->
                forceReleaseOwnerLocked(id, reason = "startupCleanup", logAsStale = false)
            }
            staleOwners.clear()
            activeHandles.clear()
            currentOwner = null
            if (hadLeftover) {
                emitDiagnostic(
                    kind = MicDiagnosticKind.STARTUP_CLEANUP,
                    ownerId = previousOwner ?: oldStale.firstOrNull() ?: "none",
                    detail = "Cleared leftover mic state on startup (owner=$previousOwner, stale=$oldStale).",
                    stackTrace = ""
                )
            }
        } finally {
            lockHolderThread.set(null)
            lock.unlock()
        }
    }

    fun releaseAllBlocking(settleDelayMs: Long = 80L) {
        val acquired = try {
            lock.tryLock(DEFAULT_RELEASE_LOCK_TIMEOUT_MS * 2L, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            false
        }
        if (!acquired) {
            val owner = currentOwner
            if (owner != null) staleOwners.add(owner)
            val holder = lockHolderThread.get()
            val (holderName, holderStack) = snapshotThread(holder)
            emitDiagnostic(
                kind = MicDiagnosticKind.LOCK_CONTENTION,
                ownerId = owner ?: "all",
                detail = "releaseAllBlocking tryLock failed; lock held by thread '$holderName'.",
                stackTrace = holderStack
            )
            return
        }

        lockHolderThread.set(Thread.currentThread())
        try {
            val targets = LinkedHashSet<String>().apply {
                currentOwner?.let(::add)
                addAll(staleOwners)
                addAll(activeHandles.keys)
                addAll(releasers.keys)
            }
            targets.forEach { id ->
                forceReleaseOwnerLocked(id, reason = "releaseAllBlocking", logAsStale = false)
            }
            currentOwner = null
            staleOwners.clear()
            activeHandles.clear()
            if (settleDelayMs > 0L) {
                try {
                    Thread.sleep(settleDelayMs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
        } finally {
            lockHolderThread.set(null)
            lock.unlock()
        }
    }

    fun activeOwner(): String? = currentOwner

    fun isStale(ownerId: String): Boolean = staleOwners.contains(ownerId)

    fun staleOwnersSnapshot(): Set<String> = staleOwners.toSet()

    /**
     * Test-only helper to deterministically hold the internal lock on a background thread
     * and verify non-blocking `release` / stale-marking behavior.
     */
    internal fun runWhileHoldingLockForTest(block: () -> Unit) {
        lock.lock()
        lockHolderThread.set(Thread.currentThread())
        try {
            block()
        } finally {
            lockHolderThread.set(null)
            lock.unlock()
        }
    }

    internal fun resetForTests() {
        releasers.clear()
        activeHandles.clear()
        staleOwners.clear()
        currentOwner = null
        lockHolderThread.set(null)
        diagnosticLogger = null
        mainThreadCheck = {
            try {
                val mainLooper = Looper.getMainLooper()
                mainLooper != null && Thread.currentThread() === mainLooper.thread
            } catch (_: Throwable) {
                false
            }
        }
    }

    private fun forceReleaseOwnerLocked(
        ownerId: String,
        reason: String,
        logAsStale: Boolean
    ) {
        val handle = activeHandles.remove(ownerId)
        val stopper = releasers[ownerId]

        // 1. Explicitly close the tracked AudioRecord first so capture unblocks quickly
        if (handle != null) {
            try {
                handle.closeAudioRecord()
            } catch (_: Throwable) {
            }
        }

        // 2. Invoke the owner's registered releaser safely
        if (stopper != null) {
            try {
                stopper.invoke()
            } catch (_: Throwable) {
            }
        }

        // 3. Ensure the tracked recording thread is stopped (bounded 500ms join -> interrupt + log)
        val thread = handle?.threadProvider?.invoke()
        if (thread != null) {
            joinThreadBounded(
                thread = thread,
                ownerId = ownerId,
                timeoutMs = DEFAULT_THREAD_JOIN_TIMEOUT_MS,
                contextLabel = reason
            )
        }

        staleOwners.remove(ownerId)
        activeHandles.remove(ownerId)
        if (currentOwner == ownerId) {
            currentOwner = null
        }

        if (logAsStale) {
            emitDiagnostic(
                kind = MicDiagnosticKind.STALE_FORCE_RELEASE,
                ownerId = ownerId,
                detail = "Force-released stale mic owner '$ownerId' ($reason) before granting new owner.",
                stackTrace = ""
            )
        }
    }

    private fun closeAudioRecordSafely(rec: AudioRecord) {
        try {
            if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                rec.stop()
            }
        } catch (_: Throwable) {
        }
        try {
            rec.release()
        } catch (_: Throwable) {
        }
    }

    private fun snapshotThread(thread: Thread?): Pair<String, String> {
        if (thread == null) return "unknown" to ""
        val name = try {
            thread.name.ifBlank { "unnamed-thread" }
        } catch (_: Throwable) {
            "unknown"
        }
        val stack = try {
            thread.stackTrace
                .take(MAX_STACK_FRAMES)
                .joinToString("\n") { "    at $it" }
        } catch (_: Throwable) {
            ""
        }
        return name to stack
    }

    private fun emitDiagnostic(
        kind: MicDiagnosticKind,
        ownerId: String,
        detail: String,
        stackTrace: String
    ) {
        val logger = diagnosticLogger ?: return
        try {
            logger(kind, ownerId, detail, stackTrace)
        } catch (_: Throwable) {
        }
    }

    private fun <T> WeakReference<T>.getAndClear(): T? {
        val value = get()
        clear()
        return value
    }
}
