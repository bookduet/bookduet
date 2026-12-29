package org.bookduet.player

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import java.util.concurrent.TimeUnit

/** Sees to it that a book which a server reads ahead comes to the phone, also when the app isn't open any more. */
fun interface BringingJobs {
    /** For [work], read by a [voice] of the server [source]. */
    fun plan(source: String, work: Long, voice: String, wifiOnly: Boolean)
}

@ContributesBinding(AppScope::class)
@Inject
class AndroidBringingJobs(private val context: Context) : BringingJobs {
    override fun plan(source: String, work: Long, voice: String, wifiOnly: Boolean) {
        val network = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val job = OneTimeWorkRequestBuilder<BringingJob>()
            .setInputData(workDataOf(Source to source, Work to work, Voice to voice))
            .setConstraints(Constraints(requiredNetworkType = network))
            // The server takes hours: Android asks after ten minutes, twenty more, and so on.
            .setBackoffCriteria(BackoffPolicy.LINEAR, MinutesBetween, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork("bring $source $work $voice", ExistingWorkPolicy.REPLACE, job)
    }

    internal companion object {
        const val Source = "source"
        const val Work = "work"
        const val Voice = "voice"
        const val MinutesBetween = 10L
    }
}

/** The application: what Android starts by itself finds the rest of the app through it. */
interface HasMadeBooks {
    val madeBooks: MadeBooks
}

class BringingJob(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val books = (applicationContext as? HasMadeBooks)?.madeBooks ?: return Result.failure()
        val narrating = Narrating(
            inputData.getString(AndroidBringingJobs.Source) ?: return Result.failure(),
            inputData.getLong(AndroidBringingJobs.Work, 0),
            inputData.getString(AndroidBringingJobs.Voice) ?: return Result.failure()
        )
        return if (books.bring(narrating)) Result.success() else Result.retry()
    }
}
