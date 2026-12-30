package app.nivert.keyboard.ota

import android.app.job.JobParameters
import android.app.job.JobService
import android.os.PowerManager
import app.nivert.keyboard.R
import app.nivert.keyboard.t
import java.io.IOException

/** Sprawdzanie w tle: szuka nowej wersji, na Wi-Fi ją pobiera i mówi o niej powiadomieniem. */
class OtaJob : JobService() {

    override fun onStartJob(params: JobParameters): Boolean {
        val found = params.jobId == Ota.FOUND_JOB
        Updates.background(this, ask = !found) { ota, error ->
            if (error is Rejected) report(ota, error.message.orEmpty())
            val again = announce(ota)
            jobFinished(params, !found && error is IOException && error !is Rejected)
            Ota.schedule(this)
            if (again != null && error !is Rejected) Ota.lookAgain(this, wifi = again == Stage.AVAILABLE)
        }
        return true
    }

    /** Zwraca, na jakim etapie wersja czeka na Wi-Fi albo zgaszony ekran. Null, gdy nie ma na co czekać. */
    private fun announce(ota: Ota): Stage? {
        val s = Updates.state
        val u = s.update ?: return null
        // Ktoś właśnie na to patrzy.
        if (OtaActivity.visible) return null
        val waits = ota.auto && inUse() && ota.attempted != u.asset.code
        when (s.stage) {
            Stage.READY -> {
                // Raz na wersję: nieudanej instalacji nie powtarzamy w kółko, tylko czeka na palec.
                if (ota.auto && !inUse() && ota.attempted != u.asset.code) {
                    ota.attempted = u.asset.code
                    Updates.installHere(ota)
                } else if (ota.announcedReady != u.asset.code) {
                    ota.announcedReady = u.asset.code
                    InstallReceiver.newVersion(this, u.version, ready = true, u.asset.size)
                }
            }
            Stage.AVAILABLE -> if (ota.announced != u.asset.code) {
                ota.announced = u.asset.code
                InstallReceiver.newVersion(this, u.version, ready = false, u.asset.size)
            }
            else -> Unit
        }
        return when (s.stage) {
            Stage.READY -> s.stage.takeIf { waits }
            Stage.AVAILABLE -> s.stage.takeIf { ota.wifiDownload || ota.auto }
            else -> null
        }
    }

    /** O odrzuconym pliku warto wiedzieć, o braku sieci nie. */
    private fun report(ota: Ota, msg: String) {
        if (ota.mayReportError()) InstallReceiver.notify(this, t(R.string.update_stopped), msg, null)
    }

    private fun inUse() = getSystemService(PowerManager::class.java)?.isInteractive != false

    override fun onStopJob(params: JobParameters) = true
}
