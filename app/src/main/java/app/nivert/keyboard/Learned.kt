package app.nivert.keyboard

/**
 * Słowo albo para usunięte w ustawieniach. Działająca klawiatura trzyma swoje słowa w pamięci
 * i bez tej wiadomości zapisałaby je z powrotem.
 */
object Learned {
    var onForgetWord: ((String) -> Unit)? = null
    var onForgetFix: ((String, String) -> Unit)? = null
    var onForgetPair: ((Lang, String, String) -> Unit)? = null
}
