package cardpotli.app

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.os.PersistableBundle
import androidx.core.content.edit
import kotlin.math.abs

/**
 * Empties the clipboard about a minute after a card number was copied. A job is used because Android
 * may stop a timer inside the app as soon as the user switches to another one.
 */
class ClipboardCleaner : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        clear(this)
        return false
    }

    override fun onStopJob(params: JobParameters) = true

    companion object {
        private const val JOB_ID = 1

        /** Android runs jobs up to about 30 seconds late, so this ends up as roughly a minute. */
        private const val CLEAR_AFTER_MS = 45_000L
        private const val COPIED_AT = "copied_at"

        fun copy(context: Context, label: String, digits: String) {
            val clip = ClipData.newPlainText(label, digits)
            // The name of ClipDescription.EXTRA_IS_SENSITIVE, which older versions do not declare.
            clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
            preferences(context).edit { putLong(COPIED_AT, System.currentTimeMillis()) }
            context.getSystemService(JobScheduler::class.java).schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, ClipboardCleaner::class.java))
                    .setMinimumLatency(CLEAR_AFTER_MS)
                    .build(),
            )
        }

        /** Some phones cancel the job when the app is swiped away. This catches up when it opens again. */
        fun clearIfOverdue(context: Context) {
            val copiedAt = preferences(context).getLong(COPIED_AT, 0)
            // The absolute difference, so that a changed clock cannot postpone this for ever.
            if (copiedAt != 0L && abs(System.currentTimeMillis() - copiedAt) > CLEAR_AFTER_MS) clear(context)
        }

        private fun clear(context: Context) {
            context.getSystemService(ClipboardManager::class.java).clearPrimaryClip()
            preferences(context).edit { remove(COPIED_AT) }
        }

        private fun preferences(context: Context) = context.getSharedPreferences("clipboard", Context.MODE_PRIVATE)
    }
}
