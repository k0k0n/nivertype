package app.nivert.keyboard.ota

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import app.nivert.keyboard.R
import app.nivert.keyboard.SetupActivity
import app.nivert.keyboard.openScreen
import app.nivert.keyboard.t
import app.nivert.keyboard.ui.Screen

/** Ekran aktualizacji (proces ":ota"): karta, w której dzieje się cała aktualizacja, i przełączniki. */
class OtaActivity : Activity() {

    private lateinit var ota: Ota
    private lateinit var screen: Screen
    private var card: UpdateCard? = null
    /** Które zgody były, gdy rysowaliśmy ekran: wiersze widać tylko przy brakujących. */
    private var shownConsents = true to true
    /** Wersja, której zmiany są pod kartą (0: żadne). */
    private var shownNews = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ota = Ota(this)
        screen = Screen(this)
        build()
        Ota.schedule(this)
        // Wiemy już o nowej wersji: karta ma ją od razu pokazać.
        if (savedInstanceState == null) open(intent, Ota.waiting(this))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        open(intent, false)
    }

    /** Stuknięte powiadomienie od razu aktualizuje, a „Co nowego?” i zaproszenie tylko pokazują, co jest. */
    private fun open(i: Intent, waiting: Boolean) {
        if (i.getBooleanExtra(EXTRA_RUN, false)) Updates.start(this)
        else if (waiting || i.getBooleanExtra(EXTRA_CHECK, false)) look()
    }

    /** Gotowa albo trwająca aktualizacja zostaje, resztę sprawdzamy od nowa. */
    private fun look() {
        val s = Updates.state
        if (!s.busy && s.stage != Stage.AVAILABLE && s.stage != Stage.READY) Updates.check(this)
    }

    private fun consents() = InstallReceiver.canNotify(this) to packageManager.canRequestPackageInstalls()

    private fun build() {
        val s = screen
        s.clear()
        s.backBar(t(R.string.updates)) { finish() }
        val p = packageManager.getPackageInfo(packageName, 0)

        card = UpdateCard(this, p.versionName.orEmpty()) { stage ->
            when (stage) {
                Stage.DOWNLOADING -> Updates.cancel()
                Stage.IDLE, Stage.LATEST -> Updates.check(this)
                else -> Updates.run(this)
            }
        }.also { it.show(Updates.state); s.add(it) }

        // Co się zmieni, widać przed instalacją. Po niej nic o tym nie wyskakuje.
        val u = Updates.state.update
        shownNews = u?.asset?.code ?: 0
        for (c in u?.changes.orEmpty()) if (c.items.isNotEmpty()) s.group(t(R.string.whats_new_in, c.version)) { c.items.forEach { bullet(it) } }

        s.group {
            toggle(t(R.string.check_in_the_background), Ota.checksAlone(this@OtaActivity)) { Ota.setChecksAlone(this@OtaActivity, it) }
            toggle(t(R.string.download_over_wifi), ota.wifiDownload, t(R.string.only_on_unmetered_networks)) { ota.wifiDownload = it }
            toggle(t(R.string.install_while_the_screen_is), ota.auto, t(R.string.without_asking_when_youre_not)) { ota.auto = it }
        }

        shownConsents = consents()
        val (notifies, installs) = shownConsents
        if (!notifies || !installs) s.group {
            if (!notifies) action(t(R.string.turn_on_update_notifications)) { askNotify() }
            if (!installs) action(t(R.string.allow_installing_updates)) {
                openScreen(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            }
        }

        s.group(footer = t(R.string.downloads_come_only_from_nivertype)) {
            nav(t(R.string.whats_new)) { startActivity(Intent(this@OtaActivity, SetupActivity::class.java).putExtra(SetupActivity.EXTRA_NEWS, true)) }
            nav(t(R.string.report_a_bug)) { openPage(Ota.PROJECT + "/issues/new/choose") }
            nav(t(R.string.source_code_and_licence)) { openPage(Ota.PROJECT) }
        }
    }

    private fun openPage(address: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)))
        } catch (e: ActivityNotFoundException) {
            // Telefon bez przeglądarki: nie ma czego otworzyć.
        }
    }

    private fun changed() {
        if ((Updates.state.update?.asset?.code ?: 0L) != shownNews) build() else card?.show(Updates.state)
    }

    // ---------- Zgody ----------

    /** Pierwszy raz pyta Android, a po odmowie zostają tylko jego ustawienia. */
    private fun askNotify() {
        val missing = Build.VERSION.SDK_INT >= 33 && checkSelfPermission(NOTIFY) != PackageManager.PERMISSION_GRANTED
        val asked = ota.notifyOffered
        ota.notifyOffered = true
        if (missing && (!asked || shouldShowRequestPermissionRationale(NOTIFY))) requestPermissions(arrayOf(NOTIFY), 1)
        else openScreen(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        visible = true
        Updates.onChange = ::changed
        changed()
        refresh()
    }

    override fun onPause() {
        visible = false
        Updates.onChange = null
        super.onPause()
    }

    override fun onDestroy() {
        if (isFinishing) Updates.windowClosed()
        super.onDestroy()
    }

    private fun refresh() {
        if (consents() != shownConsents) build()
    }

    companion object {
        @Volatile var visible = false
        private const val NOTIFY = "android.permission.POST_NOTIFICATIONS"

        /** Od razu sprawdź („Co nowego?” w powiadomieniu i zaproszenie w Ustawieniach). */
        const val EXTRA_CHECK = "sprawdz"

        /** Od razu pobierz i zainstaluj (stuknięte powiadomienie). */
        const val EXTRA_RUN = "aktualizuj"
    }
}
