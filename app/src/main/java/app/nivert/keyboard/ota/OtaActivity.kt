package app.nivert.keyboard.ota

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.TextView
import app.nivert.keyboard.SetupActivity
import app.nivert.keyboard.ui.Screen

/** Ekran aktualizacji (proces ":ota"): włącznik i ręczne sprawdzenie. */
class OtaActivity : Activity() {

    private lateinit var ota: Ota
    private lateinit var screen: Screen
    private var permValue: TextView? = null
    private var statusValue: TextView? = null
    private var mainButton: TextView? = null
    private var message = ""
    private var found: Ota.Update? = null
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ota = Ota(this)
        screen = Screen(this)
        build()
        // Po aktualizacji z wersji, która sprawdzała co 6 godzin.
        Ota.schedule(this, ota.auto)
        // Wiemy już o nowej wersji: przycisk aktualizacji ma czekać od razu, bez szukania go.
        val waiting = intent.getBooleanExtra(EXTRA_CHECK, false) || Ota.waiting(this)
        if (savedInstanceState == null && waiting) checkNow()
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
    }

    private fun build() {
        val s = screen
        s.clear()
        s.backBar("Aktualizacje") { finish() }
        val p = packageManager.getPackageInfo(packageName, 0)

        // Jeden główny przycisk, zawsze na górze: sprawdza, a gdy jest nowa wersja, aktualizuje.
        val u = found
        val v = u?.let { x -> x.changes.firstOrNull { it.code == x.asset.code }?.version ?: "nr ${x.asset.code}" }
        mainButton = if (u == null) s.button("Sprawdź aktualizacje", false) { checkNow() }
        else s.button("Zaktualizuj do $v", true) { installNow(u.asset) }
        if (message.isEmpty()) message = "Zainstalowana wersja ${p.versionName}"
        statusValue = s.status(message)

        if (u != null) {
            s.group("Co nowego w $v", "Do pobrania: %.1f MB".format(u.asset.size / 1e6)) {
                if (u.changes.isEmpty()) bullet("To wydanie nie ma listy zmian.")
                u.changes.firstOrNull { it.code == u.asset.code }?.items?.forEach { bullet(it) }
            }
            // Pominięte po drodze wersje też mają swoje zmiany.
            for (c in u.changes) if (c.code != u.asset.code) s.group("Także z wersji ${c.version}") { c.items.forEach { bullet(it) } }
        }

        s.group(
            footer = "Pobieramy tylko z wydań Nivertype na GitHubie, bez konta i tylko przez HTTPS. " +
                "Plik z innym podpisem niż zainstalowana klawiatura zostanie odrzucony.",
        ) {
            info("Zainstalowana wersja", "${p.versionName} (${p.longVersionCode})")
        }

        s.group(footer = "Sprawdzanie co ok. 20 minut (uśpiony telefon rzadziej). Przy zgaszonym ekranie instaluje się " +
                "samo, a gdy używasz telefonu, przychodzi powiadomienie, żeby nie przerwać pisania.") {
            toggle("Aktualizuj automatycznie", ota.auto) { on ->
                ota.auto = on
                Ota.schedule(this@OtaActivity, on)
                say(if (on) "Automatyczne włączone" else "Automatyczne wyłączone")
            }
        }

        s.group {
            nav("Co nowego") { startActivity(Intent(this@OtaActivity, SetupActivity::class.java).putExtra(SetupActivity.EXTRA_NEWS, true)) }
            permValue = nav("Zgoda na instalowanie") {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            }
        }
        refresh()
    }

    override fun onResume() {
        super.onResume()
        visible = true
        refresh()
    }

    override fun onPause() {
        visible = false
        super.onPause()
    }

    private fun refresh() {
        permValue?.text = if (packageManager.canRequestPackageInstalls()) "Jest" else "Brak"
    }

    /** Najpierw pokazuje, co nowego. Instaluje dopiero po stuknięciu „Zainstaluj”. */
    private fun checkNow() = work("Sprawdzam…") {
        val u = ota.check()
        runOnUiThread {
            if (isDestroyed) return@runOnUiThread
            found = u
            build()
        }
        if (u == null) "Masz najnowszą wersję" else "Jest nowa wersja, dotknij przycisku"
    }

    private fun installNow(a: Asset) = work("Pobieram…") {
        ota.install(a)
        "Instaluję…"
    }

    private fun work(start: String, block: () -> String) {
        if (busy) return
        busy = true
        mainButton?.alpha = 0.5f
        say(start)
        Thread {
            val msg = try {
                block()
            } catch (e: Exception) {
                e.message ?: e.javaClass.simpleName
            }
            runOnUiThread {
                busy = false
                mainButton?.alpha = 1f
                say(msg)
            }
        }.start()
    }

    private fun say(s: String) {
        message = s
        statusValue?.text = s
    }

    companion object {
        @Volatile var visible = false

        /** Sprawdź od razu po otwarciu (z powiadomienia o nowej wersji). */
        const val EXTRA_CHECK = "sprawdz"
    }
}
