package il.charuzim.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import il.charuzim.app.AppState
import il.charuzim.app.Filters
import il.charuzim.app.Favorite
import il.charuzim.app.HebrewPhonetics
import il.charuzim.app.Pos
import il.charuzim.app.R
import il.charuzim.app.ResultStress
import il.charuzim.app.RhymeTier
import il.charuzim.app.SearchHit
import il.charuzim.app.SearchMode
import il.charuzim.app.SearchSnapshot
import il.charuzim.app.Tense
import il.charuzim.app.Word
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CharuzimApp(state: AppState) {
    val colors = LocalAppColors.current
    LaunchedEffect(state) { state.loadDictionary() }
    Box(Modifier.fillMaxSize().background(colors.background)) {
        when (state.tab) {
            1 -> FavoritesScreen(state)
            2 -> HistoryScreen(state)
            else -> SearchScreen(state)
        }
        FloatingTabBar(
            selected = state.tab,
            onSelect = { state.tab = it },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

/* ---------------- Search screen ---------------- */

@Composable
private fun SearchScreen(state: AppState) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    var starTarget by remember { mutableStateOf<Word?>(null) }
    var listName by remember { mutableStateOf("") }

    val request = state.request
    val listState = rememberLazyListState()
    val searchActive = request.query.isNotEmpty() ||
        (request.mode == SearchMode.PATTERN && request.pattern.isNotEmpty())
    var page by remember(request) { mutableStateOf(0) }
    var snapshot by remember(request) { mutableStateOf<SearchSnapshot?>(null) }
    var loading by remember(request) { mutableStateOf(false) }

    LaunchedEffect(state.query) {
        val query = state.query
        if (query.isNotBlank()) {
            delay(1200)
            state.store.addHistory(query)
        }
    }
    LaunchedEffect(request.mode) { listState.scrollToItem(0) }
    LaunchedEffect(request, state.lexicon, page) {
        if (!searchActive || state.lexicon == null) return@LaunchedEffect
        val previous = snapshot?.results?.get(request.mode)
        loading = true
        if (page == 0) delay(120)
        val next = state.search(request, if (page == 0) 0 else previous?.hits?.size ?: 0)
        snapshot = if (next != null && previous != null && request.mode != null && page > 0) {
            val result = next.results.getValue(request.mode)
            next.copy(results = mapOf(request.mode to result.copy(hits = previous.hits + result.hits)))
        } else next
        loading = false
    }

    val showResult: (Word) -> Unit = { copyWord(context, display(it, state.showNikud)) }
    val starResult: (Word) -> Unit = { word ->
        if (state.store.isFavorite(word.word)) {
            state.store.removeFavorite(word.word)
        } else {
            starTarget = word
            listName = "מועדפים"
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            state = listState,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item("header") {
                LargeHeader(
                    title = state.mode?.label ?: "חרוזים",
                    subtitle = "חיפוש בעברית, בלי אינטרנט",
                    trailing = {
                        SmallPill(
                            label = if (state.showNikud) "אָ" else "א",
                            selected = state.showNikud,
                            onClick = { state.showNikud = !state.showNikud }
                        )
                    }
                )
            }
            if (state.mode != null) {
                item("overview") {
                    TextButton(onClick = { state.mode = null }) {
                        Text("חזרה לסקירה כללית", fontFamily = Rubik, color = colors.accent)
                    }
                }
            }
            item("search") {
                SearchField(
                    value = state.query,
                    onValueChange = state::updateQuery,
                    onPaste = { clipboard.getText()?.text?.let { state.updateQuery(it.trim()) } },
                    onSubmit = {
                        state.store.addHistory(state.query)
                        keyboard?.hide()
                        focus.clearFocus()
                    }
                )
            }
            item("filters") {
                FilterRow(state.filters, onChange = { state.filters = it }, onReset = state::clearGrammarFilters)
            }
            item("controls") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallPill("הגדרות חיפוש", false) { state.showSearchSettings = true }
                    if (state.mode == null) {
                        SmallPill("תבנית מילה", false) { state.mode = SearchMode.PATTERN }
                    }
                    if (searchActive) {
                        SmallPill(if (state.filters.alphabetical) "לפי א״ב" else "לפי שכיחות", false) {
                            state.filters = state.filters.copy(alphabetical = !state.filters.alphabetical)
                        }
                    }
                }
            }

            val current = snapshot
            if (current != null && request.query.isNotEmpty()) {
                item("tuning") { TuningRow(state, current) }
            }
            if (state.mode == SearchMode.PATTERN) {
                item("pattern") { PatternField(state, current?.template.orEmpty()) }
            }

            when {
                state.dictionaryError -> item("dictionary-error") {
                    Text("טעינת המילון נכשלה", fontFamily = Rubik, color = colors.label)
                }
                state.lexicon == null -> item("dictionary-loading") {
                    Text("המילון נטען…", fontFamily = Rubik, color = colors.secondaryLabel)
                }
                !searchActive && state.mode == null -> item("empty") { LandingContent(state) }
                !searchActive -> Unit
                current == null -> item("loading") {
                    Text("מחפש…", fontFamily = Rubik, color = colors.secondaryLabel)
                }
                request.mode == null -> {
                    current.results.forEach { (category, result) ->
                        item(category.name) {
                            ResultPreview(
                                mode = category,
                                hits = result.hits,
                                state = state,
                                onTap = showResult,
                                onStar = starResult
                            )
                        }
                    }
                }
                else -> {
                    val results = current.results.getValue(request.mode)
                    if (results.hits.isEmpty()) {
                        item("no-results") { NoResults(hasFilters = true, onClear = state::clearGrammarFilters) }
                    } else {
                        items(results.hits) { hit ->
                            Box(Modifier.clip(RoundedCornerShape(16.dp)).background(colors.surface)) {
                                ResultWord(hit, state, showResult, starResult)
                            }
                        }
                        if (results.hasMore) {
                            item("load-more") {
                                TextButton(
                                    enabled = !loading,
                                    onClick = {
                                        loading = true
                                        page += 1
                                    }
                                ) {
                                    Text(if (loading) "טוען…" else "טען עוד תוצאות", fontFamily = Rubik)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (state.showSearchSettings) SearchSettings(state)

    val target = starTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { starTarget = null },
            title = { Text("שמירה במועדפים", fontFamily = Rubik, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("לאיזו רשימה להוסיף את „${target.word}”?", fontFamily = Rubik, fontSize = 15.sp)
                    Spacer(Modifier.height(12.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.background)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        BasicTextField(
                            value = listName,
                            onValueChange = { listName = it },
                            singleLine = true,
                            textStyle = TextStyle(fontFamily = Rubik, fontSize = 16.sp, color = colors.label)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    state.store.addFavorite(target.word, listName)
                    starTarget = null
                }) { Text("שמור", fontFamily = Rubik) }
            },
            dismissButton = {
                TextButton(onClick = { starTarget = null }) { Text("ביטול", fontFamily = Rubik) }
            },
            containerColor = colors.surface
        )
    }
}

@Composable
private fun LargeHeader(
    title: String,
    subtitle: String,
    trailing: @Composable () -> Unit = {}
) {
    val colors = LocalAppColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(title, fontFamily = Rubik, fontWeight = FontWeight.Bold, fontSize = 34.sp, color = colors.label)
            Text(subtitle, fontFamily = Rubik, fontSize = 15.sp, color = colors.secondaryLabel)
        }
        trailing()
    }
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onPaste: () -> Unit,
    onSubmit: () -> Unit
) {
    val colors = LocalAppColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(25.dp))
            .background(colors.surface)
            .border(0.5.dp, colors.separator, RoundedCornerShape(25.dp))
            .padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, null, tint = colors.tertiaryLabel, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(9.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text("חפשו מילה לחרוז…", fontFamily = Rubik, fontSize = 17.sp, color = colors.tertiaryLabel)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(fontFamily = Rubik, fontSize = 17.sp, color = colors.label),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) {
            Icon(
                Icons.Rounded.Close,
                "ניקוי",
                tint = colors.tertiaryLabel,
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable { onValueChange("") }
                    .padding(7.dp)
            )
        }
        Box(
            Modifier
                .clip(RoundedCornerShape(18.dp))
                .clickable { onPaste() }
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text("הדבק", fontFamily = Rubik, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.accent)
        }
    }
}

@Composable
private fun FilterRow(filters: Filters, onChange: (Filters) -> Unit, onReset: () -> Unit) {
    val anyFilter = filters.syllables != 0 || filters.pos != null || filters.gender != null || filters.plural != null ||
        filters.person != null || filters.tense != null || filters.construct != null ||
        filters.suffix.isNotBlank() || filters.semantic.isNotBlank()
    val chips = buildList {
        add(Triple("הכול", !anyFilter, onReset))
        add(Triple("הברה 1", filters.syllables == 1) { onChange(toggleSyllables(filters, 1)) })
        add(Triple("2 הברות", filters.syllables == 2) { onChange(toggleSyllables(filters, 2)) })
        add(Triple("3 הברות", filters.syllables == 3) { onChange(toggleSyllables(filters, 3)) })
        add(Triple("4+ הברות", filters.syllables == 4) { onChange(toggleSyllables(filters, 4)) })
        add(Triple("שם עצם", filters.pos == Pos.NOUN) { onChange(togglePos(filters, Pos.NOUN)) })
        add(Triple("פועל", filters.pos == Pos.VERB) { onChange(togglePos(filters, Pos.VERB)) })
        add(Triple("שם תואר", filters.pos == Pos.ADJECTIVE) { onChange(togglePos(filters, Pos.ADJECTIVE)) })
        add(Triple("תואר הפועל", filters.pos == Pos.ADVERB) { onChange(togglePos(filters, Pos.ADVERB)) })
        add(Triple("זכר", filters.gender == 'm') { onChange(toggleGender(filters, 'm')) })
        add(Triple("נקבה", filters.gender == 'f') { onChange(toggleGender(filters, 'f')) })
        add(Triple("יחיד", filters.plural == false) { onChange(togglePlural(filters, false)) })
        add(Triple("רבים", filters.plural == true) { onChange(togglePlural(filters, true)) })
    }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(chips) { chip ->
            SmallPill(label = chip.first, selected = chip.second, onClick = chip.third)
        }
    }
}

private fun toggleSyllables(filters: Filters, value: Int): Filters =
    filters.copy(syllables = if (filters.syllables == value) 0 else value)

private fun togglePos(filters: Filters, value: Pos): Filters =
    filters.copy(pos = if (filters.pos == value) null else value)

private fun toggleGender(filters: Filters, value: Char): Filters =
    filters.copy(gender = if (filters.gender == value) null else value)

private fun togglePlural(filters: Filters, value: Boolean): Filters =
    filters.copy(plural = if (filters.plural == value) null else value)

@Composable
private fun SmallPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    Box(
        Modifier
            .clip(CircleShape)
            .then(if (selected) Modifier else Modifier.border(0.5.dp, colors.separator, CircleShape))
            .background(if (selected) colors.accent else colors.surface)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            label,
            fontFamily = Rubik,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) Color.White else colors.label
        )
    }
}

@Composable
private fun TuningRow(state: AppState, snapshot: SearchSnapshot) {
    val colors = LocalAppColors.current
    val known = snapshot.pronunciations.words
    if (known.size < 2 && (snapshot.reading?.syllables ?: 0) < 2 && !snapshot.pronunciations.guessed) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (known.size > 1) {
            SectionTitle("בחירת הגייה")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(known) { index, word ->
                    SmallPill(word.word, index == state.request.readingIndex) { state.selectReading(index) }
                }
            }
        }
        val reading = snapshot.reading
        if (reading != null && reading.syllables > 1) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("הטעמת החיפוש", fontFamily = Rubik, fontSize = 13.sp, color = colors.secondaryLabel)
                SmallPill("מלרע", reading.stress == 0) { state.setStress(0) }
                SmallPill("מלעיל", reading.stress > 0) { state.setStress(1) }
            }
        }
        if (snapshot.pronunciations.guessed) {
            Text("ההגייה משוערת. אפשר להוסיף ניקוד לחיפוש.", fontFamily = Rubik, fontSize = 12.sp,
                color = colors.secondaryLabel)
        }
    }
}

@Composable
private fun ResultPreview(
    mode: SearchMode,
    hits: List<SearchHit>,
    state: AppState,
    onTap: (Word) -> Unit,
    onStar: (Word) -> Unit
) {
    val colors = LocalAppColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionTitle(mode.label)
        if (hits.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.surface)) {
                hits.forEachIndexed { index, hit ->
                    ResultWord(hit, state, onTap, onStar)
                    if (index != hits.lastIndex) {
                        HorizontalDivider(Modifier.padding(start = 16.dp), 0.5.dp, colors.separator)
                    }
                }
            }
        } else {
            Text("אין התאמות", fontFamily = Rubik, fontSize = 14.sp, color = colors.secondaryLabel)
        }
        if (hits.isNotEmpty() || mode == SearchMode.PATTERN) {
            TextButton(onClick = { state.mode = mode }) {
                Text(if (hits.isEmpty()) "עריכת תבנית" else "הצג עוד", fontFamily = Rubik, color = colors.accent)
            }
        }
    }
}

@Composable
private fun ResultWord(hit: SearchHit, state: AppState, onTap: (Word) -> Unit, onStar: (Word) -> Unit) {
    WordRow(
        word = hit.word,
        display = display(hit.word, state.showNikud),
        tier = hit.tier,
        favorite = state.store.isFavorite(hit.word.word),
        onTap = { onTap(hit.word) },
        onStar = { onStar(hit.word) }
    )
}

@Composable
private fun PatternField(state: AppState, template: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = state.pattern,
            onValueChange = { state.pattern = it.take(96) },
            label = { Text("אותיות וניקוד", fontFamily = Rubik) },
            placeholder = { Text(template, fontFamily = Rubik) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (template.isNotEmpty()) {
            SmallPill("ייבוא ממילת החיפוש", false) { state.pattern = template }
        }
        Text("? לאות אחת · * לרצף. אפשר לצרף כמה סימני ניקוד לאותו מקום.",
            fontFamily = Rubik, fontSize = 13.sp, color = LocalAppColors.current.secondaryLabel)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf(
                "?" to "?", "*" to "*", "אות שורשית" to "^", "לא שורשית" to "~",
                "ללא ניקוד" to "-", "ללא דגש" to "!", "דגש" to "ּ",
                "אַ" to "ַ", "אָ" to "ָ", "אֶ" to "ֶ", "אֵ" to "ֵ", "אִ" to "ִ",
                "אֹ" to "ֹ", "אֻ" to "ֻ", "אְ" to "ְ",
                "A" to "A", "E" to "E", "I" to "I", "O" to "O", "U" to "U"
            )) { (label, token) ->
                SmallPill(label, false) { if (state.pattern.length < 96) state.pattern += token }
            }
        }
    }
}

@Composable
private fun SearchSettings(state: AppState) {
    var draft by remember { mutableStateOf(state.filters) }
    AlertDialog(
        onDismissRequest = { state.showSearchSettings = false },
        title = { Text("הגדרות חיפוש", fontFamily = Rubik) },
        text = {
            Column(Modifier.heightIn(max = 490.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionTitle("דיוק")
                SmallPill("חרוזי שור וחמור", draft.looseRhyme) {
                    draft = draft.copy(looseRhyme = !draft.looseRhyme)
                }
                SmallPill("דמיון פונטי", draft.phoneticSimilarity) {
                    draft = draft.copy(phoneticSimilarity = !draft.phoneticSimilarity)
                }
                SmallPill("כלול שמות פרטיים", draft.names) { draft = draft.copy(names = !draft.names) }
                SmallPill("אליטרציה עם תנועה ראשונה", draft.alliterationVowel) {
                    draft = draft.copy(alliterationVowel = !draft.alliterationVowel)
                }
                SectionTitle("עיצורים משותפים במצלול")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf(1, 2, 3)) { minimum ->
                        SmallPill(minimum.toString(), draft.soundMinimum == minimum) {
                            draft = draft.copy(soundMinimum = minimum)
                        }
                    }
                }
                SectionTitle("הטעמת התוצאות")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ResultStress.entries) { stress ->
                        SmallPill(stress.label, draft.stress == stress) { draft = draft.copy(stress = stress) }
                    }
                }
                OutlinedTextField(
                    value = draft.semantic, onValueChange = { draft = draft.copy(semantic = it.take(96)) },
                    label = { Text("מילים משדה סמנטי", fontFamily = Rubik) }, singleLine = true
                )
                OutlinedTextField(
                    value = draft.suffix, onValueChange = { draft = draft.copy(suffix = it.take(24)) },
                    label = { Text("סיומת בכתיב", fontFamily = Rubik) }, singleLine = true
                )
                SectionTitle("גוף")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(listOf("ראשון", "שני", "שלישי")) { index, label ->
                        val person = index + 1
                        SmallPill(label, draft.person == person) {
                            draft = draft.copy(person = if (draft.person == person) null else person)
                        }
                    }
                }
                SectionTitle("זמן")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(Tense.entries) { tense ->
                        SmallPill(tense.label, draft.tense == tense) {
                            draft = draft.copy(tense = if (draft.tense == tense) null else tense)
                        }
                    }
                }
                SectionTitle("סמיכות")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf(true, false)) { construct ->
                        SmallPill(if (construct) "נסמך" else "נפרד", draft.construct == construct) {
                            draft = draft.copy(construct = if (draft.construct == construct) null else construct)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                state.filters = draft
                state.showSearchSettings = false
            }) { Text("החל", fontFamily = Rubik) }
        },
        dismissButton = {
            TextButton(onClick = { state.showSearchSettings = false }) { Text("ביטול", fontFamily = Rubik) }
        }
    )
}

@Composable
private fun WordRow(
    word: Word,
    display: String,
    tier: RhymeTier?,
    favorite: Boolean,
    onTap: () -> Unit,
    onStar: () -> Unit
) {
    val colors = LocalAppColors.current
    val noRipple = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(interactionSource = noRipple, indication = null) { onTap() }
            .padding(start = 16.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                display,
                fontFamily = Rubik,
                fontWeight = FontWeight.Medium,
                fontSize = 21.sp,
                color = colors.label
            )
            Spacer(Modifier.height(2.dp))
            Text(
                meta(word, tier),
                fontFamily = Rubik,
                fontSize = 12.sp,
                color = colors.secondaryLabel,
                maxLines = 1
            )
        }
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable { onStar() },
            contentAlignment = Alignment.Center
        ) {
            if (favorite) {
                Icon(Icons.Rounded.Star, "הסרה מהמועדפים", Modifier.size(20.dp), tint = colors.accent)
            } else {
                Icon(painterResource(R.drawable.ic_star_outline), "שמירה במועדפים", Modifier.size(20.dp), tint = colors.tertiaryLabel)
            }
        }
    }
}

private fun meta(word: Word, tier: RhymeTier?): String {
    val parts = mutableListOf<String>()
    tier?.let { parts.add(it.label) }
    if (word.pos != Pos.OTHER) parts.add(word.pos.label)
    when (word.gender) {
        'm' -> parts.add("זכר")
        'f' -> parts.add("נקבה")
    }
    when (word.number) {
        1 -> parts.add("יחיד")
        2 -> parts.add("רבים")
        3 -> parts.add("זוגי")
    }
    parts.add(if (word.syllables == 1) "הברה אחת" else "${word.syllables} הברות")
    return parts.joinToString(" · ")
}

private fun display(word: Word, showNikud: Boolean): String =
    if (showNikud) word.word else word.unpointed

@Composable
private fun LandingContent(state: AppState) {
    val colors = LocalAppColors.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (state.store.history.isNotEmpty()) {
            SectionTitle("חיפושים אחרונים")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.store.history) { query ->
                    SmallPill(query, false) { state.updateQuery(query) }
                }
            }
        }
        SectionTitle("איך זה עובד")
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surface)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HintRow("1", "כתבו מילה. החיפוש עובד לפי צליל, לא לפי אותיות.")
            HintRow("2", "בחרו סינון לפי הברות, חלק דיבר, מין ומספר.")
            HintRow("3", "הקישו על מילה כדי להעתיק אותה, או על הכוכב כדי לשמור.")
        }
        if (state.store.favorites.isNotEmpty()) {
            SectionTitle("מועדפים")
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface)
            ) {
                state.store.favorites.take(4).forEachIndexed { index, fav ->
                    Text(
                        HebrewPhonetics.stripNiqqud(fav.word),
                        fontFamily = Rubik,
                        fontSize = 17.sp,
                        color = colors.label,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { state.updateQuery(fav.word) }
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                    if (index != minOf(3, state.store.favorites.lastIndex)) {
                        HorizontalDivider(Modifier.padding(start = 16.dp), 0.5.dp, colors.separator)
                    }
                }
            }
        }
    }
}

@Composable
private fun HintRow(number: String, text: String) {
    val colors = LocalAppColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(colors.accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Text(number, fontFamily = Rubik, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.accent)
        }
        Text(text, fontFamily = Rubik, fontSize = 14.sp, color = colors.label, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun SectionTitle(text: String) {
    val colors = LocalAppColors.current
    Text(
        text,
        fontFamily = Rubik,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        color = colors.secondaryLabel,
        modifier = Modifier.padding(start = 4.dp)
    )
}

@Composable
private fun NoResults(hasFilters: Boolean, onClear: () -> Unit) {
    val colors = LocalAppColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surface)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("לא נמצאו התאמות", fontFamily = Rubik, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = colors.label)
        Text(
            if (hasFilters) "אפשר להסיר את הסינון ולנסות שוב." else "נסו מילה אחרת, או מלעיל במקום מלרע.",
            fontFamily = Rubik,
            fontSize = 14.sp,
            color = colors.secondaryLabel
        )
        if (hasFilters) {
            Text(
                "נקה סינון",
                fontFamily = Rubik,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = colors.accent,
                modifier = Modifier.clickable { onClear() }
            )
        }
    }
}

/* ---------------- Favorites ---------------- */

@Composable
private fun FavoritesScreen(state: AppState) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val favorites = state.store.favorites
    val scope = rememberCoroutineScope()
    var pendingDocument by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDeletion by rememberSaveable { mutableStateOf<String?>(null) }
    val saveList = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val content = pendingDocument
        pendingDocument = null
        if (uri != null && content != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    try {
                        val stream = context.contentResolver.openOutputStream(uri) ?: return@withContext false
                        stream.bufferedWriter(Charsets.UTF_8).use { it.write(content) }
                        true
                    } catch (error: IOException) {
                        false
                    } catch (error: SecurityException) {
                        false
                    }
                }
                Toast.makeText(context, if (saved) "הרשימה נשמרה" else "שמירת הרשימה נכשלה", Toast.LENGTH_SHORT).show()
            }
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item { LargeHeader("מועדפים", "החרוזים ששמרתם, לפי רשימה") }
            if (favorites.isEmpty()) {
                item { EmptyCard("עוד לא שמרתם חרוזים.\nהקישו על הכוכב ליד מילה כדי לשמור אותה.") }
            } else {
                favorites.groupBy { it.list }.forEach { (list, words) ->
                    item("list-$list") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionTitle(list)
                            val content = words.joinToString("\n", postfix = "\n") {
                                if (state.showNikud) it.word else HebrewPhonetics.stripNiqqud(it.word)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                SmallPill("העתקה", false) { copyWord(context, content) }
                                SmallPill("ייצוא", false) {
                                    pendingDocument = content
                                    saveList.launch(list.replace('/', '_') + ".txt")
                                }
                                SmallPill("מחיקה", false) { pendingDeletion = list }
                            }
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(colors.surface)
                            ) {
                                words.forEachIndexed { index, fav ->
                                    FavoriteRow(
                                        favorite = fav,
                                        showNikud = state.showNikud,
                                        onClick = { copyWord(context, if (state.showNikud) fav.word else HebrewPhonetics.stripNiqqud(fav.word)) },
                                        onRemove = { state.store.removeFavorite(fav.word) }
                                    )
                                    if (index != words.lastIndex) {
                                        HorizontalDivider(Modifier.padding(start = 16.dp), 0.5.dp, colors.separator)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    val listToDelete = pendingDeletion
    if (listToDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDeletion = null },
            title = { Text("מחיקת הרשימה", fontFamily = Rubik) },
            text = { Text("למחוק את כל המילים ברשימה „$listToDelete”?", fontFamily = Rubik) },
            confirmButton = {
                TextButton(onClick = {
                    state.store.removeFavoriteList(listToDelete)
                    pendingDeletion = null
                }) { Text("מחיקה", fontFamily = Rubik) }
            },
            dismissButton = { TextButton(onClick = { pendingDeletion = null }) { Text("ביטול", fontFamily = Rubik) } }
        )
    }
}

@Composable
private fun FavoriteRow(favorite: Favorite, showNikud: Boolean, onClick: () -> Unit, onRemove: () -> Unit) {
    val colors = LocalAppColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            if (showNikud) favorite.word else HebrewPhonetics.stripNiqqud(favorite.word),
            fontFamily = Rubik,
            fontWeight = FontWeight.Medium,
            fontSize = 20.sp,
            color = colors.label,
            modifier = Modifier.weight(1f)
        )
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable { onRemove() },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Star, "הסרה", tint = colors.accent, modifier = Modifier.size(20.dp))
        }
    }
}

/* ---------------- History ---------------- */

@Composable
private fun HistoryScreen(state: AppState) {
    val colors = LocalAppColors.current
    val history = state.store.history
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item { LargeHeader("היסטוריה", "המילים האחרונות שחיפשתם") }
            if (history.isEmpty()) {
                item { EmptyCard("עוד אין חיפושים.\nכתבו מילה במסך החיפוש.") }
            } else {
                item {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.surface)
                    ) {
                        history.forEachIndexed { index, query ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        state.updateQuery(query)
                                        state.tab = 0
                                    }
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.DateRange, null, tint = colors.tertiaryLabel, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    query,
                                    fontFamily = Rubik,
                                    fontSize = 17.sp,
                                    color = colors.label,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (index != history.lastIndex) {
                                HorizontalDivider(Modifier.padding(start = 42.dp), 0.5.dp, colors.separator)
                            }
                        }
                    }
                }
                item {
                    Text(
                        "נקה היסטוריה",
                        fontFamily = Rubik,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFFFF3B30),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.surface)
                            .clickable { state.store.clearHistory() }
                            .padding(vertical = 14.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyCard(text: String) {
    val colors = LocalAppColors.current
    Text(
        text,
        fontFamily = Rubik,
        fontSize = 15.sp,
        color = colors.secondaryLabel,
        lineHeight = 22.sp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surface)
            .padding(20.dp)
    )
}

/* ---------------- Tab bar ---------------- */

@Composable
private fun FloatingTabBar(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalAppColors.current
    val items = listOf(
        Triple("חיפוש", Icons.Rounded.Search, 0),
        Triple("מועדפים", Icons.Rounded.Favorite, 1),
        Triple("היסטוריה", Icons.Rounded.DateRange, 2)
    )
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .shadow(18.dp, RoundedCornerShape(30.dp), ambientColor = colors.shadow, spotColor = colors.shadow)
                .clip(RoundedCornerShape(30.dp))
                .background(colors.tabBar)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (label, icon, index) ->
                val active = index == selected
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(if (active) colors.accentSoft else Color.Transparent)
                        .clickable { onSelect(index) }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        icon,
                        label,
                        tint = if (active) colors.accent else colors.secondaryLabel,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        label,
                        fontFamily = Rubik,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                        color = if (active) colors.accent else colors.secondaryLabel
                    )
                }
            }
        }
    }
}

private fun copyWord(context: Context, text: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    manager.setPrimaryClip(ClipData.newPlainText("חרוז", text))
    Toast.makeText(context, "הועתק ללוח", Toast.LENGTH_SHORT).show()
}
