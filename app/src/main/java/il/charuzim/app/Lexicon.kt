package il.charuzim.app

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.util.AtomicFile
import java.io.File
import java.util.zip.GZIPInputStream

enum class Pos(val label: String) {
    NOUN("שם עצם"), VERB("פועל"), ADJECTIVE("שם תואר"), ADVERB("תואר הפועל"),
    NAME("שם פרטי"), OTHER("אחר")
}

enum class SearchMode(val label: String) {
    RHYME("חרוזים"), SOUND("מצלול"), ALLITERATION("אליטרציה"), PATTERN("תבנית מילה")
}

enum class RhymeTier(val label: String) {
    RICH("חרוז עשיר"), EXACT("חרוז מדויק"), PARTIAL("חרוז חלקי")
}

enum class ResultStress(val label: String) {
    MATCH("כמו מילת החיפוש"), FINAL("מלרע"), EARLIER("מלעיל"), ANY("כל ההטעמות")
}

enum class Tense(val label: String) {
    PAST("עבר"), PRESENT("הווה"), FUTURE("עתיד"), IMPERATIVE("ציווי")
}

data class Filters(
    val syllables: Int = 0,
    val pos: Pos? = null,
    val gender: Char? = null,
    val plural: Boolean? = null,
    val alphabetical: Boolean = false,
    val looseRhyme: Boolean = true,
    val phoneticSimilarity: Boolean = true,
    val alliterationVowel: Boolean = true,
    val soundMinimum: Int = 2,
    val names: Boolean = false,
    val stress: ResultStress = ResultStress.MATCH,
    val person: Int? = null,
    val tense: Tense? = null,
    val construct: Boolean? = null,
    val suffix: String = "",
    val semantic: String = ""
)

data class Word(
    val word: String,
    val unpointed: String,
    val readingText: String,
    val pos: Pos,
    val gender: Char?,
    val number: Int,
    val syllables: Int,
    val stress: Int
) {
    val reading by lazy(LazyThreadSafetyMode.NONE) { HebrewPhonetics.phonemize(readingText, stress) }
}

data class SearchHit(val word: Word, val tier: RhymeTier?)
data class SearchPage(val hits: List<SearchHit> = emptyList(), val hasMore: Boolean = false)
data class Pronunciations(val words: List<Word>, val readings: List<HebrewPhonetics.Reading>, val guessed: Boolean)

class Lexicon private constructor(private val db: SQLiteDatabase) {
    fun pronunciations(query: String): Pronunciations {
        val text = HebrewPhonetics.canonical(query.trim())
        if (text.isEmpty()) return Pronunciations(emptyList(), emptyList(), false)
        val spelling = HebrewPhonetics.stripNiqqud(text)
        val matches = db.rawQuery(
            "SELECT $WORD_COLUMNS FROM words WHERE plain = ? OR stripped = ? ORDER BY rank, id",
            arrayOf(spelling, spelling)
        ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.word()) } }
        if (HebrewPhonetics.hasNiqqud(text)) {
            val match = matches.firstOrNull { it.word == text }
            return Pronunciations(listOfNotNull(match), listOf(match?.reading ?: HebrewPhonetics.phonemize(text)), false)
        }
        val variants = matches.distinctBy { it.readingText to it.stress }
        if (variants.isNotEmpty()) return Pronunciations(variants, variants.map { it.reading }, false)

        for (length in minOf(5, spelling.length) downTo 2) {
            val example = db.rawQuery(
                """SELECT $WORD_COLUMNS FROM suffixes
                    JOIN words ON words.id = suffixes.word_id WHERE suffixes.suffix = ?""",
                arrayOf(spelling.takeLast(length))
            ).use { if (it.moveToFirst()) it.word() else null }
            if (example != null) {
                return Pronunciations(emptyList(), listOf(HebrewPhonetics.guessReading(text, example, length)), true)
            }
        }
        return Pronunciations(emptyList(), listOf(HebrewPhonetics.guessReading(text, null, 0)), true)
    }

    fun search(
        query: String,
        reading: HebrewPhonetics.Reading?,
        mode: SearchMode,
        filters: Filters,
        pattern: String,
        importedTemplate: String,
        limit: Int,
        offset: Int = 0
    ): SearchPage {
        val where = mutableListOf<String>()
        val arguments = mutableListOf<String>()
        val scoreArguments = mutableListOf<String>()

        fun match(condition: String, vararg values: String) {
            where.add(condition)
            arguments.addAll(values)
        }

        val spelling = HebrewPhonetics.stripNiqqud(HebrewPhonetics.canonical(query.trim()))
        if (spelling.isNotEmpty()) match("plain <> ? AND (stripped IS NULL OR stripped <> ?)", spelling, spelling)
        if (!filters.names) match("pos <> ?", Pos.NAME.ordinal.toString())
        filters.pos?.let { match("pos = ?", it.ordinal.toString()) }
        filters.gender?.let { match("gender = ?", it.toString()) }
        filters.plural?.let { match(if (it) "number > 1" else "number = 1") }
        filters.person?.let { match("person = ?", it.toString()) }
        filters.tense?.let { match("tense = ?", it.ordinal.toString()) }
        filters.construct?.let { match("construct_state = ?", if (it) "1" else "0") }
        when (filters.syllables) {
            0 -> Unit
            4 -> match("syllables >= 4")
            else -> match("syllables = ?", filters.syllables.toString())
        }
        val suffix = HebrewPhonetics.stripNiqqud(HebrewPhonetics.canonical(filters.suffix))
            .filter { it in 'א'..'ת' || it == '׳' }
        if (suffix.isNotEmpty()) match("plain LIKE ?", "%$suffix")
        val topics = HebrewPhonetics.stripNiqqud(HebrewPhonetics.canonical(filters.semantic))
            .split(Regex("[\\s,]+")).filter { it.isNotEmpty() }.distinct().take(8)
        if (topics.isNotEmpty()) {
            val placeholders = topics.joinToString(",") { "?" }
            match(
                """coalesce(lemma, plain) IN (SELECT word FROM topics WHERE topic IN
                    (SELECT topic FROM topics WHERE word IN ($placeholders)))""",
                *topics.toTypedArray()
            )
        }

        val strict = !filters.phoneticSimilarity
        val family = if (strict) "spelled" else "phonetic"
        val keys = reading?.keys(strict)
        val score = when (mode) {
            SearchMode.RHYME -> {
                if (keys == null || reading.sounds.isEmpty()) return SearchPage()
                if (keys.loose.isEmpty()) {
                    val ending = reading.coda.takeLast(1)
                    if (ending.isEmpty() || !filters.looseRhyme) return SearchPage()
                    match("last_consonant = ?", ending)
                    "1"
                } else {
                    val align = filters.stress == ResultStress.MATCH
                    val full = if (align) "${family}_stressed_full" else "${family}_full"
                    val alignedKeys = if (align) reading.keys(strict, matchStress = true) else keys
                    match("${family}_loose = ?", keys.loose)
                    if (align) match("stress = ? AND ${family}_stressed_loose = ?", reading.stress.toString(), alignedKeys.loose)
                    if (!filters.looseRhyme) match("$full = ?", alignedKeys.full)
                    scoreArguments.addAll(listOf(alignedKeys.full, keys.rich, keys.rich, alignedKeys.full))
                    "CASE WHEN $full = ? AND ? <> '' AND ${family}_rich = ? THEN 3 WHEN $full = ? THEN 2 ELSE 1 END"
                }
            }
            SearchMode.ALLITERATION -> {
                if (keys == null || keys.start.isEmpty()) return SearchPage()
                if (filters.alliterationVowel) {
                    match("${family}_start = ?", keys.start)
                } else {
                    match("${family}_start GLOB ?", keys.start.dropLast(1).ifEmpty { keys.start } + "*")
                }
                "0"
            }
            SearchMode.SOUND -> {
                val mask = keys?.consonants ?: return SearchPage()
                val sounds = (0 until Long.SIZE_BITS - 1).map { 1L shl it }.filter { it and mask != 0L }
                if (sounds.isEmpty()) return SearchPage()
                val shared = sounds.joinToString(" + ") { "((${family}_consonants & $it) <> 0)" }
                match("($shared) >= ${minOf(filters.soundMinimum, sounds.size)}")
                shared
            }
            SearchMode.PATTERN -> {
                if (pattern.isNotEmpty()) {
                    match("shape GLOB ?", HebrewPhonetics.patternGlob(pattern) ?: return SearchPage())
                } else {
                    if (importedTemplate.isEmpty()) return SearchPage()
                    match("template = ?", HebrewPhonetics.templateKey(importedTemplate).toString())
                }
                "0"
            }
        }
        when (filters.stress) {
            ResultStress.FINAL -> match("stress = 0")
            ResultStress.EARLIER -> match("stress > 0")
            else -> Unit
        }

        val order = if (filters.alphabetical) "plain, rank" else "rank, plain"
        val sql = """SELECT $WORD_COLUMNS, ($score) AS score FROM words
            WHERE ${where.joinToString(" AND ").ifEmpty { "1" }} GROUP BY pointed, stress
            ORDER BY score DESC, $order, id LIMIT ? OFFSET ?"""
        val hits = db.rawQuery(sql, (scoreArguments + arguments + listOf((limit + 1).toString(), offset.toString())).toTypedArray())
            .use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val tier = if (mode == SearchMode.RHYME) {
                            when (cursor.getInt(8)) {
                                3 -> RhymeTier.RICH
                                2 -> RhymeTier.EXACT
                                else -> RhymeTier.PARTIAL
                            }
                        } else null
                        add(SearchHit(cursor.word(), tier))
                    }
                }
            }
        return SearchPage(hits.take(limit), hits.size > limit)
    }

    private fun Cursor.word() = Word(
        word = getString(0),
        unpointed = getString(1),
        readingText = getString(2)?.takeIf { it.isNotEmpty() } ?: getString(0),
        pos = Pos.entries[getInt(3)],
        gender = getString(4)?.firstOrNull(),
        number = getInt(5),
        syllables = getInt(6),
        stress = getInt(7)
    )

    companion object {
        private const val WORD_COLUMNS = "pointed, plain, reading_text, pos, gender, number, syllables, stress"

        @Volatile
        private var instance: Lexicon? = null

        fun load(context: Context): Lexicon = instance ?: synchronized(this) {
            instance ?: open(context.applicationContext).also { instance = it }
        }

        private fun open(context: Context): Lexicon {
            val version = context.assets.open("lexicon.version").bufferedReader().use { it.readText().trim() }
            require(version.matches(Regex("[a-f0-9]{16}")))
            val path = File(context.noBackupFilesDir, "lexicon-$version.db")
            if (!path.exists()) {
                val target = AtomicFile(path)
                val output = target.startWrite()
                try {
                    context.assets.open("lexicon.db.packed").use { asset ->
                        GZIPInputStream(asset).use { it.copyTo(output) }
                    }
                    target.finishWrite(output)
                } catch (error: Throwable) {
                    target.failWrite(output)
                    throw error
                }
            }
            val database = SQLiteDatabase.openDatabase(
                path.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
            )
            context.noBackupFilesDir.listFiles()?.filter {
                it != path && it.name.matches(Regex("lexicon-[a-f0-9]{16}\\.db"))
            }?.forEach { it.delete() }
            return Lexicon(database)
        }
    }
}
