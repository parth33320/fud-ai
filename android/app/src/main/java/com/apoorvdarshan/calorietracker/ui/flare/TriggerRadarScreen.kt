package com.apoorvdarshan.calorietracker.ui.flare

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.services.insights.ClinicianBrief
import com.apoorvdarshan.calorietracker.services.insights.ClinicianBriefPdf
import com.apoorvdarshan.calorietracker.services.insights.FhirExport
import com.apoorvdarshan.calorietracker.services.insights.TriggerAttributionEngine
import com.apoorvdarshan.calorietracker.services.insights.TriggerAttributionEngine.Verdict
import com.apoorvdarshan.calorietracker.services.insights.toTriggerMeal
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.triggerFlagColor
import com.apoorvdarshan.calorietracker.ui.navigation.BottomNavScrollPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.Locale

private val SafeGreen = Color(0xFF3FA37A)
private val PossibleAmber = Color(0xFFD9962B)

private fun verdictColor(verdict: Verdict, id: String): Color = when (verdict) {
    Verdict.LIKELY_TRIGGER -> triggerFlagColor(id)
    Verdict.POSSIBLE -> PossibleAmber
    Verdict.SAFE -> SafeGreen
    Verdict.NOT_TESTED -> Color(0xFF7A7A7A)
}

private fun percent(rate: Double) = "${(rate * 100).toInt()}%"

/**
 * Trigger Radar: which foods came 24 to 72 hours before flare days. Patient View ranks the
 * foods and shows a lag timeline; Researcher View shows the N-of-1 numbers, biomarkers and the
 * HL7 FHIR export. Both can export the one-page clinician brief.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TriggerRadarScreen(container: AppContainer, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val meals by container.prefs.foodEntries.collectAsState(initial = emptyList())
    val checkIns by container.symptomRepository.checkIns.collectAsState(initial = emptyList())
    val rapid3 by container.symptomRepository.rapid3.collectAsState(initial = emptyList())
    val promis by container.symptomRepository.promis.collectAsState(initial = emptyList())
    val biometrics by container.biometricRepository.days.collectAsState(initial = emptyList())
    val condition by container.symptomRepository.condition.collectAsState(initial = null)
    val elimination by container.symptomRepository.eliminationTest.collectAsState(initial = null)
    var researcher by rememberSaveable { mutableStateOf(false) }
    var fhirPreview by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }

    val triggerMeals = remember(meals) { meals.map { it.toTriggerMeal() } }
    val result = remember(triggerMeals, checkIns, rapid3, biometrics) {
        TriggerAttributionEngine.analyze(triggerMeals, checkIns, rapid3, biometrics)
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().testTag("radar.list"),
        contentPadding = PaddingValues(
            start = AppLayout.SideMargin, end = AppLayout.SideMargin, top = 12.dp, bottom = BottomNavScrollPadding
        ),
        verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("Back") }
                Text("Trigger Radar", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
        }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("Patient View", "Researcher View").forEachIndexed { index, label ->
                    SegmentedButton(
                        selected = researcher == (index == 1),
                        onClick = { researcher = index == 1 },
                        shape = SegmentedButtonDefaults.itemShape(index, 2),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text(label) }
                }
            }
        }

        if (!result.hasEnoughData) {
            item {
                Panel {
                    Text("Not enough data yet", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    Text(
                        "Trigger Radar needs a few flare days and calm days with meals logged. " +
                            "Settings > Autoimmune demo data loads a 30-day example.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        } else if (!researcher) {
            patientView(result, meals.map { it.toTriggerMeal() }, elimination, container, scope)
        } else {
            researcherView(result, checkIns, rapid3, promis) {
                scope.launch {
                    fhirPreview = withContext(Dispatchers.Default) { FhirExport.bundle(checkIns, rapid3, promis) }
                }
            }
        }

        item {
            Panel {
                Text("Clinician brief", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Button(
                    onClick = {
                        scope.launch {
                            val brief = ClinicianBrief.build(condition, result, checkIns, rapid3, promis)
                            val file = withContext(Dispatchers.IO) { ClinicianBriefPdf.write(context, brief) }
                            context.startActivity(ClinicianBriefPdf.viewIntent(context, file))
                            status = "Brief ready."
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    shape = RoundedCornerShape(AppLayout.ButtonCorner)
                ) { Text("Export Clinician Brief (PDF)", fontSize = 17.sp) }
                status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }

    fhirPreview?.let { json ->
        AlertDialog(
            onDismissRequest = { fhirPreview = null },
            title = { Text("HL7 FHIR JSON") },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        json.take(PREVIEW_CHARS) + if (json.length > PREVIEW_CHARS) "\n... (${json.length} characters in the file)" else "",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        modifier = Modifier.testTag("radar.fhirPreview")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { shareText(context, json); fhirPreview = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Share") }
            },
            dismissButton = { TextButton(onClick = { fhirPreview = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Close") } }
        )
    }
}

private const val PREVIEW_CHARS = 2500

private fun shareText(context: Context, json: String) {
    val file = File(File(context.cacheDir, "brief").apply { mkdirs() }, "fhir-bundle.json").apply { writeText(json) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/json"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "HL7 FHIR JSON").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(AppLayout.CardCorner),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(AppLayout.CardPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) { content() }
    }
}

// ---------------- Patient view ----------------

private fun androidx.compose.foundation.lazy.LazyListScope.patientView(
    result: TriggerAttributionEngine.Result,
    meals: List<com.apoorvdarshan.calorietracker.services.insights.TriggerMeal>,
    elimination: com.apoorvdarshan.calorietracker.models.EliminationTest?,
    container: AppContainer,
    scope: kotlinx.coroutines.CoroutineScope
) {
    items(result.ranked, key = { it.id }) { stats -> CulpritCard(stats) }

    val top = result.top
    if (top != null) {
        item {
            val flare = result.flareDays
                .filter { day -> TriggerAttributionEngine.lagMarkers(day.anchor, meals.filter { top.id in it.flags }.map { it.time })
                    .any { it >= 24.0 } }
                .maxByOrNull { it.anchor } ?: TriggerAttributionEngine.latestFlareDay(result)
            if (flare != null) {
                val markers = TriggerAttributionEngine.lagMarkers(flare.anchor, meals.filter { top.id in it.flags }.map { it.time })
                Panel {
                    Text("72-hour lag: ${top.name}", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    Text("Flare on ${flare.date}. Dots are ${top.name} meals; the shaded part is 24 to 72 hours before.", style = MaterialTheme.typography.bodySmall)
                    LagTimeline(markers, triggerFlagColor(top.id))
                }
            }
        }
    }

    val adjusted = result.days.withIndex().filter { it.value.confounderBadge != null }
    if (adjusted.isNotEmpty()) {
        item {
            Panel {
                Text("Flares sleep or stress may explain", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                adjusted.forEach { (index, day) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Day ${index + 1}, ${day.date}", Modifier.weight(1f), fontSize = 15.sp)
                        Badge(day.confounderBadge!!)
                    }
                }
                Text("These days count 40% less when blaming a food.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    item { EliminationPanel(top, elimination, container, scope) }
}

@Composable
private fun Badge(text: String) {
    Surface(shape = RoundedCornerShape(50), color = PossibleAmber) {
        Text(
            text,
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF111111)
        )
    }
}

@Composable
private fun CulpritCard(stats: TriggerAttributionEngine.TriggerStats) {
    val color = verdictColor(stats.verdict, stats.id)
    Card(
        shape = RoundedCornerShape(AppLayout.CardCorner),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.testTag("radar.culprit.${stats.id}")
    ) {
        Column(Modifier.fillMaxWidth().padding(AppLayout.CardPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stats.name, Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (stats.verdict == Verdict.SAFE) "Safe" else "${stats.confidence.toInt()}%",
                    fontSize = 22.sp, fontWeight = FontWeight.Bold, color = color
                )
            }
            Text(stats.verdict.label, color = color, fontWeight = FontWeight.SemiBold)
            LinearProgressIndicator(
                progress = { (stats.confidence / 100.0).toFloat() },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                color = color
            )
            Text(
                "Before ${stats.exposedFlareDays} of ${stats.flareDays} flare days and ${stats.exposedCalmDays} of ${stats.calmDays} calm days.",
                style = MaterialTheme.typography.bodySmall
            )
            if (stats.confounderAdjusted) Badge("Confounder Adjusted (Sleep < 5.5h)")
        }
    }
}

/** A 72-hour bar ending at the flare. Left is 72 hours before, right is the flare. */
@Composable
private fun LagTimeline(hoursBefore: List<Double>, color: Color) {
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    val window = color.copy(alpha = 0.18f)
    val flareColor = MaterialTheme.colorScheme.error
    Canvas(Modifier.fillMaxWidth().height(44.dp).testTag("radar.lagChart")) {
        val barTop = size.height * 0.30f
        val barHeight = size.height * 0.40f
        fun x(hours: Double) = (size.width * (1.0 - hours / 72.0)).toFloat()
        drawRect(track, Offset(0f, barTop), Size(size.width, barHeight))
        // 72 to 24 hours before the flare.
        drawRect(window, Offset(0f, barTop), Size(x(24.0), barHeight))
        hoursBefore.forEach { drawCircle(color, radius = 9.dp.toPx(), center = Offset(x(it), size.height / 2f)) }
        drawRect(flareColor, Offset(size.width - 4.dp.toPx(), 0f), Size(4.dp.toPx(), size.height))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("72 h before", fontSize = 11.sp)
        Text("24 h", fontSize = 11.sp)
        Text("Flare", fontSize = 11.sp)
    }
}

@Composable
private fun EliminationPanel(
    top: TriggerAttributionEngine.TriggerStats?,
    test: com.apoorvdarshan.calorietracker.models.EliminationTest?,
    container: AppContainer,
    scope: kotlinx.coroutines.CoroutineScope
) {
    val today = LocalDate.now()
    Panel {
        Text("Elimination test", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        if (test != null) {
            val name = com.apoorvdarshan.calorietracker.models.AutoimmuneTriggers.displayName(test.triggerId)
            val repo = container.symptomRepository
            if (!test.isFinished(today)) {
                Text(
                    "Avoiding $name: day ${test.dayNumber(today)} of ${test.durationDays}, ${test.daysLeft(today)} days left.",
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold
                )
                LinearProgressIndicator(
                    progress = { (test.dayNumber(today).toFloat() / test.durationDays).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp)
                )
                OutlinedButton(
                    onClick = { scope.launch { repo.stopEliminationTest() } },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                ) { Text("Stop test") }
            } else {
                val stoppedDay = test.stoppedAt?.let { test.dayNumber(it.atZone(java.time.ZoneId.systemDefault()).toLocalDate()) }
                Text(
                    if (stoppedDay != null) "The $name test was stopped on day $stoppedDay."
                    else "The 14-day $name test is finished. Compare how you felt with the days before."
                )
                val outcome = test.reintroduction
                if (outcome == null) {
                    Text("After eating $name again, how did it go?", fontWeight = FontWeight.SemiBold)
                    com.apoorvdarshan.calorietracker.models.ReintroductionOutcome.entries.forEach { choice ->
                        OutlinedButton(
                            onClick = { scope.launch { repo.recordReintroduction(choice) } },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("radar.reintro.${choice.name}")
                        ) { Text(choice.label, fontSize = 16.sp) }
                    }
                } else {
                    Text("Reintroduction: ${outcome.label}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { scope.launch { repo.clearEliminationTest() } },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                ) { Text("Clear test") }
            }
        } else if (top != null) {
            Text("Leave ${top.name} out for 14 days and keep logging.", style = MaterialTheme.typography.bodyMedium)
            Button(
                onClick = { scope.launch { container.symptomRepository.startEliminationTest(top.id) } },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(AppLayout.ButtonCorner)
            ) { Text("Start 14-Day Elimination Test", fontSize = 17.sp) }
        } else {
            Text("No likely trigger to test yet.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

// ---------------- Researcher view ----------------

private fun androidx.compose.foundation.lazy.LazyListScope.researcherView(
    result: TriggerAttributionEngine.Result,
    checkIns: List<com.apoorvdarshan.calorietracker.models.SymptomCheckIn>,
    rapid3: List<com.apoorvdarshan.calorietracker.models.Rapid3Entry>,
    promis: List<com.apoorvdarshan.calorietracker.models.PromisEntry>,
    onExportFhir: () -> Unit
) {
    item {
        Panel {
            Text("N-of-1 lag correlation (de-identified)", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text(
                "Exposure = food eaten 24 to 72 hours before a day's check-in. Flare = joint pain 6+ or RAPID3 12+. " +
                    "Confounded flare days are weighted 0.6.",
                style = MaterialTheme.typography.bodySmall
            )
            TableRow("Trigger", "Flare", "Calm", "Risk ratio", "Conf.", header = true)
            result.ranked.forEach { s ->
                TableRow(
                    s.name,
                    "${s.exposedFlareDays}/${s.flareDays} ${percent(s.flareExposureRate)}",
                    "${s.exposedCalmDays}/${s.calmDays} ${percent(s.calmExposureRate)}",
                    when {
                        s.riskRatio == null -> "n/a"
                        s.riskRatio.isInfinite() -> "inf"
                        else -> String.format(Locale.US, "%.1f", s.riskRatio)
                    },
                    "${s.confidence.toInt()}%"
                )
            }
        }
    }
    item {
        val flareDates = result.days.filter { it.isFlare }.map { it.date }.toSet()
        fun mean(values: List<Double>) = if (values.isEmpty()) "n/a" else String.format(Locale.US, "%.1f", values.average())
        fun on(flare: Boolean) = checkIns.filter { (it.timestamp.atZone(java.time.ZoneId.systemDefault()).toLocalDate() in flareDates) == flare }
        val top = result.top
        Panel {
            Text("Biomarkers alongside diet", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text("CRP mg/L: flare days ${mean(on(true).mapNotNull { it.crpMgL })}, calm days ${mean(on(false).mapNotNull { it.crpMgL })}")
            Text("ESR mm/hr: flare days ${mean(on(true).mapNotNull { it.esrMmHr })}, calm days ${mean(on(false).mapNotNull { it.esrMmHr })}")
            checkIns.lastOrNull { it.crpMgL != null }?.let {
                Text("Latest CRP ${it.crpMgL} mg/L, ESR ${it.esrMmHr?.toInt() ?: "n/a"} mm/hr", style = MaterialTheme.typography.bodySmall)
            }
            if (top != null) {
                Text(
                    "Top exposure: ${top.name}, before ${top.exposedFlareDays} of ${top.flareDays} flare days.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text("Logged: ${checkIns.size} check-ins, ${rapid3.size} RAPID3, ${promis.size} PROMIS-29.", style = MaterialTheme.typography.bodySmall)
        }
    }
    item {
        Panel {
            Text("Export", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Button(
                onClick = onExportFhir,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(AppLayout.ButtonCorner)
            ) { Text("Export HL7 FHIR JSON", fontSize = 17.sp) }
        }
    }
}

@Composable
private fun TableRow(a: String, b: String, c: String, d: String, e: String, header: Boolean = false) {
    val weight = if (header) FontWeight.Bold else FontWeight.Normal
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(a, Modifier.weight(1.3f), fontSize = 12.sp, fontWeight = weight)
        Text(b, Modifier.weight(1.3f), fontSize = 12.sp, fontWeight = weight)
        Text(c, Modifier.weight(1.3f), fontSize = 12.sp, fontWeight = weight)
        Text(d, Modifier.weight(0.9f), fontSize = 12.sp, fontWeight = weight)
        Text(e, Modifier.weight(0.7f), fontSize = 12.sp, fontWeight = weight)
    }
}
