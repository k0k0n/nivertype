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
import app.nivert.keyboard.Change
import app.nivert.keyboard.Changes
import app.nivert.keyboard.R
import app.nivert.keyboard.t
import app.nivert.keyboard.uiLanguage
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Plik albo adres nie przeszedł sprawdzenia bezpieczeństwa. O tym warto powiedzieć, o braku sieci nie. */
class Rejected(message: String) : IOException(message)

/**
 * Aktualizacje OTA. To jedyny plik w aplikacji, który łączy się z siecią (CI tego pilnuje),
 * i działa wyłącznie w osobnym procesie ":ota". Proces klawiatury nie ma tu wstępu,
 * a ten proces nie widzi tego, co piszesz. Wysyłamy tylko prośbę o najnowsze wydanie, bez konta i bez żadnych danych.
 */
class Ota(
    private val ctx: Context,
    private val connect: (String) -> HttpURLConnection = { URL(it).openConnection() as HttpURLConnection },
) {

    private val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Instalacja bez pytania, gdy telefon leży ze zgaszonym ekranem. */
    var auto: Boolean
        get() = prefs.getBoolean("auto", false)
        set(v) = prefs.edit().putBoolean("auto", v).apply()

    /** Czy pobierać w tle przez sieć bez limitu. */
    var wifiDownload: Boolean
        get() = prefs.getBoolean("pobieraj", true)
        set(v) = prefs.edit().putBoolean("pobieraj", v).apply()

    /** Wersja, o której już było powiadomienie: jedno na wersję, a nie przy każdym sprawdzeniu. */
    var announced: Long
        get() = prefs.getLong("powiadomiono", 0)
        set(v) = prefs.edit().putLong("powiadomiono", v).apply()

    /** To samo, gdy plik czeka już pobrany. */
    var announcedReady: Long
        get() = prefs.getLong("powiadomiono_pobrana", 0)
        set(v) = prefs.edit().putLong("powiadomiono_pobrana", v).apply()

    /** Okno proponuje powiadomienia raz. Później zostaje wiersz na ekranie aktualizacji. */
    var notifyOffered: Boolean
        get() = prefs.getBoolean("proponowano", false)
        set(v) = prefs.edit().putBoolean("proponowano", v).apply()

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
    class Update(val asset: Asset, val changes: List<Change>) {
        val version get() = changes.firstOrNull { it.code == asset.code }?.version ?: t(R.string.no, asset.code)
    }

    /** Najnowsza wersja z GitHuba, jeśli jest nowsza od zainstalowanej. */
    fun check(): Update? {
        val c = api("${Release.API}/releases/latest")
        try {
            c.setRequestProperty("Accept", "application/vnd.github+json")
            // Bez zmian od ostatniego razu GitHub odpowiada samym 304 i nie wysyła wszystkiego jeszcze raz.
            val old = saved()
            if (old != null) c.setRequestProperty("If-None-Match", old.first)
            if (old != null && c.responseCode == HttpURLConnection.HTTP_NOT_MODIFIED) return read(old.second)
            val text = readSmall(c)
            // Przed rozłączeniem: potem nagłówków może już nie być.
            val tag = c.getHeaderField("ETag")
            val u = read(text)
            save(tag, text)
            return u
        } finally {
            c.disconnect()
        }
    }

    /** To samo z ostatniej odpowiedzi GitHuba, bez sieci. */
    fun known(): Update? = saved()?.let { read(it.second) }

    private val answer get() = File(ctx.noBackupFilesDir, ANSWER)

    /** Znacznik i treść w jednym pliku, żeby zawsze do siebie pasowały. Uszkodzonej odpowiedzi nie używamy. */
    private fun saved(): Pair<String, String>? = try {
        val (tag, text) = answer.readText().split('\n', limit = 2)
        JSONObject(text).getJSONArray("assets")
        tag to text
    } catch (e: Exception) { null }

    private fun save(tag: String?, text: String) {
        try {
            if (tag.isNullOrEmpty()) { answer.delete(); return }
            val part = File(answer.path + ".part")
            part.writeText("$tag\n$text")
            part.renameTo(answer)
        } catch (e: IOException) { /* następnym razem zapytamy o całość */ }
    }

    private fun read(text: String): Update? {
        val json = JSONObject(text)
        val arr = json.getJSONArray("assets")
        val assets = (0 until arr.length()).mapNotNull {
            val a = arr.getJSONObject(it)
            Release.parse(a.getLong("id"), a.getString("name"), a.getLong("size"), json.optString("tag_name"))
        }
        val installed = installedCode()
        val a = Release.pick(assets, installed)
        remember(a)
        if (a == null) {
            // Po udanej aktualizacji pobrany plik jest już tylko śmieciem.
            folder().listFiles()?.forEach { it.delete() }
            return null
        }
        // Opis to tylko tekst do pokazania. O instalacji decydują wersja i podpis w verify().
        return Update(a, Changes.between(Changes.parse(json.optString("body"), english = uiLanguage == "en"), installed, a.code))
    }

    private fun folder() = File(ctx.noBackupFilesDir, "ota")

    /** Pobrany wcześniej plik tej wersji. Podpis i tak sprawdzamy jeszcze raz przed instalacją. */
    fun downloaded(a: Asset): File? = File(folder(), a.name).takeIf { it.length() == a.size }

    /** [onPart] dostaje postęp od 0 do 1 i może przerwać pobieranie wyjątkiem. */
    fun download(a: Asset, onPart: (Float) -> Unit = {}): File {
        val dir = folder()
        // Pod właściwą nazwą plik pojawia się dopiero cały.
        val f = File(dir, a.name)
        val part = File(dir, "${a.name}.part")
        var c = api("${Release.API}/releases/assets/${a.id}")
        try {
            c.setRequestProperty("Accept", "application/octet-stream")
            var code = c.responseCode
            var hops = 0
            while (code in 300..399 && hops++ < MAX_HOPS) {
                // GitHub przekierowuje na swój serwer plików. Sprawdzamy każdy adres, zanim tam pójdziemy.
                val next = c.getHeaderField("Location") ?: throw IOException(t(R.string.github_didnt_return_the_file))
                val loc = URL(c.url, next).toString()
                if (!Release.allowedDownload(loc)) throw Rejected(t(R.string.unknown_download_address_stopping))
                c.disconnect()
                c = plain(loc)
                code = c.responseCode
            }
            if (code != 200) throw IOException(describe(code))
            dir.mkdirs()
            dir.listFiles()?.forEach { it.delete() }
            c.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > Release.MAX_APK_BYTES) throw IOException(t(R.string.file_too_big_stopping))
                        out.write(buf, 0, n)
                        onPart((total.toFloat() / a.size).coerceAtMost(1f))
                    }
                    if (total != a.size) throw IOException(t(R.string.incomplete_file_will_try_later))
                }
            }
        } finally {
            c.disconnect()
        }
        if (!part.renameTo(f)) throw IOException(t(R.string.couldnt_save_the_file))
        return f
    }

    /** Sprawdza pakiet, wersję i podpis. Zwraca opis błędu albo null, gdy wszystko się zgadza. */
    fun verify(f: File, a: Asset): String? {
        val pm = ctx.packageManager
        @Suppress("DEPRECATION")
        val file = pm.getPackageArchiveInfo(f.path, SIGNATURES)
        @Suppress("DEPRECATION")
        val ours = pm.getPackageInfo(ctx.packageName, SIGNATURES)
        return Release.verify(
            a, ctx.packageName, signers(ours),
            file?.packageName, file?.longVersionCode, file?.let(::signers) ?: emptySet(),
        )
    }

    private fun commit(f: File, a: Asset) {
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
    }

    /** Numer czekającej wersji dla głównego ekranu ustawień (inny proces, więc zwykły plik). */
    private fun remember(a: Asset?) {
        val f = java.io.File(ctx.noBackupFilesDir, WAITING)
        try { if (a == null) f.delete() else f.writeText(a.code.toString()) } catch (e: IOException) { /* tylko dopisek */ }
    }

    /** Pobrany plik, na pewno nasz. Zły od razu usuwa. */
    fun checked(a: Asset): File {
        val f = downloaded(a) ?: throw IOException(t(R.string.the_downloaded_file_is_gone))
        verify(f, a)?.let { f.delete(); throw Rejected(it) }
        return f
    }

    /** Oddaje pobrany plik systemowi. Zostaje na dysku, dopóki nowa wersja nie ruszy. */
    fun install(a: Asset) = commit(checked(a), a)

    // ---------- Sieć: tylko HTTPS i tylko dozwolone adresy ----------

    private fun api(url: String): HttpURLConnection {
        if (!Release.allowedApi(url)) throw IOException(t(R.string.address_not_allowed))
        return plain(url).apply {
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }
    }

    private fun plain(url: String) = connect(url).apply {
        instanceFollowRedirects = false
        connectTimeout = TIMEOUT
        readTimeout = TIMEOUT
        useCaches = false
        setRequestProperty("User-Agent", "Nivertype")
    }

    /** Rozłącza ten, kto otworzył [c]. */
    private fun readSmall(c: HttpURLConnection): String {
        val code = c.responseCode
        if (code != 200) throw IOException(describe(code))
        return String(c.inputStream.use { it.readNBytesCompat(2 * 1024 * 1024) }, Charsets.UTF_8)
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > max) throw IOException(t(R.string.response_too_big))
        }
        return out.toByteArray()
    }

    private fun describe(code: Int) = when (code) {
        // Bez konta GitHub liczy zapytania na sieć, a z jednej potrafi korzystać wielu ludzi.
        403, 429 -> t(R.string.github_has_too_many_requests)
        404 -> t(R.string.theres_no_release_yet)
        else -> t(R.string.github_error, code)
    }

    companion object {
        const val PREFS = "ota"
        private const val TIMEOUT = 20_000
        private const val MAX_HOPS = 5
        private const val JOB_ID = 7001
        private const val WAITING = "nowa_wersja.txt"
        private const val ANSWER = "ostatnie_wydanie.txt"

        /** Osobne zadanie dla znalezionej już wersji. Nie pyta GitHuba. */
        const val FOUND_JOB = 7002
        private const val LOOK_AGAIN = 15 * 60 * 1000L
        private const val RETRY = 30 * 60 * 1000L

        /** Czy ostatnie sprawdzenie znalazło wersję nowszą niż zainstalowana. Bez sieci. */
        fun waiting(ctx: Context): Boolean {
            val code = try {
                java.io.File(ctx.noBackupFilesDir, WAITING).readText().trim().toLongOrNull() ?: 0
            } catch (e: IOException) { 0 }
            return code > ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode
        }

        /** W jednej sieci może być wiele telefonów, a GitHub liczy im zapytania wspólnie. */
        const val PERIOD = 6 * 60 * 60 * 1000L
        const val PROJECT = "https://github.com/${Release.OWNER}/${Release.REPO}"
        private const val OFF = "bez_sprawdzania"

        // Zwykły plik, bo pytają o to dwa procesy, a ustawienia każdy z nich pamięta po swojemu.
        /** Czy sprawdzać w tle. Domyślnie tak. */
        fun checksAlone(ctx: Context) = !File(ctx.noBackupFilesDir, OFF).exists()

        fun setChecksAlone(ctx: Context, on: Boolean) {
            val f = File(ctx.noBackupFilesDir, OFF)
            if (on) f.delete() else f.writeText("")
            schedule(ctx)
        }

        /**
         * Android 10 czyta podpis z pliku tylko przy starej fladze. Z samą nową oddawał go pustego
         * i klawiatura odrzucała tam każdą aktualizację.
         */
        @Suppress("DEPRECATION")
        private const val SIGNATURES = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES

        private fun signers(p: PackageInfo): Set<String> {
            val info = p.signingInfo ?: return emptySet()
            val sigs = if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
            val md = MessageDigest.getInstance("SHA-256")
            return sigs.orEmpty().map { s -> md.digest(s.toByteArray()).joinToString("") { "%02X".format(it) } }.toSet()
        }

        /** Znaleziona wersja czeka na Wi-Fi ([wifi]) albo na zgaszony ekran. */
        fun lookAgain(ctx: Context, wifi: Boolean) {
            if (!checksAlone(ctx)) return
            val job = JobInfo.Builder(FOUND_JOB, ComponentName(ctx, OtaJob::class.java))
            if (wifi) job.setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
            job.setMinimumLatency(LOOK_AGAIN)
            ctx.getSystemService(JobScheduler::class.java)?.schedule(job.build())
        }

        /** Ustawia sprawdzanie co 6 godzin (uśpiony telefon Android budzi rzadziej) albo je wyłącza. Bez sieci. */
        fun schedule(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            if (!checksAlone(ctx)) {
                js.cancel(JOB_ID)
                js.cancel(FOUND_JOB)
                return
            }
            // Zadanie ze starej wersji (np. co 15 minut) zastępujemy.
            if (js.getPendingJob(JOB_ID)?.let { it.intervalMillis == PERIOD && !it.isRequireDeviceIdle } == true) return
            js.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(ctx, OtaJob::class.java))
                    .setPeriodic(PERIOD)
                    // Nieudane sprawdzenie, np. bez sieci, nie czeka na następne pełnych 6 godzin.
                    .setBackoffCriteria(RETRY, JobInfo.BACKOFF_POLICY_LINEAR)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build(),
            )
        }
    }
}
