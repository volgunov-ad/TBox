package vad.dashing.rootsvc

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.rootsvc.policy.DeadSystemCause

class DeadSystemCauseTest {
    open class DeadObjectException : RuntimeException()
    class DeadSystemException : DeadObjectException()

    @Test
    fun nestedCauseCountsAsDeadBinder() {
        val nested = RuntimeException("wrap", DeadObjectException())
        assertTrue(DeadSystemCause.hasDeadBinderException(nested))
        assertTrue(DeadSystemCause.isSystemServerDead(nested, false))
        assertFalse(DeadSystemCause.isSystemServerDead(nested, true))
    }

    @Test
    fun cyclicCauseDoesNotLoopForever() {
        val a = RuntimeException("a")
        val b = RuntimeException("b", a)
        a.initCause(b)
        assertFalse(DeadSystemCause.hasDeadBinderException(a))
    }

    @Test
    fun liveBinderIsNotSystemDeath() {
        val err = DeadObjectException()
        assertFalse(DeadSystemCause.isSystemServerDead(err, true))
    }

    @Test
    fun missingBinderNeedsDeadSystemException() {
        assertFalse(DeadSystemCause.isSystemServerDead(DeadObjectException(), null))
        assertTrue(DeadSystemCause.isSystemServerDead(DeadSystemException(), null))
    }

    @Test
    fun deadSystemNestedUnderInvocationStillCounts() {
        val err = RuntimeException("invoke", DeadSystemException())
        assertTrue(DeadSystemCause.hasDeadSystemException(err))
        assertTrue(DeadSystemCause.isSystemServerDead(err, false))
    }
}
