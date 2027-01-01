package app.nivert.keyboard

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

// Czysty Kotlin, bez Androida: zaszyfrowana kopia danych użytkownika.

/** Zawartość plików z telefonu, w ich własnym formacie. */
data class BackupData(
    val words: String = "",
    val pairs: String = "",
    val shortcuts: String = "",
    val pins: String = "",
    /** Nauczone pary angielskie. Osobna część na końcu, więc starsze wersje wczytają resztę kopii. */
    val pairsEn: String = "",
    /** Własne poprawki ([Mistakes]), też na końcu. */
    val mistakes: String = "",
    /** Nauka modelu języka ([ModelLesson]), też na końcu. */
    val lesson: String = "",
) {
    /** Ile czego jest: słowa, pary, skróty, przypięte teksty. */
    fun counts() = listOf(
        UserWords.parse(words).size, UserPairs.parse(pairs).size + UserPairs.parse(pairsEn).size,
        Shortcuts.parse(shortcuts).size, Clips().also { it.loadPins(pins) }.pins,
    )

    /**
     * Dokłada dane z kopii, niczego nie kasuje: licznik większy z dwóch (więc wczytanie dwa razy
     * nic nie psuje), a przy tym samym skrócie zostaje fraza z telefonu.
     */
    fun merge(from: BackupData) = BackupData(
        UserWords.parse(words).also { it.merge(UserWords.parse(from.words)) }.serialize(),
        UserPairs.parse(pairs).also { it.merge(UserPairs.parse(from.pairs)) }.serialize(),
        Shortcuts.parse(from.shortcuts).also { s ->
            for ((k, v) in Shortcuts.parse(shortcuts).entries) s.put(k, v)
        }.serialize(),
        Clips().also { it.loadPins(pins); it.loadPins(from.pins) }.serializePins(),
        UserPairs.parse(pairsEn).also { it.merge(UserPairs.parse(from.pairsEn)) }.serialize(),
        Mistakes.parse(mistakes).also { it.merge(Mistakes.parse(from.mistakes)) }.serialize(),
        ModelLesson.longer(lesson, from.lesson),
    )
}

/**
 * Plik kopii: nagłówek jawny (znacznik, liczba powtórzeń, sól, iv), potem dane zaszyfrowane
 * AES-256-GCM. Klucz powstaje z hasła (PBKDF2). GCM pilnuje też, czy nikt pliku nie zmienił.
 */
object Backup {
    class BadFile : Exception()
    class BadPassword : Exception()

    const val MIN_PASSWORD = 8
    const val MAX_FILE = 5 * 1024 * 1024

    private val MAGIC = "NIVERTYPE-KOPIA1".toByteArray()
    /** Kopie z Vertokey, poprzedniej nazwy tej klawiatury. Ten sam format i ta sama długość znacznika. */
    private val OLD_MAGIC = "VERTOKEY-KOPIA-1".toByteArray()
    private const val SALT = 16
    private const val IV = 12
    private const val TAG_BITS = 128
    private const val ITERATIONS = 600_000
    private val HEADER = MAGIC.size + 4 + SALT + IV

    fun encrypt(data: BackupData, password: String, iterations: Int = ITERATIONS): ByteArray = encrypt(data, password, iterations, MAGIC)

    internal fun encryptOld(data: BackupData, password: String, iterations: Int) = encrypt(data, password, iterations, OLD_MAGIC)

    private fun encrypt(data: BackupData, password: String, iterations: Int, magic: ByteArray): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(SALT).also(random::nextBytes)
        val iv = ByteArray(IV).also(random::nextBytes)
        val head = ByteArrayOutputStream()
        DataOutputStream(head).run { write(magic); writeInt(iterations); write(salt); write(iv) }
        val header = head.toByteArray()
        return header + cipher(Cipher.ENCRYPT_MODE, password, salt, iv, iterations, header).doFinal(pack(data))
    }

    /** @throws BadFile to nie jest nasza kopia; @throws BadPassword złe hasło albo zmieniony plik. */
    fun decrypt(file: ByteArray, password: String): BackupData {
        if (!looksLikeBackup(file)) throw BadFile()
        val header = file.copyOf(HEADER)
        val d = DataInputStream(ByteArrayInputStream(header, MAGIC.size, HEADER - MAGIC.size))
        val iterations = d.readInt()
        // Podstawiony plik nie może zawiesić telefonu miliardem powtórzeń.
        if (iterations !in 1..2_000_000) throw BadFile()
        val salt = ByteArray(SALT).also(d::readFully)
        val iv = ByteArray(IV).also(d::readFully)
        val plain = try {
            cipher(Cipher.DECRYPT_MODE, password, salt, iv, iterations, header)
                .doFinal(file, HEADER, file.size - HEADER)
        } catch (e: GeneralSecurityException) {
            throw BadPassword()
        }
        return try { unpack(plain) } catch (e: IOException) { throw BadFile() }
    }

    fun looksLikeBackup(file: ByteArray) =
        file.size >= HEADER + TAG_BITS / 8 && listOf(MAGIC, OLD_MAGIC).any { m -> m.indices.all { file[it] == m[it] } }

    private fun cipher(mode: Int, password: String, salt: ByteArray, iv: ByteArray, iterations: Int, header: ByteArray): Cipher {
        // „ą” z różnych klawiatur bywa zapisane jako jeden albo dwa znaki: ujednolicamy.
        val spec = PBEKeySpec(Normalizer.normalize(password, Normalizer.Form.NFC).toCharArray(), salt, iterations, 256)
        val key = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
            updateAAD(header)
        }
    }

    private fun pack(d: BackupData): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).run {
            for (part in listOf(d.words, d.pairs, d.shortcuts, d.pins, d.pairsEn, d.mistakes, d.lesson)) {
                val b = part.toByteArray()
                writeInt(b.size)
                write(b)
            }
        }
        return out.toByteArray()
    }

    private fun unpack(b: ByteArray): BackupData {
        val d = DataInputStream(ByteArrayInputStream(b))
        fun part(): String {
            val n = d.readInt()
            if (n < 0 || n > d.available()) throw IOException()
            return String(ByteArray(n).also(d::readFully))
        }
        return BackupData(part(), part(), part(), part(), if (d.available() > 0) part() else "", if (d.available() > 0) part() else "", if (d.available() > 0) part() else "")
    }
}
