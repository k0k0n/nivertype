package app.nivert.keyboard.ekran

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.pm.ProviderInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.PersistableBundle
import android.provider.DocumentsContract
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import app.nivert.keyboard.ClipProvider
import app.nivert.keyboard.Clips
import app.nivert.keyboard.KeyboardService
import app.nivert.keyboard.KeyboardView
import app.nivert.keyboard.Settings
import app.nivert.keyboard.SetupActivity
import app.nivert.keyboard.Tool

/** Schowek: teksty, obrazy, przypinanie i zrzuty ekranu. */
@RunWith(RobolectricTestRunner::class)
class ClipboardTest : ServiceCase() {
    @Test
    fun schowek() {
        cm.setPrimaryClip(ClipData.newPlainText("", "skopiowane"))
        val tajne = ClipData.newPlainText("", "haslo")
        tajne.description.extras =
            PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        s.ustaw("lastClipTime", -5L)
        cm.setPrimaryClip(tajne)
        assertFalse(clips().any { it.text == "haslo" })
        s.ustaw("lastClipTime", -5L)
        cm.setPrimaryClip(ClipData.newPlainText("", "drugie"))
        val id = clips().first().id
        field(zwykle, text = "a ")
        s.onTool(Tool.CLIPBOARD)
        s.onClip(id)
        assertEquals("a drugie", t())
        s.onClipClear()
        assertTrue(clips().isEmpty())
    }

    @Test
    fun wygasa() {
        s.ustaw("lastClipTime", -5L)
        cm.setPrimaryClip(ClipData.newPlainText("", "stare"))
        assertEquals(1, clips().size)
        val c = s.pole("clips") as Clips
        c.expire(System.currentTimeMillis() + 3600_001)
        assertEquals(0, c.items.size)
        s.ustaw("lastClipTime", -5L)
        cm.setPrimaryClip(ClipData.newPlainText("", "x"))
        ustawienie(Settings.CLIPBOARD, false)
        assertTrue(clips().isEmpty())
        assertFalse(Tool.CLIPBOARD in (view.pole("tools") as List<*>))
    }

    @Test
    fun przypiete() {
        val plik = File(app.noBackupFilesDir, "przypiete.txt")
        s.ustaw("lastClipTime", -5L)
        cm.setPrimaryClip(ClipData.newPlainText("", "Długa 5\nKraków"))
        assertFalse(plik.exists())
        s.onClipPin(clips().first().id)
        czekajAz("zapis") { plik.exists() }
        assertEquals("Długa 5\\nKraków", plik.readText())
        s.onClipClear()
        assertEquals(1, clips().size)
        chwila()
        val nowa = Robolectric.buildService(KeyboardService::class.java).create()
        // Plik czyta się w tle.
        czekajAz("przypięte z pliku") { (nowa.get().pole("clips") as Clips).items.isNotEmpty() }
        assertEquals("Długa 5\nKraków", (nowa.get().pole("clips") as Clips).items.single().text)
        ustawienie(Settings.CLIPBOARD, false)
        assertEquals(1, clips().size)
        s.onClipPin(clips().first().id)
        assertFalse(plik.exists())
        s.onClipPin(clips().first().id)
        czekajAz("ponowny zapis") { plik.exists() }
        Settings.prefs(app).edit().putLong(Settings.CLEAR_PINS, 5).commit()
        ShadowLooper.idleMainLooper()
        chwila()
        assertFalse("zlecony wcześniej zapis nie wraca", plik.exists())
        assertTrue(clips().none { it.pinned })
    }

    private fun obrazek(fmt: Bitmap.CompressFormat) =
        ByteArrayOutputStream()
            .also { Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).compress(fmt, 90, it) }
            .toByteArray()

    private fun daj(uri: String, opis: String, dane: () -> InputStream): Uri {
        val u = Uri.parse(uri)
        Shadows.shadowOf(app.contentResolver).registerInputStreamSupplier(u) { dane() }
        s.ustaw("lastClipTime", -5L)
        app.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData(ClipDescription("", arrayOf(opis)), ClipData.Item(u)))
        chwila()
        return u
    }

    @Test
    fun obraz() {
        val b = Bitmap.createBitmap(900, 2000, Bitmap.Config.ARGB_8888)
        val o = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.PNG, 90, o)
        val uri = Uri.parse("content://obce/zrzut")
        Shadows.shadowOf(app.contentResolver).registerInputStreamSupplier(uri) {
            o.toByteArray().inputStream()
        }
        s.ustaw("lastClipTime", -5L)
        cm.setPrimaryClip(ClipData(ClipDescription("", arrayOf("image/png")), ClipData.Item(uri)))
        czekajAz("obraz w schowku") { clips().any { it.image != null } }
        val c = clips().single { it.image != null }
        assertTrue(c.image!!.isFile)
        field(zwykle)
        s.onClip(c.id)
        assertNull(sent)
        assertEquals("", t())
        field(zwykle, arrayOf("image/*"))
        s.onClip(c.id)
        assertEquals(
            "content://app.nivert.keyboard.schowek/${c.image!!.name}",
            sent!!.contentUri.toString(),
        )
        val p =
            ClipProvider().apply {
                attachInfo(
                    app,
                    ProviderInfo().apply {
                        authority = "app.nivert.keyboard.schowek"
                        grantUriPermissions = true
                    },
                )
            }
        assertTrue(p.openFile(sent!!.contentUri, "r").statSize > 0)
        assertEquals("image/png", p.getType(sent!!.contentUri))
        for (zle in
            listOf(
                "content://app.nivert.keyboard.schowek/..%2F..%2Fa.png",
                "content://app.nivert.keyboard.schowek/x/1.png",
            )) try {
            p.openFile(Uri.parse(zle), "r")
            fail()
        } catch (e: FileNotFoundException) {}
        s.onClipDelete(c.id)
        assertFalse(c.image!!.exists())
    }

    @Test
    fun obrazOgolnyOpis() {
        val j = obrazek(Bitmap.CompressFormat.JPEG)
        daj("content://obce/a", "image/*") { j.inputStream() }
        val c = clips().single()
        assertTrue(c.image!!.isFile)
        // Pole przyjmuje tylko drugi format: klawiatura przerabia.
        val inny = if (c.mime == "image/png") "image/jpeg" else "image/png"
        field(zwykle, arrayOf(inny))
        s.onClip(c.id)
        czekajAz("przerobiony obraz") { sent != null }
        assertEquals(inny, sent!!.description.getMimeType(0))
        val f2 = File(c.image!!.parentFile, sent!!.contentUri.lastPathSegment!!)
        assertTrue(f2.isFile)
        s.onClipDelete(c.id)
        assertFalse(f2.exists())
        assertTrue(c.image!!.parentFile!!.list()!!.isEmpty())
    }

    @Test
    fun obrazIkonaWklej() {
        val j = obrazek(Bitmap.CompressFormat.PNG)
        daj("content://obce/b", "image/png") { j.inputStream() }
        field(zwykle, arrayOf("image/png"))
        s.onTool(Tool.PASTE)
        assertNotNull(sent)
    }

    @Test
    fun obrazZwykleWklejenie() {
        val j = obrazek(Bitmap.CompressFormat.PNG)
        daj("content://obce/c", "image/png") { j.inputStream() }
        val c = clips().single()
        ms(3000)
        cm.setPrimaryClip(ClipData.newPlainText("", "nowszy"))
        field(zwykle)
        s.onClip(c.id)
        ms(300)
        assertNull(sent)
        assertEquals("app.nivert.keyboard.schowek", cm.primaryClip!!.getItemAt(0).uri.authority)
        assertEquals("", t())
        assertEquals("Nie ma obrazu? Ta aplikacja go nie przyjmuje", note())
        chwila()
        assertEquals(1, clips().count { it.image != null })
    }

    @Test
    fun obrazBezDostepu() {
        daj("content://obce/d", "image/png") { throw SecurityException("x") }
        assertTrue(clips().isEmpty())
        field(zwykle)
        s.onTool(Tool.CLIPBOARD)
        assertNotNull(note())
    }

    private val folder = "primary:Pictures/Screenshots"

    /** Zrzut w folderze [dir], zrobiony [temu] milisekund temu. */
    private fun plik(dir: String, nazwa: String, temu: Long) =
        listOf<Any>("$dir/$nazwa", nazwa, "image/png", System.currentTimeMillis() - temu, 1000L)

    private fun drzewo(dir: String): Uri =
        DocumentsContract.buildTreeDocumentUri(FakeFolder.AUTHORITY, dir)

    private fun obrazyZrzutow(drzewo: Uri, vararg id: String) {
        val png = obrazek(Bitmap.CompressFormat.PNG)
        for (x in id) Shadows.shadowOf(app.contentResolver).registerInputStreamSupplier(
            DocumentsContract.buildDocumentUriUsingTree(drzewo, x)
        ) {
            png.inputStream()
        }
    }

    @Before
    fun udawanyFolder() {
        FakeFolder.czysty()
        Robolectric.buildContentProvider(FakeFolder::class.java).create(FakeFolder.AUTHORITY)
    }

    @Test
    fun zrzuty() {
        obrazyZrzutow(drzewo(folder), "$folder/a.png", "$folder/b.png", "$folder/stary.png")
        val stare = listOf(plik(folder, "a.png", 60_000), plik(folder, "stary.png", 5_000_000))
        FakeFolder.pliki = mapOf(folder to stare)
        field(zwykle)
        chwila()
        assertTrue(clips().isEmpty())
        assertEquals("bez zgody nie zagląda", 0, FakeFolder.pytan)
        ustawienie(Settings.SHOTS, drzewo(folder).toString())
        field(zwykle)
        czekajAz("zrzut w schowku") { clips().size == 1 }
        assertEquals(1, FakeFolder.pytan)
        field(zwykle)
        chwila()
        assertEquals(1, clips().size)
        assertEquals("folder bez zmian", 1, FakeFolder.pytan)
        FakeFolder.pliki = mapOf(folder to stare + listOf(plik(folder, "b.png", 1000)))
        s.onTool(Tool.CLIPBOARD)
        czekajAz("nowy zrzut") { clips().size == 2 }
        assertTrue(clips()[0].time > clips()[1].time)
        s.onClipDelete(clips()[0].id)
        s.onTool(Tool.CLIPBOARD)
        chwila()
        assertEquals("usunięty nie wraca", 1, clips().size)
        FakeFolder.zakaz = true
        s.onTool(Tool.CLIPBOARD)
        czekajAz("powód") { note() != null }
        assertEquals("Brak dostępu do folderu ze zrzutami, wskaż go w ustawieniach", note())
    }

    private fun karty() = (view.pole("clips") as List<*>).map { it as KeyboardView.ClipCard }

    @Test
    fun kartaZrzutow() {
        field(zwykle)
        s.onTool(Tool.CLIPBOARD)
        ms(1000)
        assertTrue(karty().single().action)
        view.uloz()
        view.zapisz("schowek_karta_zrzutow")
        s.onClip(karty()[0].id)
        val i = Shadows.shadowOf(app).nextStartedActivity
        assertTrue(i.getBooleanExtra(SetupActivity.EXTRA_SHOTS, false))
        assertEquals(SetupActivity::class.java.name, i.component!!.className)
        assertNotNull(i.action)
        s.onClipClear()
        ms(1000)
        assertEquals(1, karty().size)
        s.onClipDelete(karty()[0].id)
        ms(1000)
        assertTrue(karty().isEmpty())
        ustawienie(Settings.SHOTS_HINT, true)
        ms(1000)
        assertEquals(1, karty().size)
        ustawienie(Settings.SHOTS, "content://x/tree/y")
        ms(1000)
        assertTrue(karty().isEmpty())
    }

    /** Wskazany folder wyżej: zrzuty z podfolderu też wchodzą, a w złym folderze jest napis. */
    @Test
    fun zrzutyWyzej() {
        val dir = "vnd.android.document/directory"
        FakeFolder.pliki =
            mapOf(
                "primary:DCIM" to
                    listOf(
                        listOf("primary:DCIM/Camera", "Camera", dir, 0L, 0L),
                        listOf("primary:DCIM/Screenshots", "Screenshots", dir, 0L, 0L),
                    ),
                "primary:DCIM/Camera" to listOf(plik("primary:DCIM/Camera", "zdjecie.png", 1000)),
                "primary:DCIM/Screenshots" to
                    listOf(plik("primary:DCIM/Screenshots", "z.png", 1000)),
            )
        obrazyZrzutow(drzewo("primary:DCIM"), "primary:DCIM/Screenshots/z.png")
        ustawienie(Settings.SHOTS, drzewo("primary:DCIM").toString())
        field(zwykle)
        czekajAz("zrzut z podfolderu") { clips().size == 1 }
        s.onTool(Tool.CLIPBOARD)
        chwila()
        assertEquals("zdjęcie z aparatu nie wchodzi", 1, clips().size)
        assertNull(note())
        ustawienie(Settings.SHOTS, drzewo("primary:Music").toString())
        field(zwykle)
        s.onTool(Tool.CLIPBOARD)
        czekajAz("napis") { note() != null }
        assertEquals("W wybranym folderze nie ma zrzutów, zmień go w ustawieniach", note())
    }
}
