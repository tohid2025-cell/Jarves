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
    const val DEFAULT_HANDOFF_WAIT_TIMEOUT_MS = 1500L
    const val DEFAULT_THREAD_JOIN_TIMEOUT_MS = 500L
    private const val MAX_STACK_FRAMES = 24

    class ActiveMicHandle(
        val ownerId: String,
        val closeAudioRecord: () -> Unit,
        val threadProvider: () -> Thread? = { null }
    )

    private val lock = ReentrantLock()
    private val handoffLock = ReentrantLock()
    private val releasers = ConcurrentHashMap<String, () -> Unit>()
    private val activeHandles = ConcurrentHashMap<String, ActiveMicHandle>()
    private val staleOwners: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val lockHolderThread = AtomicReference<Thread?>(null)

    @Volatile
    private var currentOwner: String? = null

    @Volatile
    private var ownerAcquiredAtMs: Long = 0L

    /**
     * Optional hook wired by `JarvisApplication` to persist lock contention,
     * thread-join timeouts, stale force-releases, and main-thread warnings into Diagnostics.
     */
    @Volatile
    var diagnosticLogger: ((kind: MicDiagnosticKind, ownerId: String, detail: String, stackTrace: String) -> Unit)? = null

    /**
     * Optional hook wired by `JarvisApplication` to log every explicit mic handoff
     * into the in-memory Terminal under category MIC.
     */
    @Volatile
    var handoffLogger: ((stage: String, oldOwner: String, newOwner: String, heldMs: Long, detail: String) -> Unit)? = null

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
     * clean handoff or stale recovery can shut down the AudioRecord & thread before transferring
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
     * Waits cleanly for any in-flight handoff/release to finish, shuts down the previous owner's
     * AudioRecord and recording thread WITHOUT holding the fast state [lock] (preventing
     * `tryLock(250ms)` contention), and then transfers single-owner mic state to [ownerId].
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
            if (!handoffLock.tryLock()) {
                return false
            }
        } else {
            val gotHandoff = try {
                handoffLock.tryLock(DEFAULT_HANDOFF_WAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                false
            }
            if (!gotHandoff) {
                val (holderName, holderStack) = snapshotThread(lockHolderThread.get())
                emitDiagnostic(
                    kind = MicDiagnosticKind.LOCK_CONTENTION,
                    ownerId = ownerId,
                    detail = "acquireExclusive($ownerId) waited ${DEFAULT_HANDOFF_WAIT_TIMEOUT_MS}ms for handoff; held by thread '$holderName'.",
                    stackTrace = holderStack
                )
                return false
            }
        }

        return try {
            val nowStart = System.currentTimeMillis()
            val prevOwner: String?
            val prevAcquiredAt: Long
            val targetsToStop = LinkedHashMap<String, Pair<Boolean, ActiveMicHandle?>>()

            // Short critical section: snapshot owners to release and immediately unlock `lock`
            // so concurrent release() calls complete immediately without contention.
            val gotState = try {
                lock.tryLock(DEFAULT_HANDOFF_WAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                false
            }
            if (!gotState) {
                return false
            }
            val prevHolder = lockHolderThread.get()
            lockHolderThread.set(Thread.currentThread())
            try {
                prevOwner = currentOwner
                prevAcquiredAt = ownerAcquiredAtMs
                val ids = LinkedHashSet<String>()
                ids.addAll(staleOwners)
                if (prevOwner != null && prevOwner != ownerId) {
                    ids.add(prevOwner)
                }
                activeHandles.keys.forEach { id ->
                    if (id != ownerId) ids.add(id)
                }
                for (id in ids) {
                    val wasStale = staleOwners.remove(id)
                    val handle = activeHandles.remove(id)
                    targetsToStop[id] = wasStale to handle
                }
            } finally {
                lockHolderThread.set(prevHolder)
                lock.unlock()
            }

            // Release previous owners strictly outside `lock` so they never contend on release()
            var releasedPrevious = false
            for ((targetId, pair) in targetsToStop) {
                val (wasStale, handle) = pair
                stopOwnerOutsideLock(
                    ownerId = targetId,
                    handle = handle,
                    reason = if (wasStale) "staleRecovery->$ownerId" else "handoff->$ownerId",
                    logAsStale = wasStale
                )
                releasedPrevious = true
            }

            if (releasedPrevious && settleDelayMs > 0L) {
                try {
                    Thread.sleep(settleDelayMs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }

            val acquiredAt = System.currentTimeMillis()
            val heldMs = if (prevOwner != null && prevAcquiredAt > 0L) {
                (nowStart - prevAcquiredAt).coerceAtLeast(0L)
            } else {
                0L
            }

            // Commit the single new owner atomically after old owner fully stopped
            lock.lock()
            val prevCommitHolder = lockHolderThread.get()
            lockHolderThread.set(Thread.currentThread())
            try {
                staleOwners.remove(ownerId)
                currentOwner = ownerId
                ownerAcquiredAtMs = acquiredAt
            } finally {
                lockHolderThread.set(prevCommitHolder)
                lock.unlock()
            }

            val oldLabel = prevOwner ?: "none"
            val stage = if (prevOwner != null && prevOwner != ownerId) "MIC_HANDOFF" else "MIC_ACQUIRE"
            emitHandoff(
                stage = stage,
                oldOwner = oldLabel,
                newOwner = ownerId,
                heldMs = heldMs,
                detail = if (stage == "MIC_HANDOFF") {
                    "Mic handoff: old=$oldLabel -> new=$ownerId held=${heldMs}ms"
                } else {
                    "Mic acquired: old=$oldLabel -> new=$ownerId"
                }
            )
            true
        } finally {
            handoffLock.unlock()
        }
    }

    /**
     * Fast, bounded, idempotent release.
     *
     * Because [acquireExclusive] never holds [lock] while stopping/joining threads, normal
     * handoff releases succeed immediately. If an external holder genuinely keeps [lock]
     * beyond [timeoutMs], marks [ownerId] as `stale`, logs the actual holder thread & stack
     * trace, and returns `false`.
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

        val prevHolder = lockHolderThread.get()
        lockHolderThread.set(Thread.currentThread())
        val wasCurrent: Boolean
        val heldMs: Long
        try {
            staleOwners.remove(ownerId)
            activeHandles.remove(ownerId)
            wasCurrent = currentOwner == ownerId
            if (wasCurrent) {
                heldMs = if (ownerAcquiredAtMs > 0L) {
                    (System.currentTimeMillis() - ownerAcquiredAtMs).coerceAtLeast(0L)
                } else {
                    0L
                }
                currentOwner = null
                ownerAcquiredAtMs = 0L
            } else {
                heldMs = 0L
            }
        } finally {
            lockHolderThread.set(prevHolder)
            lock.unlock()
        }

        if (wasCurrent) {
            emitHandoff(
                stage = "MIC_RELEASE",
                oldOwner = ownerId,
                newOwner = "none",
                heldMs = heldMs,
                detail = "Mic released: old=$ownerId -> new=none held=${heldMs}ms"
            )
        }
        return true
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
        val prevHolder = lockHolderThread.get()
        lockHolderThread.set(Thread.currentThread())
        val hadLeftover: Boolean
        val previousOwner: String?
        val oldStale: List<String>
        val targets = LinkedHashMap<String, ActiveMicHandle?>()
        try {
            hadLeftover = currentOwner != null || staleOwners.isNotEmpty() || activeHandles.isNotEmpty()
            previousOwner = currentOwner
            oldStale = staleOwners.toList()
            val ids = LinkedHashSet<String>().apply {
                previousOwner?.let(::add)
                addAll(oldStale)
                addAll(activeHandles.keys)
            }
            for (id in ids) {
                targets[id] = activeHandles.remove(id)
            }
            staleOwners.clear()
            activeHandles.clear()
            currentOwner = null
            ownerAcquiredAtMs = 0L
        } finally {
            lockHolderThread.set(prevHolder)
            lock.unlock()
        }

        targets.forEach { (id, handle) ->
            stopOwnerOutsideLock(id, handle, reason = "startupCleanup", logAsStale = false)
        }
        if (hadLeftover) {
            emitDiagnostic(
                kind = MicDiagnosticKind.STARTUP_CLEANUP,
                ownerId = previousOwner ?: oldStale.firstOrNull() ?: "none",
                detail = "Cleared leftover mic state on startup (owner=$previousOwner, stale=$oldStale).",
                stackTrace = ""
            )
        }
    }

    fun releaseAllBlocking(settleDelayMs: Long = 80L) {
        val gotHandoff = try {
            handoffLock.tryLock(DEFAULT_HANDOFF_WAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        if (!gotHandoff) {
            val owner = currentOwner
            val holder = lockHolderThread.get()
            val (holderName, holderStack) = snapshotThread(holder)
            emitDiagnostic(
                kind = MicDiagnosticKind.LOCK_CONTENTION,
                ownerId = owner ?: "all",
                detail = "releaseAllBlocking waited for handoff; lock held by thread '$holderName'.",
                stackTrace = holderStack
            )
            return
        }
        try {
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

            val prevOwner: String?
            val prevAcquiredAt: Long
            val targets = LinkedHashMap<String, ActiveMicHandle?>()
            val prevHolder = lockHolderThread.get()
            lockHolderThread.set(Thread.currentThread())
            try {
                prevOwner = currentOwner
                prevAcquiredAt = ownerAcquiredAtMs
                val ids = LinkedHashSet<String>().apply {
                    currentOwner?.let(::add)
                    addAll(staleOwners)
                    addAll(activeHandles.keys)
                    addAll(releasers.keys)
                }
                for (id in ids) {
                    targets[id] = activeHandles.remove(id)
                }
                currentOwner = null
                ownerAcquiredAtMs = 0L
                staleOwners.clear()
                activeHandles.clear()
            } finally {
                lockHolderThread.set(prevHolder)
                lock.unlock()
            }

            targets.forEach { (id, handle) ->
                stopOwnerOutsideLock(id, handle, reason = "releaseAllBlocking", logAsStale = false)
            }
            if (settleDelayMs > 0L) {
                try {
                    Thread.sleep(settleDelayMs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
            if (prevOwner != null) {
                val heldMs = if (prevAcquiredAt > 0L) (System.currentTimeMillis() - prevAcquiredAt).coerceAtLeast(0L) else 0L
                emitHandoff(
                    stage = "MIC_RELEASE_ALL",
                    oldOwner = prevOwner,
                    newOwner = "none",
                    heldMs = heldMs,
                    detail = "Mic released all: old=$prevOwner -> new=none held=${heldMs}ms"
                )
            }
        } finally {
            handoffLock.unlock()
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
        val prevHolder = lockHolderThread.get()
        lockHolderThread.set(Thread.currentThread())
        try {
            block()
        } finally {
            lockHolderThread.set(prevHolder)
            lock.unlock()
        }
    }

    internal fun resetForTests() {
        releasers.clear()
        activeHandles.clear()
        staleOwners.clear()
        currentOwner = null
        ownerAcquiredAtMs = 0L
        lockHolderThread.set(null)
        diagnosticLogger = null
        handoffLogger = null
        mainThreadCheck = {
            try {
                val mainLooper = Looper.getMainLooper()
                mainLooper != null && Thread.currentThread() === mainLooper.thread
            } catch (_: Throwable) {
                false
            }
        }
    }

    private fun stopOwnerOutsideLock(
        ownerId: String,
        handle: ActiveMicHandle?,
        reason: String,
        logAsStale: Boolean
    ) {
        val stopper = releasers[ownerId]

        // 1. Explicitly close the tracked AudioRecord first so capture unblocks quickly
        if (handle != null) {
            try {
                handle.closeAudioRecord()
            } catch (_: Throwable) {
            }
        }

        // 2. Invoke the owner's registered releaser safely (never holds `lock` so release() won't contend)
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

        if (logAsStale) {
            emitDiagnostic(
                kind = MicDiagnosticKind.STALE_FORCE_RELEASE,
                ownerId = ownerId,
                detail = "Recovered stale mic owner '$ownerId' ($reason) before granting new owner.",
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

    private fun emitHandoff(
        stage: String,
        oldOwner: String,
        newOwner: String,
        heldMs: Long,
        detail: String
    ) {
        val logger = handoffLogger ?: return
        try {
            logger(stage, oldOwner, newOwner, heldMs, detail)
        } catch (_: Throwable) {
        }
    }

    private fun <T> WeakReference<T>.getAndClear(): T? {
        val value = get()
        clear()
        return value
    }
}
