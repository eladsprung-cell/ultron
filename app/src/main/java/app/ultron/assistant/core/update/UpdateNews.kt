package app.ultron.assistant.core.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.ultron.assistant.BuildConfig
import app.ultron.assistant.UltronActivity
import app.ultron.assistant.R
import app.ultron.assistant.core.permission.AppPermission
import app.ultron.assistant.core.permission.PermissionManager
import app.ultron.assistant.core.profile.Profiles
import app.ultron.assistant.core.schedule.inAppLanguage
import app.ultron.assistant.core.settings.SettingsStore
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Tells about every new version with one notification, and what is new in it. */
@Singleton
class UpdateNews @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val source: ReleaseSource,
    private val updates: UpdateRepository,
    private val settings: SettingsStore,
    private val profiles: Profiles,
    private val permissions: PermissionManager,
) {
    private val file = context.getSharedPreferences("update_news", Context.MODE_PRIVATE)
    private val manager = context.getSystemService(NotificationManager::class.java)
    internal var clock: () -> LocalTime = LocalTime::now

    /** Looks now and then, also when Ultron is closed. It can wait, so Android chooses a good moment. */
    fun start() {
        // The version that was announced is installed now.
        if (AppVersion.parse(file.getString(TOLD, null).orEmpty())?.let { it <= installed() } == true) manager.cancel(NOTE)
        val work = PeriodicWorkRequestBuilder<UpdateWorker>(2, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("update_news", ExistingPeriodicWorkPolicy.KEEP, work)
    }

    /** True when a notification was shown. */
    suspend fun look(): Boolean {
        if (!settings.current().updateNews || profiles.kids || !permissions.isGranted(AppPermission.NOTIFICATIONS)) return false
        val release = try { source.latest() } catch (_: UpdateException) { return false }
        if (release.version <= installed() || file.getString(TOLD, null) == release.version.toString()) return false
        updates.found(release)
        show(release)
        file.edit { putString(TOLD, release.version.toString()) }
        return true
    }

    private fun installed() = requireNotNull(AppVersion.parse(BuildConfig.VERSION_NAME))

    private fun show(release: Release) {
        val words = context.inAppLanguage()
        manager.createNotificationChannel(NotificationChannel("updates", words.getString(R.string.settings_updates), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            context, NOTE, Intent(context, UltronActivity::class.java).putExtra(UltronActivity.EXTRA_OPEN, "settings/updates").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val news = whatsNew(release.notes, words.resources.configuration.locales[0].language != "en").ifEmpty { words.getString(R.string.update_news_tap) }
        manager.notify(
            NOTE,
            NotificationCompat.Builder(words, "updates").setSmallIcon(R.drawable.ic_mic)
                .setContentTitle(words.getString(R.string.update_news_title, release.version.toString()))
                .setContentText(words.getString(R.string.update_news_tap))
                .setStyle(NotificationCompat.BigTextStyle().bigText(news))
                .setContentIntent(open).setAutoCancel(true)
                // A version that comes out at night waits quietly for the morning.
                .setSilent(clock().hour !in 8..21).build(),
        )
    }

    companion object {
        private const val TOLD = "told"
        internal const val NOTE = 73

        /** The part of the release notes in one language, as plain text. Release notes have "## עברית" and "## English". */
        internal fun whatsNew(notes: String, hebrew: Boolean): String = notes.replace("\r", "").substringAfter(if (hebrew) "## עברית" else "## English", "")
            .substringBefore("\n## ").replace("**", "").lines().map(String::trim).filter(String::isNotEmpty).joinToString("\n").take(700)
    }
}

class UpdateWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    @EntryPoint @InstallIn(SingletonComponent::class) interface Parts { fun news(): UpdateNews }

    override suspend fun doWork(): Result {
        EntryPointAccessors.fromApplication(applicationContext, Parts::class.java).news().look()
        // Without an answer it simply looks again next time.
        return Result.success()
    }
}
