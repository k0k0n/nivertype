package app.nivert.keyboard.ota

import app.nivert.keyboard.R
import app.nivert.keyboard.t
import java.net.URI

// Czysty Kotlin, bez Androida: reguły bezpieczeństwa aktualizacji, testowane na JVM.

/** Plik APK z wydania na GitHubie. [name] to nazwa na telefonie, zawsze z numerem wersji: nivertype-12.apk. */
data class Asset(val id: Long, val name: String, val code: Long, val size: Long)

object Release {
    const val OWNER = "k0k0n"
    const val REPO = "nivertype"
    const val API = "https://api.github.com/repos/$OWNER/$REPO"

    /** Większego pliku nie pobieramy: klawiatura waży kilka MB. */
    const val MAX_APK_BYTES = 50L * 1024 * 1024

    /** Plik ma stałą nazwę, a numer wersji jest w tagu: v1.2.16-b81. Klawiatury do 1.2.15 znają tylko nivertype-80.apk. */
    private const val APK = "Nivertype.apk"
    private val tagName = Regex("""^v\d[\d.]{0,14}-b(\d{1,9})$""")
    private val apkName = Regex("""^nivertype-(\d{1,9})\.apk$""")

    // Rozmawiamy tylko z API GitHuba, a pliki bierzemy tylko z jego serwerów plików.
    private val apiHosts = setOf("api.github.com")
    private val downloadHosts = setOf(
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com",
    )

    fun allowedApi(url: String) = isHttps(url, apiHosts) && url.startsWith("$API/")

    fun allowedDownload(url: String) = isHttps(url, downloadHosts)

    private fun isHttps(url: String, hosts: Set<String>): Boolean {
        val u = try { URI(url) } catch (e: Exception) { return false }
        return u.scheme == "https" &&
            u.rawUserInfo == null &&
            (u.port == -1 || u.port == 443) &&
            u.host?.lowercase() in hosts
    }

    fun parse(id: Long, name: String, size: Long, tag: String = ""): Asset? {
        val m = (if (name == APK) tagName.matchEntire(tag) else apkName.matchEntire(name)) ?: return null
        if (size <= 0 || size > MAX_APK_BYTES) return null
        val code = m.groupValues[1].toLong()
        return Asset(id, "nivertype-$code.apk", code, size)
    }

    /** Najnowsza wersja, tylko jeśli jest nowsza niż zainstalowana (bez cofania wersji). */
    fun pick(assets: List<Asset>, installed: Long): Asset? =
        assets.maxByOrNull { it.code }?.takeIf { it.code > installed }

    /**
     * Pobrany plik musi być tą samą aplikacją, w tej wersji, co obiecana,
     * i podpisaną dokładnie tym samym kluczem co zainstalowana.
     */
    fun verify(
        expected: Asset, ourPackage: String, ourSigners: Set<String>,
        filePackage: String?, fileCode: Long?, fileSigners: Set<String>,
    ): String? = when {
        filePackage != ourPackage -> t(R.string.the_file_isnt_this_keyboard)
        fileCode != expected.code -> t(R.string.the_version_in_the_file)
        ourSigners.isEmpty() || fileSigners != ourSigners -> t(R.string.the_files_signature_doesnt_match)
        else -> null
    }
}
