package app.nivert.keyboard.ota

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONObject
import app.nivert.keyboard.Change
import app.nivert.keyboard.Changes
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Aktualizacje OTA. To jedyny plik w aplikacji, który łączy się z siecią (CI tego pilnuje),
 * i działa wyłącznie w osobnym procesie ":ota". Proces klawiatury nie ma tu wstępu,
 * a ten proces nie widzi tego, co piszesz. Wysyłamy tylko prośbę o najnowsze wydanie, bez konta i bez żadnych danych.
 */
class Ota(private val ctx: Context) {

    private val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var auto: Boolean
        get() = prefs.getBoolean("auto", false)
        set(v) = prefs.edit().putBoolean("auto", v).apply()

    /** Wersja, o której już było powiadomienie: jedno na wersję, nie co 20 minut. */
    var announced: Long
        get() = prefs.getLong("powiadomiono", 0)
        set(v) = prefs.edit().putLong("powiadomiono", v).apply()

    /** Wersja, którą już próbowaliśmy zainstalować w tle: nie pobieramy jej w kółko. */
    var attempted: Long
        get() = prefs.getLong("probowano", 0)
        set(v) = prefs.edit().putLong("probowano", v).apply()

    /** Czy minęła doba od ostatniego powiadomienia o błędzie. Jeśli tak, zapisuje nowe. */
    fun mayReportError(now: Long = System.currentTimeMillis()): Boolean {
        if (now - prefs.getLong("blad", 0) in 0 until 24 * 60 * 60 * 1000L) return false
        prefs.edit().putLong("blad", now).apply()
        return true
    }

    fun installedCode(): Long = ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode

    /** Nowa wersja i lista zmian od zainstalowanej (pusta, gdy wydanie jej nie ma). */
    class Update(val asset: Asset, val changes: List<Change>)

    /** Najnowsza wersja z GitHuba, jeśli jest nowsza od zainstalowanej. */
    fun check(): Update? {
        val c = api("${Release.API}/releases/latest")
        c.setRequestProperty("Accept", "application/vnd.github+json")
        val json = JSONObject(readSmall(c))
        val arr = json.getJSONArray("assets")
        val assets = (0 until arr.length()).mapNotNull {
            val a = arr.getJSONObject(it)
            Release.parse(a.getLong("id"), a.getString("name"), a.getLong("size"))
        }
        val installed = installedCode()
        val a = Release.pick(assets, installed)
        remember(a)
        if (a == null) return null
        // Opis to tylko tekst do pokazania. O instalacji decydują wersja i podpis w verify().
        return Update(a, Changes.between(Changes.parse(json.optString("body")), installed, a.code))
    }

    fun download(a: Asset): File {
        val c = api("${Release.API}/releases/assets/${a.id}")
        c.setRequestProperty("Accept", "application/octet-stream")
        val target = when (val code = c.responseCode) {
            200 -> c
            in 300..399 -> {
                // GitHub przekierowuje na swój serwer plików. Sprawdzamy adres, zanim tam pójdziemy.
                val loc = c.getHeaderField("Location") ?: throw IOException("GitHub nie podał adresu pliku")
                c.disconnect()
                if (!Release.allowedDownload(loc)) throw IOException("Nieznany adres pobierania, przerywam")
                plain(loc).also { if (it.responseCode != 200) throw IOException(describe(it.responseCode)) }
            }
            else -> throw IOException(describe(code))
        }
        val dir = File(ctx.noBackupFilesDir, "ota").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val f = File(dir, a.name)
        target.inputStream.use { input ->
            f.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > Release.MAX_APK_BYTES) throw IOException("Plik za duży, przerywam")
                    out.write(buf, 0, n)
                }
                if (total != a.size) throw IOException("Plik niepełny, spróbuję później")
            }
        }
        target.disconnect()
        return f
    }

    /** Sprawdza pakiet, wersję i podpis. Zwraca opis błędu albo null, gdy wszystko się zgadza. */
    fun verify(f: File, a: Asset): String? {
        val pm = ctx.packageManager
        @Suppress("DEPRECATION")
        val file = pm.getPackageArchiveInfo(f.path, PackageManager.GET_SIGNING_CERTIFICATES)
        @Suppress("DEPRECATION")
        val ours = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        return Release.verify(
            a, ctx.packageName, signers(ours),
            file?.packageName, file?.longVersionCode, file?.let(::signers) ?: emptySet(),
        )
    }

    fun install(f: File, a: Asset) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            f.inputStream().use { input ->
                s.openWrite("nivertype.apk", 0, f.length()).use { out ->
                    input.copyTo(out)
                    s.fsync(out)
                }
            }
            val intent = Intent(ctx, InstallReceiver::class.java)
                .putExtra(InstallReceiver.EXTRA_VERSION, a.code)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(PendingIntent.getBroadcast(ctx, id, intent, flags).intentSender)
        }
        f.delete()
    }

    /** Numer czekającej wersji dla głównego ekranu ustawień (inny proces, więc zwykły plik). */
    private fun remember(a: Asset?) {
        val f = java.io.File(ctx.noBackupFilesDir, WAITING)
        try { if (a == null) f.delete() else f.writeText(a.code.toString()) } catch (e: IOException) { /* tylko dopisek */ }
    }

    /** Pobiera, sprawdza podpis i oddaje do instalacji. Null, gdy [unless] w ostatniej chwili każe poczekać. */
    fun install(a: Asset, unless: () -> Boolean = { false }): Long? {
        val f = download(a)
        if (unless()) { f.delete(); return null }
        verify(f, a)?.let { f.delete(); throw IOException(it) }
        install(f, a)
        return a.code
    }

    // ---------- Sieć: tylko HTTPS i tylko dozwolone adresy ----------

    private fun api(url: String): HttpURLConnection {
        if (!Release.allowedApi(url)) throw IOException("Niedozwolony adres")
        return plain(url).apply {
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }
    }

    private fun plain(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        instanceFollowRedirects = false
        connectTimeout = TIMEOUT
        readTimeout = TIMEOUT
        useCaches = false
        setRequestProperty("User-Agent", "Nivertype")
    }

    private fun readSmall(c: HttpURLConnection): String {
        val code = c.responseCode
        if (code != 200) throw IOException(describe(code))
        val bytes = c.inputStream.use { it.readNBytesCompat(2 * 1024 * 1024) }
        c.disconnect()
        return String(bytes, Charsets.UTF_8)
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > max) throw IOException("Odpowiedź za duża")
        }
        return out.toByteArray()
    }

    private fun describe(code: Int) = when (code) {
        // Bez konta GitHub liczy zapytania na sieć, a z jednej potrafi korzystać wielu ludzi.
        403, 429 -> "GitHub ma teraz za dużo zapytań z tej sieci, spróbuj za godzinę"
        404 -> "Nie ma jeszcze żadnego wydania"
        else -> "Błąd GitHuba: $code"
    }

    companion object {
        const val PREFS = "ota"
        private const val TIMEOUT = 20_000
        private const val JOB_ID = 7001
        private const val WAITING = "nowa_wersja.txt"

        /** Czy ostatnie sprawdzenie znalazło wersję nowszą niż zainstalowana. Bez sieci. */
        fun waiting(ctx: Context): Boolean {
            val code = try {
                java.io.File(ctx.noBackupFilesDir, WAITING).readText().trim().toLongOrNull() ?: 0
            } catch (e: IOException) { 0 }
            return code > ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode
        }

        const val PERIOD = 20 * 60 * 1000L

        private fun signers(p: PackageInfo): Set<String> {
            val info = p.signingInfo ?: return emptySet()
            val sigs = if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
            val md = MessageDigest.getInstance("SHA-256")
            return sigs.orEmpty().map { s -> md.digest(s.toByteArray()).joinToString("") { "%02X".format(it) } }.toSet()
        }

        /**
         * Sprawdzanie co 20 minut (uśpiony telefon Android budzi rzadziej). Kiedy wolno
         * instalować, żeby nie zamknąć klawiatury w trakcie pisania, pilnuje [OtaJob].
         */
        fun schedule(ctx: Context, on: Boolean) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            if (!on) {
                js.cancel(JOB_ID)
                return
            }
            // Zadanie ze starej wersji (co 6 h) zastępujemy.
            if (js.getPendingJob(JOB_ID)?.let { it.intervalMillis == PERIOD && !it.isRequireDeviceIdle } == true) return
            js.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(ctx, OtaJob::class.java))
                    .setPeriodic(PERIOD)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build(),
            )
        }
    }
}
