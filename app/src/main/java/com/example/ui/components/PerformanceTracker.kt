package com.example.ui.components

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.FrameMetrics
import androidx.annotation.RequiresApi

object PerformanceTracker {
    private const val TAG = "PerfTracker"
    private var isTracking = false
    private var metricsThread: HandlerThread? = null

    @RequiresApi(Build.VERSION_CODES.N)
    fun startTracking(activity: Activity) {
        if (isTracking) return
        try {
            val window = activity.window ?: return
            val thread = HandlerThread("Swarix-FrameMetrics").apply {
                isDaemon = true
                start()
            }
            metricsThread = thread
            val handler = Handler(thread.looper)
            window.addOnFrameMetricsAvailableListener({ _, frameMetrics, _ ->
                val totalDuration = frameMetrics.getMetric(FrameMetrics.TOTAL_DURATION)
                if (totalDuration > 32_000_000) {
                    Log.w(TAG, "Frame dropped: ${totalDuration / 1_000_000}ms")
                }
            }, handler)
            isTracking = true
            Log.d(TAG, "Frame metrics tracking started on dedicated background HandlerThread")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start frame metrics tracking safely", e)
        }
    }
}
