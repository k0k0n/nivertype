package app.nivert.keyboard.ota

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.FrameLayout
import android.widget.TextView
import app.nivert.keyboard.R
import app.nivert.keyboard.SetupActivity
import app.nivert.keyboard.t
import app.nivert.keyboard.ui.Screen

/** Ekran aktualizacji (proces ":ota"): przełączniki i popup, w którym dzieje się cała aktualizacja. */
class OtaActivity : Activity() {

    private lateinit var ota: Ota
    private lateinit var screen: Screen
    private var permValue: TextView? = null
    private var notifyValue: TextView? = null
    private var popup: UpdatePopup? = null
    private var runWhenFound = false
    private var shown: Stage? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ota = Ota(this)
        screen = Screen(this)
        build()
        Ota.schedule(this)
        // Wiemy już o nowej wersji: popup ma być gotowy od razu, bez szukania przycisku.
        val waiting = intent.getBooleanExtra(EXTRA_CHECK, false) || Ota.waiting(this)
        if (if (savedInstanceState == null) waiting else savedInstanceState.getBoolean(OPEN)) openPopup(calm = false)
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_RUN, false)) runSoon()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_CHECK, false)) openPopup(calm = false)
        if (intent.getBooleanExtra(EXTRA_RUN, false)) runSoon()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putBoolean(OPEN, popup != null)
    }

    private fun installedName() = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

    private fun build() {
        val s = screen
        s.clear()
        s.backBar(t(R.string.updates)) { finish() }
        val p = packageManager.getPackageInfo(packageName, 0)
        val now = Updates.state
        shown = now.stage

        // Jeden główny przycisk, zawsze na górze: sprawdza, a gdy jest nowa wersja, otwiera jej popup.
        val u = now.update
        s.button(if (u == null) t(R.string.check_for_updates) else t(R.string.update_to, u.version), u != null) { openPopup(calm = true) }
        s.status(
            when {
                now.stage == Stage.DOWNLOADING -> t(R.string.downloading_in_the_background)
                now.stage == Stage.READY -> t(R.string.downloaded_waiting_to_be_installed)
                else -> t(R.string.installed_version, p.versionName)
            },
        )

        s.group(footer = t(R.string.checks_about_every_15_minutes)) {
            toggle(t(R.string.check_in_the_background), Ota.checksAlone(this@OtaActivity)) { Ota.setChecksAlone(this@OtaActivity, it) }
            toggle(t(R.string.download_over_wifi), ota.wifiDownload, t(R.string.only_on_unmetered_networks)) { ota.wifiDownload = it }
            toggle(t(R.string.install_while_the_screen_is), ota.auto, t(R.string.without_asking_when_youre_not)) { ota.auto = it }
        }

        s.group {
            notifyValue = nav(t(R.string.notifications)) { askNotify(settings = true) }
            permValue = nav(t(R.string.permission_to_install)) {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            }
            nav(t(R.string.whats_new)) { startActivity(Intent(this@OtaActivity, SetupActivity::class.java).putExtra(SetupActivity.EXTRA_NEWS, true)) }
        }

        s.group(
            footer = t(R.string.downloads_come_only_from_nivertype),
        ) {
            info(t(R.string.installed_version_2), "${p.versionName} (${p.longVersionCode})")
        }
        refresh()
    }

    // ---------- Popup ----------

    private fun openPopup(calm: Boolean) {
        val s = Updates.state
        // Gotowa albo trwająca aktualizacja zostaje, resztę sprawdzamy od nowa.
        if (!s.busy && s.stage != Stage.AVAILABLE && s.stage != Stage.READY) Updates.check(this)
        if (popup != null) return
        val offer = !InstallReceiver.canNotify(this) && !ota.notifyOffered
        val w = UpdatePopup(
            this, installedName(), if (offer) ({ askNotify(settings = false) }) else null,
            onPage = ::openPage,
            onButton = { if (it == Stage.DOWNLOADING) Updates.cancel() else Updates.run(this) },
            onClosed = ::popupClosed,
        )
        popup = w
        screen.root.addView(w, FrameLayout.LayoutParams(-1, -2))
        w.requestApplyInsets()
        w.show(Updates.state)
        w.open(calm)
    }

    private fun popupClosed() {
        popup = null
        runWhenFound = false
        Updates.windowClosed()
        build()
    }

    /** „Aktualizuj” stuknięte w ustawieniach: ten proces może jeszcze nie znać wydania, więc czekamy, aż je znajdzie. */
    private fun runSoon() {
        runWhenFound = true
        changed()
    }

    private fun openPage() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Ota.PAGE)))
        } catch (e: ActivityNotFoundException) {
            // Telefon bez przeglądarki: nie ma czego otworzyć.
        }
    }

    private fun changed() {
        val s = Updates.state
        if (runWhenFound && (s.stage == Stage.AVAILABLE || s.stage == Stage.READY)) {
            runWhenFound = false
            Updates.run(this)
            return
        }
        popup?.show(s)
        if (s.stage != shown) build()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        popup?.close() ?: @Suppress("DEPRECATION") super.onBackPressed()
    }

    // ---------- Zgody ----------

    /** Pierwszy raz pyta Android, a po odmowie zostają tylko jego ustawienia. */
    private fun askNotify(settings: Boolean) {
        val missing = Build.VERSION.SDK_INT >= 33 && checkSelfPermission(NOTIFY) != PackageManager.PERMISSION_GRANTED
        val asked = ota.notifyOffered
        ota.notifyOffered = true
        if (missing && (!asked || shouldShowRequestPermissionRationale(NOTIFY) || !settings)) requestPermissions(arrayOf(NOTIFY), 1)
        else startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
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
        permValue?.text = if (packageManager.canRequestPackageInstalls()) t(R.string.granted) else t(R.string.none)
        notifyValue?.text = if (InstallReceiver.canNotify(this)) t(R.string.on) else t(R.string.off)
    }

    companion object {
        @Volatile var visible = false
        private const val NOTIFY = "android.permission.POST_NOTIFICATIONS"
        private const val OPEN = "popup"

        /** Otwórz od razu popup aktualizacji (z powiadomienia o nowej wersji). */
        const val EXTRA_CHECK = "sprawdz"

        /** I od razu aktualizuj. */
        const val EXTRA_RUN = "aktualizuj"
    }
}
