package com.example.voice

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Enforces strict single-microphone ownership across WakeWordController,
 * LiveVoiceController, VoiceController, and EnrollmentRecorder so two Android
 * AudioRecord / SpeechRecognizer instances NEVER contend for the microphone.
 */
object MicOwnershipManager {

    private val lock = ReentrantLock()
    private val releasers = ConcurrentHashMap<String, () -> Unit>()

    @Volatile
    private var currentOwner: String? = null

    fun registerReleaser(ownerId: String, stopAndReleaseSync: () -> Unit) {
        releasers[ownerId] = stopAndReleaseSync
    }

    /**
     * Stops and awaits hardware release of any previous owner BEFORE transferring
     * microphone ownership to [ownerId]. Call from a background thread (never Main).
     */
    fun acquireExclusive(
        ownerId: String,
        settleDelayMs: Long = 90L
    ) {
        lock.withLock {
            val prev = currentOwner
            if (prev != null && prev != ownerId) {
                try {
                    releasers[prev]?.invoke()
                } catch (_: Throwable) {
                }
                if (settleDelayMs > 0L) {
                    try {
                        Thread.sleep(settleDelayMs)
                    } catch (_: InterruptedException) {
                    }
                }
            } else {
                // Also ensure any other registered holders are idle
                for ((otherId, stopper) in releasers) {
                    if (otherId != ownerId) {
                        try {
                            stopper.invoke()
                        } catch (_: Throwable) {
                        }
                    }
                }
            }
            currentOwner = ownerId
        }
    }

    fun release(ownerId: String) {
        lock.withLock {
            if (currentOwner == ownerId) {
                currentOwner = null
            }
        }
    }

    fun releaseAllBlocking(settleDelayMs: Long = 80L) {
        lock.withLock {
            for ((_, stopper) in releasers) {
                try {
                    stopper.invoke()
                } catch (_: Throwable) {
                }
            }
            currentOwner = null
            if (settleDelayMs > 0L) {
                try {
                    Thread.sleep(settleDelayMs)
                } catch (_: InterruptedException) {
                }
            }
        }
    }

    fun activeOwner(): String? = currentOwner
}
