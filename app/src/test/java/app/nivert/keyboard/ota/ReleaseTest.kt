package app.nivert.keyboard.ota

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Teksty są w zasobach, więc test potrzebuje Androida. */
@RunWith(RobolectricTestRunner::class)
class ReleaseTest {

    @Test
    fun tylkoApiNaszegoRepo() {
        assertTrue(Release.allowedApi("https://api.github.com/repos/k0k0n/nivertype/releases/latest"))
        assertFalse(Release.allowedApi("http://api.github.com/repos/k0k0n/nivertype/releases/latest"))
        assertFalse(Release.allowedApi("https://api.github.com/repos/obcy/nivertype/releases/latest"))
        assertFalse(Release.allowedApi("https://api.github.com.zly.pl/repos/k0k0n/nivertype/x"))
        assertFalse(Release.allowedApi("https://user@api.github.com/repos/k0k0n/nivertype/x"))
        assertFalse(Release.allowedApi("https://api.github.com:8443/repos/k0k0n/nivertype/x"))
    }

    @Test
    fun pobieranieTylkoZSerwerowGithuba() {
        assertTrue(Release.allowedDownload("https://objects.githubusercontent.com/github-production-release-asset/1?x=y"))
        assertTrue(Release.allowedDownload("https://release-assets.githubusercontent.com/a/b"))
        assertFalse(Release.allowedDownload("http://objects.githubusercontent.com/a"))
        assertFalse(Release.allowedDownload("https://objects.githubusercontent.com.zly.pl/a"))
        assertFalse(Release.allowedDownload("https://zly.pl/objects.githubusercontent.com"))
        assertFalse(Release.allowedDownload("https://raw.githubusercontent.com/a"))
        assertFalse(Release.allowedDownload("nie url"))
    }

    @Test
    fun rozpoznajePlikiKlawiatury() {
        assertEquals(Asset(1, "nivertype-12.apk", 12, 100), Release.parse(1, "nivertype-12.apk", 100))
        assertNull(Release.parse(2, "nivertype.apk", 100))
        assertNull(Release.parse(3, "aktualizator-3.apk", 100))
        assertNull(Release.parse(4, "nivertype-12.apk.sig", 100))
        assertNull(Release.parse(5, "nivertype-12.apk", 0))
        assertNull(Release.parse(6, "nivertype-12.apk", Release.MAX_APK_BYTES + 1))
    }

    @Test
    fun tylkoNowszaWersja() {
        val a = Asset(1, "nivertype-7.apk", 7, 1)
        val b = Asset(2, "nivertype-9.apk", 9, 1)
        assertEquals(b, Release.pick(listOf(a, b), 7))
        assertNull(Release.pick(listOf(a, b), 9))
        assertNull(Release.pick(listOf(a), 10))
        assertNull(Release.pick(emptyList(), 0))
    }

    @Test
    fun weryfikacjaPobranegoPliku() {
        val a = Asset(1, "nivertype-7.apk", 7, 1)
        val pkg = "app.nivert.keyboard"
        val ours = setOf("AB12")
        assertNull(Release.verify(a, pkg, ours, pkg, 7, setOf("AB12")))
        assertEquals("Plik nie jest tą klawiaturą", Release.verify(a, pkg, ours, "pl.zly", 7, ours))
        assertEquals("Wersja w pliku nie zgadza się z wydaniem", Release.verify(a, pkg, ours, pkg, 8, ours))
        assertTrue(Release.verify(a, pkg, ours, pkg, 7, setOf("FF00"))!!.startsWith("Podpis"))
        assertTrue(Release.verify(a, pkg, ours, pkg, 7, emptySet())!!.startsWith("Podpis"))
        assertTrue(Release.verify(a, pkg, emptySet(), pkg, 7, emptySet())!!.startsWith("Podpis"))
        assertTrue(Release.verify(a, pkg, ours, null, null, emptySet()) != null)
    }

    /** Wydanie ma tę samą paczkę także pod stałą nazwą, dla strony. Aktualizator jej nie bierze. */
    @Test fun theCopyForTheWebsiteIsNotAnUpdate() {
        assertNull(Release.parse(1, "Nivertype.apk", 1_000))
        assertNull(Release.parse(1, "nivertype.apk", 1_000))
    }

}
