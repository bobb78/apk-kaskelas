package com.example

import android.os.Looper
import com.example.data.KasDatabase
import com.example.ui.KasViewModel
import com.example.ui.TransactionViewModel
import org.robolectric.Shadows

/**
 * Tracks ViewModels created during Robolectric unit/UI tests and cancels & drains
 * their coroutines before Room database teardown, preventing leaked Room transactions
 * from crashing on Main thread across consecutive tests.
 */
object TestLifecycleHelper {
    private val trackedViewModels = mutableListOf<Any>()

    fun track(vm: KasViewModel): KasViewModel {
        trackedViewModels.add(vm)
        return vm
    }

    fun track(vm: TransactionViewModel): TransactionViewModel {
        trackedViewModels.add(vm)
        return vm
    }

    fun drainAndResetAll(beforeResetDb: () -> Unit = {}) {
        runCatching { Shadows.shadowOf(Looper.getMainLooper()).idle() }
        com.example.widget.KasWidgetUpdater.cancelPendingForTest()
        trackedViewModels.forEach { vm ->
            when (vm) {
                is KasViewModel -> vm.clearForTest()
                is TransactionViewModel -> vm.clearForTest()
            }
        }
        val deadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < deadline) {
            runCatching { Shadows.shadowOf(Looper.getMainLooper()).idle() }
            val anyPending = com.example.widget.KasWidgetUpdater.hasActiveJobsForTest() ||
                trackedViewModels.any { vm ->
                    when (vm) {
                        is KasViewModel -> vm.hasActiveJobs()
                        is TransactionViewModel -> vm.hasActiveJobs()
                        else -> false
                    }
                }
            if (!anyPending) break
            Thread.sleep(5)
        }
        runCatching { Shadows.shadowOf(Looper.getMainLooper()).idle() }
        trackedViewModels.clear()
        beforeResetDb()
        KasDatabase.resetInstance()
        runCatching { Shadows.shadowOf(Looper.getMainLooper()).idle() }
    }
}
