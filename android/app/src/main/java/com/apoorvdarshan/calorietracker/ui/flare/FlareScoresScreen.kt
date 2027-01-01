package com.apoorvdarshan.calorietracker.ui.flare

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.models.AutoimmuneCondition
import com.apoorvdarshan.calorietracker.models.ConditionSymptomTag
import com.apoorvdarshan.calorietracker.models.Promis29
import com.apoorvdarshan.calorietracker.models.PromisEntry
import com.apoorvdarshan.calorietracker.models.Rapid3
import com.apoorvdarshan.calorietracker.models.Rapid3Entry
import com.apoorvdarshan.calorietracker.models.SymptomCheckIn
import com.apoorvdarshan.calorietracker.models.VoiceCheckInParser
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.NoteDictationBar
import com.apoorvdarshan.calorietracker.ui.components.rememberNoteDictation
import com.apoorvdarshan.calorietracker.ui.navigation.BottomNavScrollPadding
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val stamp = DateTimeFormatter.ofPattern("MMM d, HH:mm").withZone(ZoneId.systemDefault())

/**
 * Flare & Scores: the 15-second daily check-in, the RAPID3 and PROMIS-29 questionnaires, and the
 * Flare Mode switch. In Flare Mode every control is at least 64 dp tall (the standard is 48 dp)
 * and the app theme turns to the low-glare dark one.
 */
@Composable
fun FlareScoresScreen(container: AppContainer) {
    var showRadar by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        container.navigator.triggerRadarRequested.collect { requested ->
            if (requested) {
                showRadar = true
                container.navigator.triggerRadarRequested.value = false
            }
        }
    }
    if (showRadar) {
        BackHandler { showRadar = false }
        TriggerRadarScreen(container) { showRadar = false }
    } else {
        FlareScoresMain(container) { showRadar = true }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlareScoresMain(container: AppContainer, onOpenRadar: () -> Unit) {
    val repo = container.symptomRepository
    val scope = rememberCoroutineScope()
    val flareMode by repo.flareMode.collectAsState(initial = false)
    val condition by repo.condition.collectAsState(initial = null)
    val checkIns by repo.checkIns.collectAsState(initial = emptyList())
    val rapid3 by repo.rapid3.collectAsState(initial = emptyList())
    val promis by repo.promis.collectAsState(initial = emptyList())
    val target = if (flareMode) FlareTargetFlare else FlareTargetNormal

    var pain by rememberSaveable { mutableIntStateOf(0) }
    var fatigue by rememberSaveable { mutableIntStateOf(0) }
    var gut by rememberSaveable { mutableIntStateOf(0) }
    var crpText by rememberSaveable { mutableStateOf("") }
    var esrText by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var selectedTags by rememberSaveable { mutableStateOf(emptyList<String>()) }

    fun saveCheckIn(p: Int, f: Int, g: Int, crp: String, esr: String) {
        // Only the active condition's tags are kept, in the order they are offered.
        val tags = condition?.symptomTags.orEmpty().map { it.key }.filter { it in selectedTags }
        selectedTags = emptyList()
        scope.launch {
            repo.addCheckIn(
                SymptomCheckIn(
                    jointPain = p, fatigue = f, gutSymptoms = g,
                    crpMgL = crp.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 },
                    esrMmHr = esr.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 },
                    conditionTags = tags
                )
            )
            status = "Check-in saved"
        }
    }

    var spoken by remember { mutableStateOf("") }
    val dictation = rememberNoteDictation(container, spoken) { spoken = it }
    LaunchedEffect(spoken) {
        if (spoken.isBlank()) return@LaunchedEffect
        val heard = VoiceCheckInParser.parse(spoken)
        spoken = ""
        heard.jointPain?.let { pain = it }
        heard.fatigue?.let { fatigue = it }
        heard.gut?.let { gut = it }
        val complete = heard.jointPain != null && heard.fatigue != null && heard.gut != null
        status = when {
            heard.isEmpty -> "Did not hear scores. Say for example: pain 6, fatigue 7, gut 2."
            complete && flareMode -> "Heard pain ${heard.jointPain}, fatigue ${heard.fatigue}, gut ${heard.gut}. Saved."
            else -> "Heard your scores. Check them and tap Save."
        }
        if (complete && flareMode) saveCheckIn(heard.jointPain!!, heard.fatigue!!, heard.gut!!, crpText, esrText)
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().testTag("flare.list"),
        contentPadding = PaddingValues(
            start = AppLayout.SideMargin, end = AppLayout.SideMargin, top = 12.dp, bottom = BottomNavScrollPadding
        ),
        verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing)
    ) {
        item { Text("Flare & Scores", fontSize = 28.sp, fontWeight = FontWeight.Bold) }

        item {
            SectionCard {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = target),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Flare Mode", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Low-glare dark theme, larger buttons and voice check-in",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = flareMode,
                        onCheckedChange = { scope.launch { repo.setFlareMode(it) } },
                        modifier = Modifier.semantics { contentDescription = "Flare Mode" }
                    )
                }
            }
        }

        item {
            ConditionRow(condition, target) { picked -> scope.launch { repo.setCondition(picked) } }
        }
        item {
            SectionCard {
                Text("Trigger Radar", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "See which foods came 24 to 72 hours before your flares.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Button(
                    onClick = onOpenRadar,
                    modifier = Modifier.fillMaxWidth().heightIn(min = target),
                    shape = RoundedCornerShape(AppLayout.ButtonCorner)
                ) { Text("Open Trigger Radar", fontSize = 18.sp) }
            }
        }

        item { BiometricsCard(container, target) }

        item {
            SectionCard {
                Text("Daily flare check-in", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Button(
                    onClick = { dictation.start() },
                    enabled = !dictation.busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = target),
                    shape = RoundedCornerShape(AppLayout.ButtonCorner)
                ) { Text("Voice check-in", fontSize = 18.sp) }
                if (dictation.busy) NoteDictationBar(dictation)
                ScoreSlider("Joint pain", pain, target, flareAt = SymptomCheckIn.FLARE_PAIN) { pain = it }
                ScoreSlider("Fatigue", fatigue, target) { fatigue = it }
                ScoreSlider("Gut symptoms", gut, target) { gut = it }
                condition?.let { active ->
                    Text("${active.label} symptoms today", fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        active.symptomTags.forEach { tag ->
                            val on = tag.key in selectedTags
                            FilterChip(
                                selected = on,
                                onClick = { selectedTags = if (on) selectedTags - tag.key else selectedTags + tag.key },
                                label = { Text(tag.label, fontSize = 16.sp) },
                                modifier = Modifier.heightIn(min = target).testTag("flare.tag.${tag.key}")
                            )
                        }
                    }
                }
                Text("Biomarkers (optional)", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = crpText,
                        onValueChange = { crpText = it },
                        label = { Text("CRP mg/L") },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).heightIn(min = target)
                    )
                    OutlinedTextField(
                        value = esrText,
                        onValueChange = { esrText = it },
                        label = { Text("ESR mm/hr") },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).heightIn(min = target)
                    )
                }
                Button(
                    onClick = {
                        saveCheckIn(pain, fatigue, gut, crpText, esrText)
                        crpText = ""
                        esrText = ""
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = target),
                    shape = RoundedCornerShape(AppLayout.ButtonCorner)
                ) { Text("Save check-in", fontSize = 18.sp) }
                status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                checkIns.lastOrNull()?.let { last ->
                    Text(
                        "Last: ${stamp.format(last.timestamp)}  pain ${last.jointPain}, fatigue ${last.fatigue}, gut ${last.gutSymptoms}" +
                            (if (last.isPainFlare) "  (flare day)" else "") +
                            last.conditionTags.mapNotNull { ConditionSymptomTag.fromKey(it)?.label }
                                .takeIf { it.isNotEmpty() }?.joinToString(", ", prefix = "  ").orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item { Rapid3Card(rapid3, target) { entry -> scope.launch { repo.addRapid3(entry) } } }
        item { PromisCard(promis, target) { entry -> scope.launch { repo.addPromis(entry) } } }
    }
}

private val FlareTargetNormal = 48.dp
private val FlareTargetFlare = 64.dp

/** The Flare Mode amber with near-black text, about 11:1 contrast. */
private val FlareBadgeAmber = Color(0xFFFFB454)
private val FlareBadgeInk = Color(0xFF111111)

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(AppLayout.CardCorner),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(AppLayout.CardPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) { content() }
    }
}

/**
 * A 0-10 slider with minus and plus buttons, for a hand that cannot drag a thumb precisely.
 * With [flareAt], a value at or above it shows as an amber "Flare day" badge straight away.
 */
@Composable
internal fun ScoreSlider(label: String, value: Int, target: Dp, flareAt: Int? = null, onChange: (Int) -> Unit) {
    val flare = flareAt != null && value >= flareAt
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 17.sp)
            val reading = if (flareAt != null) SymptomCheckIn.painReading(value, flareAt) else "$value / 10"
            if (flare) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = FlareBadgeAmber,
                    modifier = Modifier.testTag("flare.painBadge").semantics { liveRegion = LiveRegionMode.Polite }
                ) {
                    Text(
                        reading,
                        Modifier.padding(horizontal = 12.dp, vertical = 4.dp).testTag("flare.score.$label"),
                        fontSize = 20.sp, fontWeight = FontWeight.Bold, color = FlareBadgeInk
                    )
                }
            } else {
                Text(reading, Modifier.testTag("flare.score.$label"), fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FilledTonalIconButton(
                onClick = { onChange((value - 1).coerceAtLeast(0)) },
                modifier = Modifier.size(target).semantics { contentDescription = "Decrease $label" }
            ) { Text("-", fontSize = 24.sp, fontWeight = FontWeight.Bold) }
            Slider(
                value = value.toFloat(),
                onValueChange = { onChange(it.roundToInt().coerceIn(0, 10)) },
                valueRange = 0f..10f,
                steps = 9,
                modifier = Modifier.weight(1f).heightIn(min = target).semantics { contentDescription = "$label, 0 to 10" }
            )
            FilledTonalIconButton(
                onClick = { onChange((value + 1).coerceAtMost(10)) },
                modifier = Modifier.size(target).semantics { contentDescription = "Increase $label" }
            ) { Text("+", fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Rapid3Card(history: List<Rapid3Entry>, target: Dp, onSave: (Rapid3Entry) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val items = remember { mutableStateListOf(*Array(Rapid3.FUNCTION_ITEM_COUNT) { 0 }) }
    var pain by rememberSaveable { mutableIntStateOf(0) }
    var global by rememberSaveable { mutableIntStateOf(0) }
    val function = Rapid3.functionScore(items.toList())
    val live = Rapid3.score(function, pain.toDouble(), global.toDouble())
    SectionCard {
        Text("RAPID3", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        history.lastOrNull()?.let {
            Text(
                "Last: ${it.score} / 30, ${it.category.label}${if (it.isFlare) " (flare)" else ""}  ${stamp.format(it.timestamp)}",
                style = MaterialTheme.typography.bodyMedium
            )
        } ?: Text("No RAPID3 yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.fillMaxWidth().heightIn(min = target)
        ) { Text(if (expanded) "Hide questionnaire" else "Fill in RAPID3", fontSize = 16.sp) }
        if (expanded) {
            Text(
                "How hard is each activity today? 0 = no difficulty, 1 = some, 2 = much, 3 = unable.",
                style = MaterialTheme.typography.bodySmall
            )
            Rapid3.functionItems.forEachIndexed { index, text ->
                Text(text, fontSize = 15.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (0..Rapid3.FUNCTION_ITEM_MAX).forEach { answer ->
                        FilterChip(
                            selected = items[index] == answer,
                            onClick = { items[index] = answer },
                            label = { Text("$answer", fontSize = 16.sp) },
                            modifier = Modifier.weight(1f).heightIn(min = target).testTag("rapid3.item.$index.$answer")
                        )
                    }
                }
            }
            ScoreSlider("Pain today", pain, target) { pain = it }
            ScoreSlider("Overall, how are you doing? (0 = very well, 10 = very badly)", global, target) { global = it }
            Text(
                "Function $function + pain $pain + global $global = $live / 30 (${Rapid3.category(live).label})",
                fontWeight = FontWeight.SemiBold
            )
            Button(
                onClick = { onSave(Rapid3.entry(items.toList(), pain.toDouble(), global.toDouble())) },
                modifier = Modifier.fillMaxWidth().heightIn(min = target),
                shape = RoundedCornerShape(AppLayout.ButtonCorner)
            ) { Text("Save RAPID3", fontSize = 18.sp) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PromisCard(history: List<PromisEntry>, target: Dp, onSave: (PromisEntry) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val answers = remember { mutableStateMapOf<Pair<Promis29.Domain, Int>, Int>() }
    var painIntensity by rememberSaveable { mutableIntStateOf(0) }
    val total = Promis29.Domain.entries.size * Promis29.ITEMS_PER_DOMAIN
    val latest = history.lastOrNull()
    val previous = history.getOrNull(history.size - 2)
    SectionCard {
        Text("PROMIS-29 profile", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        if (latest == null) {
            Text("No PROMIS-29 yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text(stamp.format(latest.timestamp), style = MaterialTheme.typography.bodySmall)
            Promis29.Domain.entries.forEach { domain ->
                val t = latest.tScores[domain.name] ?: return@forEach
                val before = previous?.tScores?.get(domain.name)
                val change = before?.let { Promis29.worsening(domain, it, t) }
                val flagged = before != null && Promis29.isMeaningfulWorsening(domain, before, t)
                Row(Modifier.fillMaxWidth().testTag("promis.t.${domain.name}")) {
                    Text(domain.label, Modifier.weight(1f))
                    Text(
                        "T $t" + if (flagged) "  worse by ${"%.1f".format(change)}: meaningful" else "",
                        fontWeight = if (flagged) FontWeight.Bold else FontWeight.Normal,
                        color = if (flagged) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Text(
                "T-scores are estimated from a linear approximation, 50 is the population average. " +
                    "A worsening of ${Promis29.MEANINGFUL_CHANGE.toInt()} points or more is flagged.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        OutlinedButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.fillMaxWidth().heightIn(min = target)
        ) { Text(if (expanded) "Hide questionnaire" else "Fill in PROMIS-29", fontSize = 16.sp) }
        if (expanded) {
            Text("Answer for the past 7 days. Each item is 1 to 5.", style = MaterialTheme.typography.bodySmall)
            Promis29.Domain.entries.forEach { domain ->
                Text(domain.label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(scaleHint(domain), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                domain.items.forEachIndexed { index, text ->
                    Text(text, fontSize = 15.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (Promis29.ITEM_MIN..Promis29.ITEM_MAX).forEach { answer ->
                            FilterChip(
                                selected = answers[domain to index] == answer,
                                onClick = { answers[domain to index] = answer },
                                label = { Text("$answer", fontSize = 16.sp) },
                                modifier = Modifier.weight(1f).heightIn(min = target).testTag("promis.${domain.name}.$index.$answer")
                            )
                        }
                    }
                }
            }
            ScoreSlider("Pain intensity (0 = none, 10 = worst)", painIntensity, target) { painIntensity = it }
            Text("${answers.size} of $total answered")
            Button(
                onClick = {
                    val byDomain = Promis29.Domain.entries.associateWith { domain ->
                        (0 until Promis29.ITEMS_PER_DOMAIN).map { answers.getValue(domain to it) }
                    }
                    onSave(Promis29.entry(byDomain, painIntensity))
                    answers.clear()
                    painIntensity = 0
                    expanded = false
                },
                enabled = answers.size == total,
                modifier = Modifier.fillMaxWidth().heightIn(min = target),
                shape = RoundedCornerShape(AppLayout.ButtonCorner)
            ) { Text("Save PROMIS-29", fontSize = 18.sp) }
        }
    }
}

private fun scaleHint(domain: Promis29.Domain): String = when (domain) {
    Promis29.Domain.PHYSICAL_FUNCTION -> "1 = Unable to do, 5 = Without any difficulty"
    Promis29.Domain.ANXIETY, Promis29.Domain.DEPRESSION, Promis29.Domain.FATIGUE -> "1 = Never, 5 = Always"
    Promis29.Domain.SLEEP_DISTURBANCE -> "1 = Not at all (or very poor), 5 = Very much (or very good)"
    Promis29.Domain.SOCIAL_ROLES -> "1 = Always, 5 = Never"
    Promis29.Domain.PAIN_INTERFERENCE -> "1 = Not at all, 5 = Very much"
}
