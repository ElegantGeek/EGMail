package com.elegantgeek.egmail.mail

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.elegantgeek.egmail.core.AppGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** WorkManager 定时同步（最短 15 分钟一次）。 */
class SyncWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        runCatching {
            if (!AppGraph.isReady) AppGraph.init(applicationContext)
            AppGraph.sync.syncAllBlocking("workmanager")
        }.fold(onSuccess = { Result.success() }, onFailure = { Result.retry() })
    }
}
