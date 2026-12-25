package app.nivert.keyboard.ota

import android.app.job.JobParameters
import android.app.job.JobService
import android.content.Intent
import android.os.PowerManager
import java.io.IOException

/**
 * Sprawdzanie w tle (proces ":ota"). Przy zgaszonym ekranie instaluje od razu. Gdy telefon jest
 * w użyciu, tylko powiadamia, bo instalacja zamknęłaby klawiaturę w trakcie pisania.
 * Błędy sieci są ciche, spróbujemy następnym razem.
 */
class OtaJob : JobService() {

    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            val ota = Ota(this)
            try {
                if (ota.auto) check(ota)
            } catch (e: IOException) {
                val msg = e.message.orEmpty()
                // O odrzuconym pliku warto wiedzieć, o braku sieci nie.
                val important = msg.startsWith("Podpis") ||
                    msg.startsWith("Plik nie jest") || msg.startsWith("Wersja w pliku") || msg.startsWith("Nieznany adres")
                if (important && ota.mayReportError()) {
                    InstallReceiver.notify(this, "Aktualizacja wstrzymana", msg, null)
                }
            } catch (e: Exception) {
                // Np. dziwna odpowiedź z GitHuba: nic nie instalujemy.
            }
            jobFinished(params, false)
            Ota.schedule(this, ota.auto)
        }.start()
        return true
    }

    private fun inUse() = getSystemService(PowerManager::class.java)?.isInteractive != false

    private fun check(ota: Ota) {
        val u = ota.check() ?: return
        // Już poszła do instalacji i czeka na zgodę albo się nie udała: dalej ręcznie, z ekranu aktualizacji.
        if (ota.attempted == u.asset.code) return
        // Drugi raz pytamy o ekran po pobraniu: mógł się w tym czasie włączyć.
        val wait = {
            inUse().also { if (!it) ota.attempted = u.asset.code }
        }
        if (!inUse() && ota.install(u.asset, unless = wait) != null) return
        if (ota.announced == u.asset.code) return
        ota.announced = u.asset.code
        val name = u.changes.firstOrNull { it.code == u.asset.code }?.version ?: "nr ${u.asset.code}"
        InstallReceiver.notify(
            this, "Nowa wersja klawiatury $name", "Dotknij, żeby zobaczyć, co nowego, i zainstalować",
            Intent(this, OtaActivity::class.java).setAction(OtaActivity.EXTRA_CHECK).putExtra(OtaActivity.EXTRA_CHECK, true),
        )
    }

    override fun onStopJob(params: JobParameters) = true
}
