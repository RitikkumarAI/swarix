package com.example.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import com.example.core.cache.LocalStorageCacheManager
import com.example.data.local.SwarixDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class ProactiveCachingWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val database = SwarixDatabase.getDatabase(applicationContext)
        LocalStorageCacheManager.getInstance(applicationContext)

        // Read a single snapshot instead of collecting an infinite Room Flow so WorkManager finishes cleanly
        database.musicDao().getRecentlyPlayed().first().take(3)

        ListenableWorker.Result.success()
    }
}
