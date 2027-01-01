package app.nivert.keyboard

// Czysty Kotlin: czym różni się pisanie w poszczególnych językach. Teksty aplikacji to osobna sprawa (App.kt).

/** Język pisania. [title]: jego własna nazwa, taka sama w każdym języku aplikacji. */
enum class Lang(
    val code: String, val title: String,
    val words: String, val next: String, val context: String,
    /** Nauczone pary osobno: „to” i „i” są w obu językach, ale idą po nich inne słowa. */
    val learnedPairs: String,
    /** Wzorce zdań ([SentenceShape]), jeśli są. */
    val shape: String? = null,
    /** Model języka ([WordModel]), jeśli jest. */
    val model: String? = null,
    /** Czego model nauczył się w telefonie ([ModelLesson]). */
    val lesson: String? = null,
) {
    PL("pl", "Polski", "slowa.txt", "pary.txt", "kontekst.bin", "pary_uzytkownika.txt", "zdanie.bin", "model.bin", "nauka_modelu.txt"),
    EN("en", "English", "slowa_en.txt", "pary_en.txt", "kontekst_en.bin", "pary_uzytkownika_en.txt");

    /** Jednoliterowe słowa, które mogą być kawałkiem przy zgubionej spacji. */
    val single: Set<String> get() = if (this == PL) PL_SINGLE else EN_SINGLE

    /** Przyimek stuknięty dwa razy: „ww domu”. */
    val doubled: Set<String> get() = if (this == PL) PL_DOUBLED else emptySet()

    /** Krótkie słowa, które stoją prawie przed wszystkim: „tovkozemy” -> „to możemy”. */
    val beforeAny: Set<String> get() = if (this == PL) PL_BEFORE_ANY else EN_BEFORE_ANY

    /** Początki, które z resztą tworzą jedno słowo: „niezachodzący”, „przedpremierowy”. Null: język bez tej poprawki. */
    val prefixes: Set<String>? get() = if (this == PL) PL_PREFIXES else null

    /** Częste błędy, których nie złapie ani jedna literówka, ani para słów. Klucz bez ogonków. */
    val fixed: Map<String, String> get() = if (this == PL) PL_FIXED else EN_FIXED

    /** Skróty bez samogłosek, które ktoś pisze celowo, a słownik ich nie zna. */
    val shortForms: Set<String> get() = if (this == PL) PL_SHORT else EN_SHORT

    /** Słowa, które łatwo pomylić ze słuchu. O wyborze decydują sąsiedzi. */
    val soundsLike: Map<String, List<String>> get() = if (this == PL) emptyMap() else EN_SOUNDS

    companion object {
        /** Także z krajem i w dowolnym zapisie: „en-US”, „pl_PL”, „EN”. */
        fun of(code: String?): Lang? {
            val c = code?.substringBefore('-')?.substringBefore('_')?.lowercase(java.util.Locale.ROOT)
            return values().firstOrNull { it.code == c }
        }

        private val PL_SINGLE = setOf("a", "i", "o", "u", "w", "z")
        private val EN_SINGLE = setOf("a", "i")
        private val PL_DOUBLED = setOf("ww", "zz", "ii")
        private val PL_PREFIXES = setOf("nie", "przed", "nad", "bez", "pod", "przy", "poza", "dla", "sam", "raz", "dwa", "trzy", "pan", "pół")
        private val PL_BEFORE_ANY = setOf("to", "no", "co", "tu")
        private val EN_BEFORE_ANY = setOf("the", "to", "so", "my")
        private val PL_FIXED = mapOf(
            "wziasc" to "wziąć", "poszlem" to "poszedłem", "przyszlem" to "przyszedłem",
            "wyszlem" to "wyszedłem", "poszles" to "poszedłeś", "przyszles" to "przyszedłeś",
            "wlanczac" to "włączać", "wylanczac" to "wyłączać", "conajmniej" to "co najmniej",
            "wrazie" to "w razie", "poczym" to "po czym", "pokolei" to "po kolei", "poraz" to "po raz",
            "codzien" to "co dzień", "wogle" to "w ogóle",
            // Bez ogonków trafiałyby na inne słowo („kóry” na „kory”) albo mają dwie pomyłki naraz.
            "kory" to "który", "kedy" to "kiedy", "chod" to "chodź", "zabi" to "zabić", "sobe" to "sobie",
            "posc" to "pójść", "spojz" to "spójrz", "spojzec" to "spojrzeć", "uwiez" to "uwierz",
            "uwiezyc" to "uwierzyć", "jezli" to "jeśli", "znalesc" to "znaleźć", "pozadku" to "porządku",
            "wpozadku" to "w porządku", "krotce" to "wkrótce", "wydazylo" to "wydarzyło", "wydazyc" to "wydarzyć",
            "wrescie" to "wreszcie", "powinam" to "powinnam", "powinas" to "powinnaś", "powinen" to "powinien",
            "powienien" to "powinien", "powinnac" to "powinna", "takis" to "taki", "muse" to "muszę",
            "powiedzila" to "powiedziała", "ostania" to "ostatnia", "wygladzasz" to "wyglądasz",
            "rzadnych" to "żadnych", "rzadnego" to "żadnego", "rzadnej" to "żadnej", "rzadnym" to "żadnym",
            "rzadna" to "żadna", "zadem" to "żaden", "milliony" to "miliony", "niom" to "nią",
            // Skrót bez samogłosek, z sąsiednim klawiszem na początku.
            "fzn" to "tzn", "rzn" to "tzn",
        )
        private val EN_FIXED = mapOf(
            "alot" to "a lot", "aswell" to "as well", "noone" to "no one", "infact" to "in fact", "incase" to "in case",
            "atleast" to "at least", "eachother" to "each other", "abit" to "a bit", "alittle" to "a little",
            "ofcourse" to "of course", "thankyou" to "thank you", "goodmorning" to "good morning", "goodnight" to "good night",
            "definately" to "definitely", "definatly" to "definitely", "defiantely" to "definitely", "seperate" to "separate",
            "seperately" to "separately", "tommorow" to "tomorrow", "tommorrow" to "tomorrow", "tomorow" to "tomorrow",
            "tmrw" to "tomorrow", "wierd" to "weird", "recieve" to "receive", "recieved" to "received", "thier" to "their",
            "becuase" to "because", "becasue" to "because", "beacuse" to "because", "becuz" to "because", "wich" to "which",
            "goverment" to "government", "enviroment" to "environment", "occured" to "occurred", "untill" to "until",
            "adress" to "address", "accomodation" to "accommodation", "neccessary" to "necessary", "necesary" to "necessary",
            "embarass" to "embarrass", "embarassing" to "embarrassing", "basicly" to "basically", "wensday" to "Wednesday",
            "wendsday" to "Wednesday", "teh" to "the", "hte" to "the", "adn" to "and", "nad" to "and", "yuo" to "you",
            "shoudl" to "should", "woudl" to "would", "coudl" to "could", "taht" to "that", "waht" to "what",
        )
        private val PL_SHORT = (
            "nwm nmg wgl jbc pzdr btw bdb spk thx tks pls plz mhm hmm brb wtf kck dzk dzks npm ztcp rly srly tbh nvm " +
                "tldr txt pdf xdd mgr dst ndst pkt szt str tys mld mln mjr ppłk płk grr brr wrr pst psst bzz trr " +
                "dkg dag wlkp snp smh jkbc kmwtw cdn cnd vlc gps gsm www wrz lst dsc ktp kpt ssd hdd usb rtv pkp pks zus nfz prl bmw kfc hbo"
            ).split(' ').toSet()
        private val EN_SHORT = (
            "btw brb wtf thx tks pls plz mhm hmm rly srsly tbh nvm ngl tldr txt pdf xdd mgr grr brr pst psst bzz smh fyi " +
                "dm dms msg pm gps gsm www ssd hdd usb tv bmw kfc hbo hr hrs ltd nyc lgtm rn np tbf dw kk mms sms html css sql xml " +
                "vpn llc phd bbq cv hq mph kmh cc bcc rsvp ftw gg jk sry ppl wfh nsfw bff lmk idk imo"
            ).split(' ').toSet()
        private val EN_SOUNDS = mapOf(
            "your" to listOf("you're"), "you're" to listOf("your"), "their" to listOf("there", "they're"),
            "there" to listOf("their", "they're"), "they're" to listOf("their", "there"), "then" to listOf("than"),
            "than" to listOf("then"), "to" to listOf("too"), "too" to listOf("to"), "loose" to listOf("lose"),
            "lose" to listOf("loose"), "whose" to listOf("who's"), "who's" to listOf("whose"), "effect" to listOf("affect"),
            "affect" to listOf("effect"), "of" to listOf("have"), "quite" to listOf("quiet"), "quiet" to listOf("quite"),
            "brake" to listOf("break"), "break" to listOf("brake"), "weather" to listOf("whether"), "whether" to listOf("weather"),
            "piece" to listOf("peace"), "peace" to listOf("piece"), "no" to listOf("know"), "know" to listOf("no"),
        )
    }
}
