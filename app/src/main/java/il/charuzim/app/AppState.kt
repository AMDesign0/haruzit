package il.charuzim.app

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SearchRequest(
    val query: String,
    val filters: Filters,
    val mode: SearchMode?,
    val pattern: String,
    val readingIndex: Int,
    val stress: Int?
)

data class SearchSnapshot(
    val pronunciations: Pronunciations,
    val reading: HebrewPhonetics.Reading?,
    val template: String,
    val results: Map<SearchMode, SearchPage>
)

class AppState(private val context: Context) {
    val store = Store(context)
    var lexicon by mutableStateOf<Lexicon?>(null)
        private set
    var dictionaryError by mutableStateOf(false)
        private set

    var tab by mutableStateOf(0)
    var query by mutableStateOf("")
        private set
    var filters by mutableStateOf(Filters())
    var showNikud by mutableStateOf(true)
    var mode by mutableStateOf<SearchMode?>(null)
    var pattern by mutableStateOf("")
    var showSearchSettings by mutableStateOf(false)
    private var stressOverride by mutableStateOf<Int?>(null)
    private var selectedReading by mutableStateOf(0)

    val request: SearchRequest
        get() = SearchRequest(query.trim(), filters, mode, pattern.trim(), selectedReading, stressOverride)

    suspend fun loadDictionary() {
        try {
            dictionaryError = false
            lexicon = withContext(Dispatchers.IO) { Lexicon.load(context) }
        } catch (error: IOException) {
            dictionaryError = true
        } catch (error: SQLiteException) {
            dictionaryError = true
        }
    }

    suspend fun search(request: SearchRequest, offset: Int): SearchSnapshot? {
        val dictionary = lexicon ?: return null
        return withContext(Dispatchers.IO) {
            val pronunciations = dictionary.pronunciations(request.query)
            val base = pronunciations.readings.getOrNull(request.readingIndex)
            val reading = request.stress?.let { base?.withStress(it) } ?: base
            val pointed = pronunciations.words.getOrNull(request.readingIndex)?.word
                ?: request.query.takeIf(HebrewPhonetics::hasNiqqud)
            val template = pointed?.let(HebrewPhonetics::importedPattern).orEmpty()
            val modes = request.mode?.let(::listOf) ?: SearchMode.entries
            val limit = if (request.mode == null) 5 else 40
            val customPattern = if (request.mode == SearchMode.PATTERN) request.pattern else ""
            val results = modes.associateWith {
                dictionary.search(request.query, reading, it, request.filters, customPattern, template, limit, offset)
            }
            SearchSnapshot(pronunciations, reading, template, results)
        }
    }

    fun updateQuery(value: String) {
        query = value
        selectReading(0)
    }

    fun selectReading(index: Int) {
        selectedReading = index
        stressOverride = null
    }

    fun setStress(offset: Int) {
        stressOverride = offset
    }

    fun clearGrammarFilters() {
        filters = filters.copy(
            syllables = 0, pos = null, gender = null, plural = null, person = null, tense = null,
            construct = null, suffix = "", semantic = ""
        )
    }
}
