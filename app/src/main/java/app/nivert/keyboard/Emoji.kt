package app.nivert.keyboard

// Czysty Kotlin, bez Androida: lista emoji i układ siatki.
// Emoji rysuje systemowa czcionka telefonu, więc nie dokładamy żadnych obrazków.

class Category(val icon: String, private val nameId: Int, items: String) {
    val name: String get() = t(nameId)
    val items: List<String> = items.split(" ").filter { it.isNotEmpty() }
}

object Emoji {
    val categories = listOf(
        Category(
            "😀", R.string.smileys,
            "😀 😃 😄 😁 😆 😅 🤣 😂 🙂 🙃 😉 😊 😇 🥰 😍 🤩 😘 😗 😚 😙 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔 " +
                "🤐 🤨 😐 😑 😶 😏 😒 🙄 😬 🤥 😌 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🤧 🥵 🥶 🥴 😵 🤯 🤠 🥳 😎 🤓 " +
                "🧐 😕 😟 🙁 😮 😯 😲 😳 🥺 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿 " +
                "💀 💩 🤡 👻 👽 🤖 😺 😸 😹 😻 😼 😽 🙀 😿 😾",
        ),
        Category(
            "👍", R.string.gestures_and_people,
            "👋 🤚 ✋ 🖖 👌 🤏 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ 👍 👎 ✊ 👊 🤛 🤜 👏 🙌 👐 🤲 🤝 🙏 ✍️ 💅 " +
                "💪 👀 👅 👄 👶 🧒 👦 👧 🧑 👨 👩 🧓 👴 👵 🙋 🙆 🙅 🤷 🤦 🙇 💁 🙎 👫 👭 👬 💏 💑 👪",
        ),
        Category(
            "❤️", R.string.hearts_and_symbols,
            "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 💯 💢 💥 💫 💦 💨 💬 💭 💤 ✨ ⭐ 🌟 " +
                "🔥 ✅ ❌ ❓ ❗ ⚠️ 🚫 ♻️ 🆗 🆒 🆕 ➕ ➖ ➗ ✔️ 🔴 🟠 🟡 🟢 🔵 🟣 ⚫ ⚪",
        ),
        Category(
            "🐶", R.string.animals_and_nature,
            "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🙈 🙉 🙊 🐔 🐧 🐦 🐤 🦆 🦅 🦉 🦇 🐺 🐗 🐴 🦄 " +
                "🐝 🐛 🦋 🐌 🐞 🐜 🐢 🐍 🦎 🐙 🦑 🦐 🦀 🐠 🐟 🐬 🐳 🦈 🐊 🐘 🦒 🐄 🐑 🐐 🐈 🐕 🦔 🌵 🎄 🌲 " +
                "🌳 🌴 🌱 🌿 🍀 🍁 🍂 🍃 🌷 🌹 🥀 🌺 🌸 🌼 🌻 🌞 🌝 🌚 🌙 ☀️ ⛅ ☁️ ❄️ ☃️ ⛄ 🌈 💧 🌊",
        ),
        Category(
            "🍕", R.string.food_and_drink,
            "🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🍈 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🍆 🥑 🥦 🥬 🥒 🌽 🥕 🧄 🧅 🥔 🍞 🥐 🥖 " +
                "🥨 🧀 🥚 🍳 🥞 🥓 🥩 🍗 🍖 🌭 🍔 🍟 🍕 🥪 🌮 🌯 🥗 🍝 🍜 🍲 🍣 🍱 🥟 🍤 🍚 🍰 🎂 🧁 🍮 🍭 " +
                "🍬 🍫 🍿 🍩 🍪 🥛 ☕ 🍵 🧃 🥤 🍺 🍻 🥂 🍷 🥃 🍸 🍹 🍾 🧊",
        ),
        Category(
            "⚽", R.string.activities,
            "⚽ 🏀 🏈 ⚾ 🎾 🏐 🏉 🎱 🏓 🏸 🏒 🥊 🥋 ⛳ 🎣 🎽 🎿 🏂 🚴 🏊 🏄 🧘 🏆 🥇 🥈 🥉 🏅 🎫 🎪 🎭 " +
                "🎨 🎬 🎤 🎧 🎼 🎹 🥁 🎷 🎺 🎸 🎻 🎲 🎯 🎳 🎮 🧩 🎉 🎊 🎈 🎁 🎀",
        ),
        Category(
            "🚗", R.string.travel_and_places,
            "🚗 🚕 🚙 🚌 🚎 🚓 🚑 🚒 🚐 🚚 🚛 🚜 🛴 🚲 🛵 🚨 🚔 🚍 🚘 🚖 🚃 🚋 🚄 🚅 🚂 🚆 🚇 🚊 ✈️ 🛫 " +
                "🛬 🚀 🛸 🚁 ⛵ 🚤 🚢 ⚓ ⛽ 🚧 🚦 🗽 🗼 🏰 🏯 🎡 🎢 🎠 ⛲ 🌋 ⛰️ 🏠 🏡 🏢 🏥 🏦 🏨 🏫 ⛪ 🌅 " +
                "🌄 🌃 🌉 🌌",
        ),
        Category(
            "💡", R.string.objects,
            "⌚ 📱 💻 ⌨️ 💾 💿 📷 📸 📹 🎥 📞 ☎️ 📺 📻 ⏰ ⌛ ⏳ 🔋 🔌 💡 🔦 💸 💵 💶 💰 💳 💎 🔧 🔨 ⚙️ " +
                "🔑 🚪 🚽 🚿 🛁 🧹 🧺 🧻 🧼 🛒 🎒 👓 👔 👕 👖 🧣 🧤 🧥 🧦 👗 👙 👠 👟 👑 🎩 💍 💄 ✏️ 📝 📚 " +
                "📖 📎 ✂️ 📌 📅 📈 📉 📊 📦 ✉️ 📧 🔒 🔓 🔔 🎵",
        ),
        Category(
            "🏁", R.string.flags,
            "🏁 🚩 🏳️ 🏴 🇵🇱 🇪🇺 🇩🇪 🇬🇧 🇺🇸 🇺🇦 🇫🇷 🇪🇸 🇮🇹 🇳🇱 🇨🇿 🇸🇰 🇱🇹 🇳🇴 🇸🇪 🇮🇪",
        ),
    )
}

/** Siatka emoji: każda kategoria zaczyna się od nowego rzędu. */
class EmojiGrid(val cols: Int, private val cats: List<Category> = Emoji.categories) {
    /** Numer rzędu, od którego zaczyna się każda kategoria. */
    val startRow: IntArray
    val rows: Int

    init {
        startRow = IntArray(cats.size)
        var r = 0
        cats.forEachIndexed { i, c ->
            startRow[i] = r
            r += (c.items.size + cols - 1) / cols
        }
        rows = r
    }

    fun categoryAt(row: Int): Int {
        var i = 0
        while (i + 1 < startRow.size && startRow[i + 1] <= row) i++
        return i
    }

    fun at(row: Int, col: Int): String? {
        if (row < 0 || row >= rows || col < 0 || col >= cols) return null
        val c = categoryAt(row)
        return cats[c].items.getOrNull((row - startRow[c]) * cols + col)
    }
}

/**
 * Szukanie emoji po nazwach i słowach kluczowych (Unicode CLDR, pliki emoji_pl.txt i emoji_en.txt).
 * Bez ogonków i wielkości liter: "serc" znajdzie serca, "usmiech" uśmiechy.
 * [hints]: codzienne słowa, których w CLDR nie ma ("dzięki", "smutno"), i emoji do nich, najlepsze pierwsze.
 */
class EmojiSearch(
    private val entries: List<Pair<String, List<String>>>,
    hints: List<Pair<List<String>, List<String>>> = emptyList(),
) {
    private val hints = hints.map { (words, list) -> words.map(Words::fold) to list }
    private val tokens: List<List<String>> = entries.map { (_, kws) ->
        kws.flatMap { k -> Words.fold(k).split(' ', '-', ':', ',').filter { it.isNotEmpty() } }.distinct()
    }
    private val keywords: List<List<String>> = entries.map { (_, kws) -> kws.map(Words::fold) }

    val size get() = entries.size

    /**
     * Każde słowo zapytania musi być początkiem któregoś słowa opisu. Najpierw trafienia pełne.
     * Gdy jest ich mało, także inna odmiana ("kotami"), a gdy nie ma żadnego, jedna literówka ("serec").
     */
    fun search(query: String, limit: Int = 40): List<String> {
        val q = Words.fold(query).split(' ').filter { it.isNotEmpty() }
        if (q.isEmpty()) return emptyList()
        val whole = q.joinToString(" ")
        val out = LinkedHashSet<String>()
        for ((words, list) in hints) if (whole in words) out += list
        val hits = ArrayList<Triple<Int, Int, Int>>() // (ocena, popularność, indeks)
        for (i in entries.indices) {
            val t = tokens[i]
            if (!q.all { w -> t.any { it.startsWith(w) } }) continue
            val score = when {
                keywords[i].any { it == whole } -> 0
                keywords[i].first().startsWith(whole) -> 1
                t.any { it == q[0] } -> 2
                else -> 3
            }
            hits += Triple(score, POPULAR.indexOf(entries[i].first).let { if (it < 0) POPULAR.size else it }, i)
        }
        hits.sortWith(compareBy({ it.first }, { it.second }, { it.third }))
        hits.forEach { if (it.first == 0) out += entries[it.third].first }
        // Od trzech liter: krótszy początek pasuje do wszystkiego.
        if (whole.length >= 3) for ((words, list) in hints) if (words.any { it.startsWith(whole) }) out += list
        hits.forEach { out += entries[it.third].first }
        if (out.size < FEW) loose(q, ::sameStem, out)
        if (out.isEmpty()) loose(q, ::oneSlip, out)
        return out.take(limit)
    }

    private fun loose(q: List<String>, fits: (String, String) -> Boolean, out: MutableSet<String>) {
        for ((words, list) in hints) {
            if (words.any { h -> h.split(' ').let { t -> t.size == q.size && t.indices.all { fits(q[it], t[it]) } } }) out += list
        }
        for (i in entries.indices) if (q.all { w -> tokens[i].any { fits(w, it) } }) out += entries[i].first
    }

    companion object {
        /** Najczęściej wysyłane: na start szukania i pierwsze wśród równie dobrych wyników. */
        val POPULAR = "❤️ 😂 👍 😍 😘 🥰 😊 🙏 😭 😁 🔥 🎉 😉 😅 🤣 😎 🤔 💪 👏 😢 👌 🙈 😡 👋".split(" ")
        private const val FEW = 6

        /** Ten sam początek, inna końcówka: "kotami" i "kotem". Co najmniej cztery wspólne litery. */
        internal fun sameStem(a: String, b: String): Boolean {
            val n = a.commonPrefixWith(b).length
            return n >= 4 && n >= a.length - 3 && n >= b.length - 3
        }

        /** Jedna pomyłka: zła litera, dodana, zgubiona albo dwie zamienione. Od czterech liter. */
        internal fun oneSlip(a: String, b: String): Boolean {
            if (a.length < 4 || b.length < 3 || Math.abs(a.length - b.length) > 1) return false
            val p = a.commonPrefixWith(b).length
            val x = a.substring(p)
            val y = b.substring(p)
            return x.drop(1) == y.drop(1) || x.drop(1) == y || x == y.drop(1) ||
                x.length > 1 && y.length > 1 && x[0] == y[1] && x[1] == y[0] && x.drop(2) == y.drop(2)
        }

        /** Linia: emoji, tab, słowa rozdzielone "|". [hints]: słowa po przecinku, tab, emoji po spacji. */
        fun parse(text: String, hints: String = "") = EmojiSearch(
            text.lineSequence().mapNotNull { line ->
                val tab = line.indexOf('\t')
                if (tab <= 0) null else line.substring(0, tab) to line.substring(tab + 1).split('|')
            }.toList(),
            hints.lineSequence().mapNotNull { line ->
                val tab = line.indexOf('\t')
                if (tab <= 0) null else line.substring(0, tab).split(", ") to line.substring(tab + 1).trim().split(' ')
            }.toList(),
        )
    }
}

/**
 * Ostatnio użyte emoji, najnowsze pierwsze. Zapisywane lokalnie:
 * same emoji, bez tekstu, kontekstu i czasu.
 */
class RecentEmoji(private val max: Int = 32) {
    private val list = ArrayList<String>()
    var dirty = false
        private set

    val items: List<String> get() = list.toList()

    fun use(e: String) {
        list.remove(e)
        list.add(0, e)
        while (list.size > max) list.removeAt(list.size - 1)
        dirty = true
    }

    /** Dokłada emoji z pliku za tymi, których użyto od startu. */
    fun restore(from: RecentEmoji) {
        for (e in from.list) if (list.size < max && e !in list) list += e
    }

    fun clear() {
        list.clear()
        dirty = false
    }

    /** Zapis się nie udał: spróbujemy przy następnej okazji. */
    fun notSaved() { dirty = true }

    fun serialize(): String {
        dirty = false
        return list.joinToString("\n")
    }

    companion object {
        fun parse(text: String, max: Int = 32) = RecentEmoji(max).also { r ->
            text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.take(max).forEach { r.list += it }
        }
    }
}
