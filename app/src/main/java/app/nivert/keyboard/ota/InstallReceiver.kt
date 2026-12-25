package app.nivert.keyboard.ota

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.widget.Toast
import app.nivert.keyboard.R
import app.nivert.keyboard.SetupActivity

/** Wynik instalacji. Gdy Android chce potwierdzenia, pokazuje je od razu albo wysyła powiadomienie. */
class InstallReceiver : BroadcastReceiver() {

    override fun onReceive(ctx: Context, intent: Intent) {
        val v = intent.getLongExtra(EXTRA_VERSION, 0)
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (OtaActivity.visible) ctx.startActivity(confirm)
                else notify(ctx, "Nowa wersja klawiatury ($v)", "Dotknij, żeby zainstalować", confirm)
            }
            PackageInstaller.STATUS_SUCCESS -> {
                val ota = Ota(ctx)
                Ota.schedule(ctx, ota.auto)
                notify(
                    ctx, "Klawiatura zaktualizowana", "Dotknij, żeby zobaczyć, co nowego",
                    // Własna akcja: inaczej system tylko pokazałby otwarte wcześniej ustawienia.
                    Intent(ctx, SetupActivity::class.java).setAction(SetupActivity.EXTRA_NEWS).putExtra(SetupActivity.EXTRA_NEWS, true),
                )
            }
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "nieznany błąd"
                if (OtaActivity.visible) Toast.makeText(ctx, "Nie udało się: $msg", Toast.LENGTH_LONG).show()
                else notify(ctx, "Aktualizacja nieudana", msg, null)
            }
        }
    }

    companion object {
        const val EXTRA_VERSION = "wersja"
        private const val CHANNEL = "aktualizacje"

        fun notify(ctx: Context, title: String, text: String, tap: Intent?) {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Aktualizacje", NotificationManager.IMPORTANCE_DEFAULT),
            )
            val pi = PendingIntent.getActivity(
                ctx, title.hashCode(), tap ?: Intent(ctx, OtaActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            nm.notify(
                title.hashCode(),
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
