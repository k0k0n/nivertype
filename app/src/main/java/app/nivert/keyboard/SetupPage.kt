package app.nivert.keyboard

import java.text.Normalizer
import java.util.Locale

/** Strony ustawień i słowa, po których znajduje je szukajka. */
enum class SetupPage(private val titleId: Int, private val keywordsId: Int) {
    SUGGEST(R.string.suggestions_and_autocorrect, R.string.word_next_word_typos_correction),
    TYPING(R.string.typing, R.string.swipe_gesture_glide_commas_conjunctions),
    LANGUAGES(R.string.typing_languages, R.string.language_polish_english_switch_space),
    SHORTCUTS(R.string.text_replacement, R.string.shortcuts_phrase_add_snippets),
    LOOK(R.string.look_and_sound, R.string.onehanded_mode_left_right_narrow),
    KEYS(R.string.keys_next_to_space, R.string.left_right_emoji_period_comma),
    EMOJI(R.string.emoji, R.string.remember_recent_clear_smileys_emoticons),
    CLIPBOARD(R.string.bar_and_clipboard, R.string.icons_above_keys_clipboard_history),
    VOICE(R.string.voice_typing, R.string.microphone_dictation_speech_allow_offline),
    LEARNED(R.string.learned_words_2, R.string.learn_new_words_pairs_remembered),
    BACKUP(R.string.data_backup, R.string.backup_password_save_load_file),
    SETUP(R.string.system_keyboard, R.string.turn_on_enable_select_default),
    GUIDE(R.string.guide_title, R.string.guide_keywords),
    LESSON(R.string.lesson_title, R.string.lesson_keywords),
    ABOUT(R.string.about, R.string.privacy_licenses_dictionary_default_settings),
    NEWS(R.string.whats_new, R.string.changes_list_version_news_changelog),
    UPDATES(R.string.updates, R.string.ota_version_update_install_github);

    val title: String get() = t(titleId)
    val keywords: String get() = t(keywordsId)

    companion object {
        /** Bez wielkości liter i polskich znaków: „wysokosc” znajduje „Wysokość”. */
        fun fold(s: String): String =
            Normalizer.normalize(s.trim().lowercase(Locale.ROOT).replace('ł', 'l'), Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "")

        private fun words(s: String) = fold(s).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

        /** Strony, w których każde wpisane słowo zaczyna jakieś słowo tytułu albo opisu. Trafienia w tytuł pierwsze. */
        fun search(query: String): List<SetupPage> {
            val q = words(query)
            if (q.isEmpty()) return emptyList()
            fun hit(text: String) = words(text).let { w -> q.all { a -> w.any { it.startsWith(a) } } }
            return values().filter { hit(it.title + " " + it.keywords) }.sortedBy { if (hit(it.title)) 0 else 1 }
        }
    }
}
