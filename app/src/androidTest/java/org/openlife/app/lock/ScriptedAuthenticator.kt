package org.openlife.app.lock

import androidx.fragment.app.FragmentActivity
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Test authenticator: records prompts and lets the test decide their outcome. */
class ScriptedAuthenticator(@Volatile var available: LockAvailability = LockAvailability.AVAILABLE) :
    BiometricAuthenticator {
    val requests = AtomicInteger()
    private val pending = AtomicReference<((AuthOutcome) -> Unit)?>(null)
    private val lock = Object()

    override fun availability(): LockAvailability = available

    override fun authenticate(activity: FragmentActivity, onResult: (AuthOutcome) -> Unit) {
        synchronized(lock) {
            pending.set(onResult)
            requests.incrementAndGet()
            lock.notifyAll()
        }
    }

    /** Waits on the request monitor until [authenticate] has stored a pending callback. */
    fun awaitRequest(timeoutMs: Long = WAIT_MS) {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        synchronized(lock) {
            while (pending.get() == null) {
                val leftNanos = deadline - System.nanoTime()
                check(leftNanos > 0) { "no authentication was requested" }
                lock.wait(TimeUnit.NANOSECONDS.toMillis(leftNanos).coerceAtLeast(1L))
            }
        }
    }

    fun complete(outcome: AuthOutcome) {
        val callback = checkNotNull(pending.getAndSet(null)) { "no pending authentication" }
        InstrumentationRegistry.getInstrumentation().runOnMainSync { callback(outcome) }
    }

    private companion object {
        const val WAIT_MS = 30_000L
    }
}
