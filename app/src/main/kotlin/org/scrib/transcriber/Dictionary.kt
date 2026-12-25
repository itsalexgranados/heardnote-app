package org.scrib.transcriber

import android.content.Context
import android.util.Log

object Dictionary {

    private const val TAG = "Dictionary"
    private const val PREFS = "dictionary"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_RULES = "rules"
    private const val WORD_CHARS = "\\p{L}\\p{M}\\p{N}"
    private const val KEY_WITHOUT_SCRIB_RULES = "withoutScribRules"
    private val SCRIB_LATIN_RULES = setOf("mac os=macOS", "gidhabe=GitHub")

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun getRules(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_RULES, null) ?: return ""
        if (prefs.getBoolean(KEY_WITHOUT_SCRIB_RULES, false)) return saved
        val rules = withoutScribRules(saved)
        prefs.edit().putString(KEY_RULES, rules).putBoolean(KEY_WITHOUT_SCRIB_RULES, true).apply()
        return rules
    }

    // Scrib seeded a long list of Russian rules, and earlier builds stored it. Anything the user
    // wrote in another alphabet stays.
    internal fun withoutScribRules(rules: String): String {
        val kept = rules.lines()
            .filterNot { line -> line.trim() in SCRIB_LATIN_RULES || line.any { it in '\u0400'..'\u04FF' } }
        return if (kept.any { DictionaryGroup.isRule(it) }) kept.joinToString("\n").trim() else ""
    }

    fun save(context: Context, enabled: Boolean, rules: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, enabled).putString(KEY_RULES, rules)
            .putBoolean(KEY_WITHOUT_SCRIB_RULES, true).apply()
    }

    fun applyReplacements(context: Context, text: String): String {
        if (text.isBlank() || !isEnabled(context)) {
            return text
        }
        return applyRules(text, getRules(context))
    }

    fun applyRules(text: String, raw: String): String {
        if (text.isBlank() || raw.isBlank()) return text
        return try {
            val rules = compiledRules(raw)
            if (rules.isEmpty()) return text
            val result = rules.fold(text) { acc, rule -> rule.pattern.replace(acc, rule.replacement) }
            val core = repeatedSpaces.replace(result, " ").trim()
            text.takeWhile { it.isWhitespace() } + core + text.takeLastWhile { it.isWhitespace() }
        } catch (e: Exception) {
            Log.w(TAG, "applyReplacements failed: ${e.message}", e)
            text
        }
    }

    private data class Rule(val pattern: Regex, val replacement: String)
    private data class Compiled(val raw: String, val rules: List<Rule>)

    private val compileLock = Any()
    private val repeatedSpaces = Regex(" {2,}")

    @Volatile
    private var compiled: Compiled? = null

    private fun compiledRules(raw: String): List<Rule> {
        compiled?.takeIf { it.raw == raw }?.let { return it.rules }
        return synchronized(compileLock) {
            compiled?.takeIf { it.raw == raw }?.let { return@synchronized it.rules }
            // Stream updates reuse this immutable plan. Saving or importing another
            // dictionary changes the text key, including any group switch changes.
            val rules = DictionaryGroup.activeLines(raw).mapNotNull { line ->
                if (!DictionaryGroup.isRule(line)) return@mapNotNull null
                val from = line.substringBefore('=').trim()
                val to = line.substringAfter('=', "").trim()
                Rule(
                    Regex(
                        "(?<![${WORD_CHARS}])${Regex.escape(from)}(?![${WORD_CHARS}])",
                        RegexOption.IGNORE_CASE,
                    ),
                    to,
                )
            }
            compiled = Compiled(raw, rules)
            rules
        }
    }
}
