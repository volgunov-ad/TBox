package vad.dashing.camd

import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

internal class ManualSnapScheduler : SnapScheduler {
    private data class Job(val due: Long, val task: () -> Unit, var cancelled: Boolean = false)

    private val jobs = ArrayList<Job>()
    var nowMs: Long = 0L

    override fun schedule(delayMs: Long, task: () -> Unit): ScheduledFuture<*> {
        val job = Job(nowMs + delayMs, task)
        jobs.add(job)
        return object : ScheduledFuture<Unit> {
            override fun cancel(mayInterruptIfRunning: Boolean): Boolean {
                job.cancelled = true
                return true
            }
            override fun isCancelled(): Boolean = job.cancelled
            override fun isDone(): Boolean = job.cancelled
            override fun get(): Unit = Unit
            override fun get(timeout: Long, unit: TimeUnit): Unit = Unit
            override fun getDelay(unit: TimeUnit): Long = 0
            override fun compareTo(other: java.util.concurrent.Delayed): Int = 0
        }
    }

    fun advanceTo(elapsed: Long) {
        nowMs = elapsed
        jobs.filter { !it.cancelled && it.due <= nowMs }.forEach { job ->
            job.cancelled = true
            job.task()
        }
    }
}
