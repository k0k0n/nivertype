package app.nivert.keyboard.ota

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import app.nivert.keyboard.R
import app.nivert.keyboard.SetupActivity
import app.nivert.keyboard.t

/** Wynik instalacji. Gdy Android chce potwierdzenia, pokazuje je od razu albo wysyła powiadomienie. */
class InstallReceiver : BroadcastReceiver() {

    override fun onReceive(ctx: Context, intent: Intent) {
        val v = intent.getLongExtra(EXTRA_VERSION, 0)
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val shown = OtaActivity.visible && try {
                    ctx.startActivity(confirm)
                    true
                } catch (e: Exception) {
                    false   // System nie pozwolił otworzyć okna: zostaje powiadomienie.
                }
                if (!shown) notify(ctx, t(R.string.new_keyboard_version, v), t(R.string.tap_to_install), confirm)
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Ota.schedule(ctx)
                cancel(ctx)
                notify(
                    ctx, t(R.string.keyboard_updated), t(R.string.tap_to_see_whats_new),
                    // Własna akcja: inaczej system tylko pokazałby otwarte wcześniej ustawienia.
                    Intent(ctx, SetupActivity::class.java).setAction(SetupActivity.EXTRA_NEWS).putExtra(SetupActivity.EXTRA_NEWS, true),
                )
            }
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: t(R.string.unknown_error)
                val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                val byHand = status == PackageInstaller.STATUS_FAILURE_ABORTED
                val why = if (byHand) t(R.string.installation_cancelled_you_can_try) else t(R.string.failed, msg)
                Updates.notInstalled(if (status == PackageInstaller.STATUS_FAILURE_STORAGE) why else Updates.withBlockerHint(why))
                if (!OtaActivity.visible && !byHand) notify(ctx, t(R.string.update_failed), msg, null)
            }
        }
    }

    companion object {
        const val EXTRA_VERSION = "wersja"
        /** Ważny kanał, jak w Nivert: powiadomienie wysuwa się na ekran. Ważności starego nie da się podnieść z aplikacji. */
        private const val CHANNEL = "aktualizacje_2"
        private const val OLD_CHANNEL = "aktualizacje"
        private const val NEW_VERSION = 7002

        /** Czy powiadomienie naprawdę się pokaże: zgoda, przełącznik aplikacji i jej kanał. */
        fun canNotify(ctx: Context): Boolean {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return false
            return nm.areNotificationsEnabled() && nm.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        }

        private fun cancel(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)?.cancel(NEW_VERSION)

        /** Nowa wersja: „pobrana, zainstaluj” zastępuje wcześniejsze „jest nowa”. */
        fun newVersion(ctx: Context, version: String, ready: Boolean) = notify(
            ctx, t(R.string.new_nivertype_version, version),
            if (ready) t(R.string.downloaded_tap_to_install) else t(R.string.tap_to_see_the_changes),
            Intent(ctx, OtaActivity::class.java).setAction(OtaActivity.EXTRA_CHECK).putExtra(OtaActivity.EXTRA_CHECK, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            NEW_VERSION,
        )

        fun notify(ctx: Context, title: String, text: String, tap: Intent?, id: Int = title.hashCode()) {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, t(R.string.updates), NotificationManager.IMPORTANCE_HIGH),
            )
            nm.deleteNotificationChannel(OLD_CHANNEL)
            val pi = PendingIntent.getActivity(
                ctx, id, tap ?: Intent(ctx, OtaActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            nm.notify(
                id,
                Notification.Builder(ctx, CHANNEL)
                    .setSmallIcon(R.drawable.ic_ota)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build(),
            )
        }
    }
}
