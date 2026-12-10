package il.charuzim.app

import java.text.Normalizer

object HebrewPhonetics {
    private val vowelMarks = mapOf(
        'ַ' to "a", 'ָ' to "a", 'ֲ' to "a",
        'ֶ' to "e", 'ֵ' to "e", 'ֱ' to "e",
        'ִ' to "i",
        'ֹ' to "o", 'ֺ' to "o", 'ֳ' to "o", 'ׇ' to "o",
        'ֻ' to "u"
    )

    private const val DAGESH = 'ּ'
    private const val SHVA = 'ְ'
    private const val VOCAL_SHVA = '\u05bd'
    private const val STRESS = '\u05ab'
    private const val SILENT_MATER = '\u05af'
    private const val SIN_DOT = 'ׂ'
    private const val SHIN_DOT = 'ׁ'
    private const val CONSONANT_CODES = "ʔbgdhvzχtjklmnsfpcršǧžč"
    private const val WRITTEN_CONSONANT_CODES = "אבגדהוזחטיכלמנסעפצקרשתBKPSǧžč"

    private val finalForms = mapOf('ך' to 'כ', 'ם' to 'מ', 'ן' to 'נ', 'ף' to 'פ', 'ץ' to 'צ')
    private val consonants = mapOf(
        'א' to 'ʔ', 'ב' to 'b', 'ג' to 'g', 'ד' to 'd', 'ה' to 'h', 'ו' to 'v',
        'ז' to 'z', 'ח' to 'χ', 'ט' to 't', 'י' to 'j', 'כ' to 'k', 'ל' to 'l',
        'מ' to 'm', 'נ' to 'n', 'ס' to 's', 'ע' to 'ʔ', 'פ' to 'p', 'צ' to 'c',
        'ק' to 'k', 'ר' to 'r', 'ש' to 'š', 'ת' to 't'
    )

    private fun isMark(c: Char): Boolean =
        c in '֑'..'ֽ' || c in 'ׁ'..'ׂ' || c in 'ׄ'..'ׅ' || c == 'ֿ' || c == 'ׇ'

    fun canonical(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace('\'', '׳')
        .replace('"', '״')

    fun stripNiqqud(text: String): String = text.filterNot(::isMark)

    fun hasNiqqud(text: String): Boolean = text.any(vowelMarks::containsKey) ||
        text.indices.any { text[it] == DAGESH && it > 0 && text[it - 1] == 'ו' }

    class Reading(
        val sounds: String,
        val written: String,
        private val vowels: IntArray,
        val stress: Int
    ) {
        val syllables: Int get() = vowels.size
        val coda: String get() = sounds.substring((vowels.lastOrNull() ?: -1) + 1)

        fun withStress(offset: Int): Reading =
            if (syllables == 0) this else Reading(sounds, written, vowels, offset.coerceIn(0, syllables - 1))

        fun keys(strict: Boolean, matchStress: Boolean = false): Keys {
            val units = if (strict) written else sounds
            val alphabet = if (strict) WRITTEN_CONSONANT_CODES else CONSONANT_CODES
            val vowel = vowels.getOrNull(vowels.lastIndex - if (matchStress) stress else 0)
            val first = vowels.firstOrNull()
            return Keys(
                loose = vowel?.let(units::substring).orEmpty(),
                full = vowel?.let { units.substring(if (it > 0 && it - 1 !in vowels) it - 1 else it) }.orEmpty(),
                rich = vowels.getOrNull(vowels.size - 2)?.let(units::substring).orEmpty(),
                start = first?.let { units.substring(0, it + 1) }.orEmpty(),
                consonants = units.fold(0L) { mask, sound ->
                    val index = alphabet.indexOf(sound)
                    if (index >= 0) mask or (1L shl index) else mask
                }
            )
        }
    }

    data class Keys(val loose: String, val full: String, val rich: String, val start: String, val consonants: Long)

    private fun reading(sounds: String, written: String, stress: Int): Reading {
        val vowels = sounds.indices.filter { sounds[it] in "aeiou" }.toIntArray()
        return Reading(sounds, written, vowels, stress.coerceIn(0, maxOf(0, vowels.lastIndex)))
    }

    fun phonemize(raw: String, stress: Int? = null): Reading {
        val text = canonical(raw.trim())
        val sounds = StringBuilder()
        val written = StringBuilder()
        var markedVowel = -1
        var vowelCount = 0
        var furtivePatah = false
        var i = 0

        while (i < text.length) {
            val rawLetter = text[i++]
            if (rawLetter !in 'א'..'ת') continue
            val letter = finalForms[rawLetter] ?: rawLetter
            val markStart = i
            while (i < text.length && isMark(text[i])) i++
            val marks = text.substring(markStart, i)
            val geresh = text.getOrNull(i) == '׳'
            if (geresh) i++
            val dagesh = DAGESH in marks
            val shva = SHVA in marks
            val vowelMark = marks.firstOrNull(vowelMarks::containsKey)
            val shuruk = letter == 'ו' && dagesh && vowelMark == null && !shva
            val vowel = when {
                shuruk -> "u"
                shva && VOCAL_SHVA in marks -> "e"
                else -> vowelMarks[vowelMark]
            }
            val previous = sounds.lastOrNull()
            val final = i == text.length
            val silent = shuruk || (vowel == null && SILENT_MATER in marks) ||
                (letter == 'ו' && vowelMark == 'ֹ') ||
                (letter == 'י' && vowel == null && !shva && (previous == 'i' || previous == 'e')) ||
                (letter == 'ה' && final && vowel == null && !dagesh) ||
                ((letter == 'א' || letter == 'ע') && vowel == null && !shva)
            val modern = when {
                geresh && letter == 'ג' -> 'ǧ'
                geresh && letter == 'ז' -> 'ž'
                geresh && letter == 'צ' -> 'č'
                letter == 'ב' && !dagesh -> 'v'
                letter == 'כ' && !dagesh -> 'χ'
                letter == 'פ' && !dagesh -> 'f'
                letter == 'ש' && SIN_DOT in marks -> 's'
                else -> consonants.getValue(letter)
            }
            val strict = when {
                geresh -> modern
                letter == 'ב' && dagesh -> 'B'
                letter == 'כ' && dagesh -> 'K'
                letter == 'פ' && dagesh -> 'P'
                letter == 'ש' && SIN_DOT in marks -> 'S'
                else -> letter
            }
            furtivePatah = final && vowelMark == 'ַ' && previous != null && previous in "eiou" &&
                (letter == 'ח' || letter == 'ע' || (letter == 'ה' && dagesh))

            if (!silent && !furtivePatah) {
                sounds.append(modern)
                written.append(strict)
            }
            if (vowel != null) {
                if (STRESS in marks) markedVowel = vowelCount
                vowelCount++
                sounds.append(vowel)
                written.append(if (shuruk) 'U' else vowelMark ?: SHVA)
            }
            if (furtivePatah) {
                sounds.append(modern)
                written.append(strict)
            }
        }

        val offset = stress ?: when {
            markedVowel >= 0 -> vowelCount - 1 - markedVowel
            furtivePatah -> 1
            else -> 0
        }
        return reading(sounds.toString(), written.toString(), offset)
    }

    fun guessReading(query: String, example: Word?, suffixLength: Int): Reading {
        val spelling = stripNiqqud(canonical(query.trim()))
        if (example == null) return phonemize(spelling)

        val suffix = spelling.takeLast(suffixLength)
        val exampleText = example.readingText
        val letters = exampleText.indices.filter { exampleText[it] in 'א'..'ת' }
        val suffixStart = letters.getOrNull(letters.size - suffix.count { it in 'א'..'ת' })
        if (suffixStart == null || stripNiqqud(exampleText.substring(suffixStart)) != suffix) {
            return example.reading
        }
        return phonemize(spelling.dropLast(suffixLength) + exampleText.substring(suffixStart), 0)
    }

    private val shapeMarks = vowelMarks.keys + SHVA
    private val templateLetters = "אהוי"
    private val vowelClasses = mapOf('A' to "ֲַָ", 'E' to "ֱֵֶ", 'I' to "ִ", 'O' to "ֳׇֹֺ", 'U' to "ֻU")

    fun importedPattern(pointed: String): String = shapeTokens(pointed).joinToString("") { token ->
        val letter = token.first()
        (if (letter in templateLetters) letter else '?').toString() +
            token.drop(1).filter { it in shapeMarks || (letter == 'ו' && it == DAGESH) }
            .ifEmpty { "-" }
    }

    // Each slot carries the letter and dagesh, the vowel and shin dot, and root membership.
    private val patternAlphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
    private val patternVowels = "-U" + shapeMarks.sorted().joinToString("")
    private val patternDots = "-ׁׂ"

    fun templateKey(pattern: String): Long =
        pattern.fold(-3750763034362895579L) { hash, char -> (hash xor char.code.toLong()) * 1099511628211L }

    fun shape(pointed: String, root: String): String {
        val tokens = shapeTokens(pointed)
        val letters = tokens.map { it.first().let { letter -> finalForms[letter] ?: letter } }
        val positions = rootPositions(letters, root)
        return tokens.mapIndexed { index, token ->
            val letter = token.first()
            val marks = token.drop(1)
            val vowel = marks.firstOrNull { it in shapeMarks } ?: if (letter == 'ו' && DAGESH in marks) 'U' else '-'
            val dot = marks.firstOrNull { it == SHIN_DOT || it == SIN_DOT } ?: '-'
            val member = if (positions == null) 'X' else if (index in positions) 'R' else 'N'
            ":" + letterCode(letter, DAGESH in marks) + vowelCode(vowel, dot) + member
        }.joinToString("") + ":"
    }

    private fun rootPositions(letters: List<Char>, root: String): List<Int>? {
        if (root.isEmpty()) return null
        val radicals = root.map { finalForms[it] ?: it }
        val left = ArrayList<Int>(radicals.size)
        var anchor = 0
        for (radical in radicals) {
            while (anchor < letters.size && letters[anchor] != radical) anchor++
            if (anchor == letters.size) return null
            left.add(anchor++)
        }
        anchor = letters.lastIndex
        for (index in radicals.indices.reversed()) {
            while (anchor >= 0 && letters[anchor] != radicals[index]) anchor--
            if (anchor != left[index]) return null
            anchor--
        }
        return left
    }

    fun patternGlob(pattern: String): String? {
        val tokens = shapeTokens(pattern, wildcards = true)
        if (tokens.isEmpty()) return null
        return tokens.joinToString("") { token ->
            if (token == "*") "*" else {
                val letter = token.first()
                val marks = token.drop(1)
                val letters = if (letter == '?') 'א'..'ת' else letter..letter
                val dagesh = when {
                    DAGESH in marks -> listOf(true)
                    '!' in marks -> listOf(false)
                    else -> listOf(false, true)
                }
                val allowed = marks.flatMap { mark ->
                    vowelClasses[mark]?.toList() ?: listOf(mark).filter { it in shapeMarks || it == '-' }
                }.toSet()
                val vowels = when {
                    allowed.isNotEmpty() -> allowed
                    letter == 'ו' && DAGESH in marks -> setOf('U')
                    else -> patternVowels.toSet()
                }
                val dots = marks.filter { it == SHIN_DOT || it == SIN_DOT }.ifEmpty { patternDots }
                val opening = if (letter == '?' && dagesh.size == 2) "?" else globClass(
                    letters.flatMap { value -> dagesh.map { letterCode(value, it) } }
                )
                val ending = if (vowels.size == patternVowels.length && dots == patternDots) "?" else globClass(
                    vowels.flatMap { vowel -> dots.map { dot -> vowelCode(vowel, dot) } }
                )
                val root = if ('^' in marks) 'R' else if ('~' in marks) 'N' else '?'
                ":$opening$ending$root"
            }
        } + ":"
    }

    private fun letterCode(letter: Char, dagesh: Boolean): Char =
        patternAlphabet[(letter - 'א') * 2 + if (dagesh) 1 else 0]

    private fun vowelCode(vowel: Char, dot: Char): Char =
        patternAlphabet[patternVowels.indexOf(vowel) * patternDots.length + patternDots.indexOf(dot)]

    private fun globClass(codes: List<Char>): String =
        if (codes.size == 1) codes.single().toString() else codes.joinToString("", "[", "]")

    private fun shapeTokens(text: String, wildcards: Boolean = false): List<String> {
        val tokens = ArrayList<String>()
        for (symbol in canonical(text)) {
            if (symbol in 'א'..'ת' || (wildcards && (symbol == '?' || symbol == '*'))) {
                tokens.add(symbol.toString())
            } else if (tokens.isNotEmpty() && tokens.last() != "*" &&
                (isMark(symbol) || (wildcards && (symbol in "-!^~" || symbol in vowelClasses)))) {
                tokens[tokens.lastIndex] = tokens.last() + symbol
            }
        }
        return tokens
    }
}
