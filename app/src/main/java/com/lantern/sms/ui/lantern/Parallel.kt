package com.lantern.sms.ui.lantern

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** Spreads the pixel rows of one bubble across every core. */
internal object Parallel {
    private val cores = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
    private val pool = Executors.newFixedThreadPool(cores) { task ->
        // below normal so a render never competes with the frame being drawn
        Thread(task, "bubble-render").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }
    }
    private const val BAND = 8

    /** Calls [row] once for every y in 0 until [count]; returns when all rows are done. */
    fun rows(count: Int, row: (Int) -> Unit) {
        val next = AtomicInteger()
        val worker = Callable {
            while (true) {
                val start = next.getAndAdd(BAND)
                if (start >= count) break
                for (y in start until minOf(start + BAND, count)) row(y)
            }
        }
        pool.invokeAll(List(cores) { worker }).forEach { it.get() }
    }
}
