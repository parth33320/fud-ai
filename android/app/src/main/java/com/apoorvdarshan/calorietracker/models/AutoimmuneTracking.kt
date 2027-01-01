package com.apoorvdarshan.calorietracker.models

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Symptom and score timestamps are stored as ISO-8601 text ("2026-12-01T08:00:00Z"), unlike the
 * epoch milliseconds of diary entries, so a clinician can read the export. A time without a
 * zone, as in the synthetic cohort file, is read in the device's zone.
 */
object IsoInstantSerializer : KSerializer<Instant> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("IsoInstant", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): Instant = parseIso(decoder.decodeString())

    fun parseIso(text: String): Instant =
        runCatching { Instant.parse(text) }.getOrNull()
            ?: LocalDateTime.parse(text).atZone(ZoneId.systemDefault()).toInstant()
}
/** The conditions the user can pick as their primary one. [storageKey] is what is stored. */
enum class AutoimmuneCondition(val storageKey: String, val label: String) {
    RHEUMATOID_ARTHRITIS("RHEUMATOID_ARTHRITIS", "Rheumatoid Arthritis"),
    LUPUS("LUPUS", "Systemic Lupus (SLE)"),
    IBD("IBD", "Crohn's / Ulcerative Colitis"),
    SJOGRENS("SJOGRENS", "Sjogren's Syndrome"),
    SYSTEMIC_SCLEROSIS("SYSTEMIC_SCLEROSIS", "Systemic Sclerosis"),
    MYASTHENIA_GRAVIS("MYASTHENIA_GRAVIS", "Myasthenia Gravis"),
    HASHIMOTOS("HASHIMOTOS", "Hashimoto's Thyroiditis");

    /** The quick symptom tags offered in the daily check-in for this condition. */
    val symptomTags: List<ConditionSymptomTag>
        get() = ConditionSymptomTag.entries.filter { it.condition == this }

    companion object {
        fun fromKey(key: String?): AutoimmuneCondition? = entries.firstOrNull { it.storageKey == key }
    }
}

/**
 * A disease-specific symptom the person can tick in the daily check-in. [key] is what is stored in
 * [SymptomCheckIn.conditionTags], so a label can be reworded without losing history.
 */
enum class ConditionSymptomTag(val condition: AutoimmuneCondition, val label: String) {
    MORNING_STIFFNESS(AutoimmuneCondition.RHEUMATOID_ARTHRITIS, "Morning stiffness >30m"),
    SWOLLEN_JOINTS(AutoimmuneCondition.RHEUMATOID_ARTHRITIS, "Swollen joints"),
    MALAR_RASH(AutoimmuneCondition.LUPUS, "Malar rash"),
    PHOTOSENSITIVITY(AutoimmuneCondition.LUPUS, "Photosensitivity"),
    MOUTH_ULCERS(AutoimmuneCondition.LUPUS, "Mouth ulcers"),
    STOOL_URGENCY(AutoimmuneCondition.IBD, "Stool urgency"),
    CRAMPING(AutoimmuneCondition.IBD, "Cramping"),
    DRY_EYES(AutoimmuneCondition.SJOGRENS, "Dry eyes"),
    DRY_MOUTH(AutoimmuneCondition.SJOGRENS, "Dry mouth"),
    RAYNAUDS_FLARE(AutoimmuneCondition.SYSTEMIC_SCLEROSIS, "Raynaud's flare"),
    SKIN_TIGHTNESS(AutoimmuneCondition.SYSTEMIC_SCLEROSIS, "Skin tightness"),
    BULBAR_EYE_WEAKNESS(AutoimmuneCondition.MYASTHENIA_GRAVIS, "Bulbar/eye weakness"),
    SHORTNESS_OF_BREATH(AutoimmuneCondition.MYASTHENIA_GRAVIS, "Shortness of breath"),
    BRAIN_FOG(AutoimmuneCondition.HASHIMOTOS, "Brain fog"),
    COLD_INTOLERANCE(AutoimmuneCondition.HASHIMOTOS, "Cold intolerance");

    val key: String get() = name

    companion object {
        fun fromKey(key: String?): ConditionSymptomTag? = entries.firstOrNull { it.key == key }
    }
}

/** One daily flare check-in. Biomarkers are optional because most days have no lab result. */
@Serializable
data class SymptomCheckIn(
    @Serializable(with = UuidSerializer::class)
    val id: UUID = UUID.randomUUID(),
    @Serializable(with = IsoInstantSerializer::class)
    val timestamp: Instant = Instant.now(),
    val jointPain: Int,
    val fatigue: Int,
    val gutSymptoms: Int,
    val crpMgL: Double? = null,
    val esrMmHr: Double? = null,
    /** [ConditionSymptomTag.key]s ticked that day. Check-ins saved before tags existed read as empty. */
    val conditionTags: List<String> = emptyList()
) {
    /** The flare rule shared with the trigger analysis: joint pain of 6 or more. */
    val isPainFlare: Boolean get() = jointPain >= FLARE_PAIN

    companion object {
        const val FLARE_PAIN = 6

        /** The joint pain value as shown live under the slider, with the flare-day badge from 6. */
        fun painReading(value: Int, flareAt: Int = FLARE_PAIN): String =
            if (value >= flareAt) "$value / 10 · Flare day" else "$value / 10"
    }
}

/** A stored RAPID3 result with the three components it was built from. */
@Serializable
data class Rapid3Entry(
    @Serializable(with = UuidSerializer::class)
    val id: UUID = UUID.randomUUID(),
    @Serializable(with = IsoInstantSerializer::class)
    val timestamp: Instant = Instant.now(),
    /** 0-10, from the ten function items. */
    val physicalFunction: Double,
    /** 0-10. */
    val pain: Double,
    /** Patient global estimate, 0-10. */
    val globalEstimate: Double,
    /** 0-30, the sum of the three components. */
    val score: Double
) {
    val category: Rapid3.Category get() = Rapid3.category(score)
    val isFlare: Boolean get() = score >= Rapid3.FLARE_SCORE
}

/** A stored PROMIS-29 profile: seven domain T-scores plus the separate 0-10 pain intensity. */
@Serializable
data class PromisEntry(
    @Serializable(with = UuidSerializer::class)
    val id: UUID = UUID.randomUUID(),
    @Serializable(with = IsoInstantSerializer::class)
    val timestamp: Instant = Instant.now(),
    /** Keyed by [Promis29.Domain.name]. Raw sum of the four items, 4-20. */
    val rawSums: Map<String, Int>,
    /** Keyed by [Promis29.Domain.name]. */
    val tScores: Map<String, Double>,
    val painIntensity: Int = 0
)

object Rapid3 {
    /** A score at or above this is a flare day. Matches the high-severity cut. */
    const val FLARE_SCORE = 12.0

    const val FUNCTION_ITEM_COUNT = 10
    const val FUNCTION_ITEM_MAX = 3

    enum class Category(val label: String) {
        REMISSION("Remission"),
        LOW("Low severity"),
        MODERATE("Moderate severity"),
        HIGH("High severity")
    }

    /** The ten daily-activity items, each answered 0 (no difficulty) to 3 (unable to do). */
    val functionItems: List<String> = listOf(
        "Dress yourself, including tying shoelaces and doing buttons",
        "Get in and out of bed",
        "Lift a full cup or glass to your mouth",
        "Walk outdoors on flat ground",
        "Wash and dry your whole body",
        "Bend down to pick up clothing from the floor",
        "Turn regular faucets on and off",
        "Get in and out of a car, bus, train or plane",
        "Walk two miles or three kilometers",
        "Take part in recreation and sports you enjoy"
    )

    /** Ten items of 0-3 give 0-30; dividing by 3 puts function on the same 0-10 scale as the other two. */
    fun functionScore(items: List<Int>): Double {
        require(items.size == FUNCTION_ITEM_COUNT) { "RAPID3 needs $FUNCTION_ITEM_COUNT function items" }
        require(items.all { it in 0..FUNCTION_ITEM_MAX }) { "Function items are 0-$FUNCTION_ITEM_MAX" }
        return round1(items.sum() / 3.0)
    }

    /** Function (0-10) + pain (0-10) + global estimate (0-10), 0-30. */
    fun score(functionScore: Double, pain: Double, global: Double): Double {
        require(functionScore in 0.0..10.0 && pain in 0.0..10.0 && global in 0.0..10.0) {
            "RAPID3 components are 0-10"
        }
        return round1(functionScore + pain + global)
    }

    fun category(score: Double): Category = when {
        score <= 3.0 -> Category.REMISSION
        score <= 6.0 -> Category.LOW
        score <= 12.0 -> Category.MODERATE
        else -> Category.HIGH
    }

    fun entry(functionItems: List<Int>, pain: Double, global: Double, timestamp: Instant = Instant.now()): Rapid3Entry {
        val function = functionScore(functionItems)
        return Rapid3Entry(
            timestamp = timestamp,
            physicalFunction = function,
            pain = pain,
            globalEstimate = global,
            score = score(function, pain, global)
        )
    }

    private fun round1(value: Double): Double = (value * 10).roundToInt() / 10.0
}

/**
 * PROMIS-29 short profile scoring. Seven domains of four items each (1-5), raw sum 4-20, turned
 * into a T-score where 50 is the general-population mean and 10 points is one standard deviation.
 *
 * The T-scores here come from a linear approximation around each domain's reference mean, not
 * the official HealthMeasures raw-to-T lookup tables, which this app does not ship. Use the
 * licensed tables for anything beyond trend tracking.
 */
object Promis29 {
    /** A worsening of this many T-score points between two profiles is flagged as meaningful. */
    const val MEANINGFUL_CHANGE = 5.0

    const val ITEMS_PER_DOMAIN = 4
    const val ITEM_MIN = 1
    const val ITEM_MAX = 5
    const val RAW_MIN = ITEMS_PER_DOMAIN * ITEM_MIN
    const val RAW_MAX = ITEMS_PER_DOMAIN * ITEM_MAX

    /**
     * [higherIsBetter]: true for function and participation, where a falling score is the
     * worsening. [referenceRawMean] and [referenceRawSd] describe the raw sum in the general
     * population (approximate).
     */
    enum class Domain(
        val label: String,
        val higherIsBetter: Boolean,
        val referenceRawMean: Double,
        val referenceRawSd: Double,
        val items: List<String>
    ) {
        PHYSICAL_FUNCTION(
            "Physical function", true, 16.5, 3.0,
            listOf(
                "Are you able to do chores such as vacuuming or yard work?",
                "Are you able to go up and down stairs at a normal pace?",
                "Are you able to go for a walk of at least 15 minutes?",
                "Are you able to run errands and shop?"
            )
        ),
        ANXIETY(
            "Anxiety", false, 7.3, 3.2,
            listOf(
                "I felt fearful",
                "I found it hard to focus on anything other than my anxiety",
                "My worries overwhelmed me",
                "I felt uneasy"
            )
        ),
        DEPRESSION(
            "Depression", false, 6.3, 2.9,
            listOf(
                "I felt worthless",
                "I felt helpless",
                "I felt depressed",
                "I felt hopeless"
            )
        ),
        FATIGUE(
            "Fatigue", false, 8.7, 3.8,
            listOf(
                "I felt fatigued",
                "I had trouble starting things because I was tired",
                "I felt run-down",
                "I felt worn out"
            )
        ),
        SLEEP_DISTURBANCE(
            "Sleep disturbance", false, 10.0, 3.6,
            listOf(
                "My sleep quality was",
                "My sleep was refreshing",
                "I had a problem with my sleep",
                "I had difficulty falling asleep"
            )
        ),
        SOCIAL_ROLES(
            "Ability to participate in social roles", true, 16.5, 3.4,
            listOf(
                "I have trouble doing all of my regular leisure activities with others",
                "I have trouble doing all of the family activities that I want to do",
                "I have trouble doing all of my usual work, including housework",
                "I have trouble doing all of the activities with friends that I want to do"
            )
        ),
        PAIN_INTERFERENCE(
            "Pain interference", false, 6.8, 3.0,
            listOf(
                "How much did pain interfere with your day to day activities?",
                "How much did pain interfere with work around the home?",
                "How much did pain interfere with your ability to participate in social activities?",
                "How much did pain interfere with your household chores?"
            )
        )
    }

    /** Sleep quality and "refreshing" are worded positively, so they are scored as 6 minus the answer. */
    private val reversedItems = setOf(Domain.SLEEP_DISTURBANCE to 0, Domain.SLEEP_DISTURBANCE to 1)

    /** Answers are 1-5 as the person gave them; reversed items are flipped here. */
    fun rawSum(domain: Domain, answers: List<Int>): Int {
        require(answers.size == ITEMS_PER_DOMAIN) { "PROMIS-29 domains have $ITEMS_PER_DOMAIN items" }
        require(answers.all { it in ITEM_MIN..ITEM_MAX }) { "PROMIS-29 items are $ITEM_MIN-$ITEM_MAX" }
        return answers.mapIndexed { index, answer ->
            if ((domain to index) in reversedItems) ITEM_MAX + ITEM_MIN - answer else answer
        }.sum()
    }

    /** One decimal, centered so the reference mean raw sum maps to 50. */
    fun tScore(domain: Domain, rawSum: Int): Double {
        require(rawSum in RAW_MIN..RAW_MAX) { "A raw sum is $RAW_MIN-$RAW_MAX" }
        val t = 50.0 + 10.0 * (rawSum - domain.referenceRawMean) / domain.referenceRawSd
        return (t * 10).roundToInt() / 10.0
    }

    fun entry(answers: Map<Domain, List<Int>>, painIntensity: Int, timestamp: Instant = Instant.now()): PromisEntry {
        require(Domain.entries.all { it in answers }) { "Every PROMIS-29 domain needs answers" }
        require(painIntensity in 0..10) { "Pain intensity is 0-10" }
        val raw = Domain.entries.associateWith { rawSum(it, answers.getValue(it)) }
        return PromisEntry(
            timestamp = timestamp,
            rawSums = raw.mapKeys { it.key.name },
            tScores = raw.mapValues { (domain, sum) -> tScore(domain, sum) }.mapKeys { it.key.name },
            painIntensity = painIntensity
        )
    }

    /** Positive when the person got worse from [previous] to [current], whichever way the domain runs. */
    fun worsening(domain: Domain, previous: Double, current: Double): Double =
        if (domain.higherIsBetter) previous - current else current - previous

    fun isMeaningfulWorsening(domain: Domain, previous: Double, current: Double): Boolean =
        worsening(domain, previous, current) >= MEANINGFUL_CHANGE - 1e-9

    /** Domains that got meaningfully worse between two profiles. */
    fun meaningfulWorsenings(previous: PromisEntry, current: PromisEntry): List<Domain> =
        Domain.entries.filter { domain ->
            val before = previous.tScores[domain.name] ?: return@filter false
            val now = current.tScores[domain.name] ?: return@filter false
            isMeaningfulWorsening(domain, before, now)
        }
}

/** Reads a spoken check-in such as "pain six, fatigue 7, gut 2" into the three 0-10 values. */
object VoiceCheckInParser {
    data class Result(val jointPain: Int?, val fatigue: Int?, val gut: Int?) {
        val isEmpty: Boolean get() = jointPain == null && fatigue == null && gut == null
    }

    private val numberWords = mapOf(
        "zero" to 0, "none" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
        "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10
    )
    private const val NUMBER = """(\d{1,2}|zero|none|one|two|three|four|five|six|seven|eight|nine|ten)"""
    private val painPattern = Regex("""(?:joint\s+)?(?:pain|joints?|aching|achy)\D{0,12}?$NUMBER""")
    private val fatiguePattern = Regex("""(?:fatigue|tired(?:ness)?|exhaust(?:ed|ion))\D{0,12}?$NUMBER""")
    private val gutPattern = Regex("""(?:gut|stomach|belly|bowel|digestion)(?:\s+symptoms?)?\D{0,12}?$NUMBER""")

    fun parse(spoken: String): Result {
        val text = spoken.lowercase(Locale.ROOT)
        fun find(pattern: Regex): Int? = pattern.find(text)?.groupValues?.get(1)?.let { token ->
            (token.toIntOrNull() ?: numberWords[token])?.takeIf { it in 0..10 }
        }
        return Result(find(painPattern), find(fatiguePattern), find(gutPattern))
    }
}
