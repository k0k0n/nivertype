package app.nivert.keyboard.ota

import android.app.job.JobParameters
import android.app.job.JobService
import android.os.PowerManager

/** Sprawdzanie w tle: szuka nowej wersji, na Wi-Fi ją pobiera i mówi o niej powiadomieniem. */
class OtaJob : JobService() {

    override fun onStartJob(params: JobParameters): Boolean {
        Updates.background(this) { ota, error ->
            if (error != null) report(ota, error.message.orEmpty())
            announce(ota)
            jobFinished(params, false)
            Ota.schedule(this)
        }
        return true
    }

    private fun announce(ota: Ota) {
        val s = Updates.state
        val u = s.update ?: return
        // Ktoś właśnie na to patrzy.
        if (OtaActivity.visible) return
        when (s.stage) {
            Stage.READY -> {
                // Raz na wersję: nieudanej instalacji nie powtarzamy w kółko, tylko czeka na palec.
                if (ota.auto && !inUse() && ota.attempted != u.asset.code) {
                    ota.attempted = u.asset.code
                    Updates.installHere(ota)
                } else if (ota.announcedReady != u.asset.code) {
                    ota.announcedReady = u.asset.code
                    InstallReceiver.newVersion(this, u.version, ready = true)
                }
            }
            Stage.AVAILABLE -> if (ota.announced != u.asset.code) {
                ota.announced = u.asset.code
                InstallReceiver.newVersion(this, u.version, ready = false)
            }
            else -> Unit
        }
    }

    /** O odrzuconym pliku warto wiedzieć, o braku sieci nie. */
    private fun report(ota: Ota, msg: String) {
        val important = msg.startsWith("Podpis") ||
            msg.startsWith("Plik nie jest") || msg.startsWith("Wersja w pliku") || msg.startsWith("Nieznany adres")
        if (important && ota.mayReportError()) InstallReceiver.notify(this, "Aktualizacja wstrzymana", msg, null)
    }

    private fun inUse() = getSystemService(PowerManager::class.java)?.isInteractive != false

    override fun onStopJob(params: JobParameters) = true
}
