package app.kasrazen.feature.onboarding

import app.kasrazen.data.Reminder
import app.kasrazen.engine.DisciplineStart
import app.kasrazen.engine.Kasrazen
import app.kasrazen.engine.assess.Placed
import app.kasrazen.engine.model.Body
import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.Experience
import app.kasrazen.engine.model.Goal
import app.kasrazen.engine.model.Limitation
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.ProgramState
import app.kasrazen.engine.model.Sex
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.model.Track
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal enum class OnboardingStep {
    INTRO, NAME, GOAL, EXPERIENCE, EQUIPMENT, BODY, LIMITS, TRACKS,
    SCHEDULE, REMINDERS, PHOTOS, SHARE, TESTS, DISCIPLINES, PATH,
}

/**
 * The questions this person sees, in order. A name, reminders and the Gemini key wait in Settings. Someone brand new
 * isn't asked what they can do: the easy starting step is right for them, and the first workout corrects it.
 */
internal fun OnboardingSnapshot.flow(shareConfigured: Boolean): List<OnboardingStep> = buildList {
    addAll(listOf(OnboardingStep.INTRO, OnboardingStep.GOAL, OnboardingStep.EXPERIENCE, OnboardingStep.EQUIPMENT, OnboardingStep.LIMITS,
        OnboardingStep.BODY, OnboardingStep.SCHEDULE, OnboardingStep.TRACKS))
    if (shareConfigured) add(OnboardingStep.SHARE)
    if (experience != Experience.NEW) add(OnboardingStep.TESTS)
    if (tracks.isNotEmpty()) add(OnboardingStep.DISCIPLINES)
    add(OnboardingStep.PATH)
}

/** The question after this one. A step this version no longer asks moves on to the next one it does. */
internal fun OnboardingSnapshot.after(shareConfigured: Boolean): OnboardingStep {
    val flow = flow(shareConfigured)
    val i = flow.indexOf(step)
    return if (i >= 0) flow.getOrElse(i + 1) { OnboardingStep.PATH } else flow.firstOrNull { it > step } ?: OnboardingStep.PATH
}

/** One question back, with every answer kept. Inside placement, that's the previous movement and its pick. */
internal fun OnboardingSnapshot.back(shareConfigured: Boolean, disciplines: Int): OnboardingSnapshot {
    fun lastTest() = placed.lastOrNull()?.let { copy(step = OnboardingStep.TESTS, testIndex = placed.lastIndex, currentPickId = it.exerciseId, placed = placed.dropLast(1)) }
        ?: copy(step = OnboardingStep.TESTS, testIndex = 0, currentPickId = null)
    if (step == OnboardingStep.TESTS && testIndex > 0 && placed.isNotEmpty()) return lastTest()
    if (step == OnboardingStep.DISCIPLINES && disciplineIndex > 0) return copy(disciplineIndex = disciplineIndex - 1)
    val flow = flow(shareConfigured)
    val i = flow.indexOf(step)
    return when (val before = flow.getOrElse((if (i >= 0) i else flow.indexOfFirst { it > step }) - 1) { OnboardingStep.INTRO }) {
        OnboardingStep.TESTS -> lastTest()
        OnboardingStep.DISCIPLINES -> copy(step = before, disciplineIndex = (disciplines - 1).coerceAtLeast(0))
        else -> copy(step = before)
    }
}

/**
 * Versioned, serializable onboarding state saved across rotation and process recreation.
 * API keys are intentionally excluded.
 */
@Serializable
internal data class OnboardingSnapshot(
    val version: Int = CURRENT_VERSION,
    val step: OnboardingStep = OnboardingStep.INTRO,
    val name: String = "",
    val goal: Goal? = null,
    val experience: Experience? = null,
    val equipment: List<Equip> = emptyList(),
    val bodyOn: Boolean = false,
    val age: Int = 25,
    val sex: Sex = Sex.UNSPECIFIED,
    val height: Int = 170,
    val weight: Int = 70,
    val limitations: List<Limitation> = emptyList(),
    val tracks: List<Track> = emptyList(),
    val days: Int = 3,
    val minutes: Int = 45,
    val maxExercises: Int = 6,
    val reminder: Reminder = Reminder(),
    val reminderTouched: Boolean = false,
    val shareOn: Boolean = false,
    val testIndex: Int = 0,
    val placed: List<Placed> = emptyList(),
    val currentPickId: String? = null,
    val disciplineIndex: Int = 0,
    val disciplinePicks: Map<Slot, Int> = emptyMap(),
) {
    fun profile(): Profile = Profile(
        name = name.trim(),
        goal = goal ?: Goal.GENERAL,
        experience = experience ?: Experience.NEW,
        equipment = equipment.toSet(),
        limitations = limitations.toSet(),
        tracks = setOf(Track.STRENGTH) + tracks,
        daysPerWeek = days.coerceIn(2, 6),
        minutesPerSession = if (minutes in ALLOWED_MINUTES) minutes else 45,
        maxExercises = maxExercises.coerceIn(3, 10),
        body = if (bodyOn) {
            Body(
                age = age.coerceIn(10, 95),
                sex = sex,
                heightCm = height.coerceIn(120, 220).toFloat(),
                weightKg = weight.coerceIn(Body.weights(height.coerceIn(120, 220))).toFloat(),
            )
        } else {
            Body()
        },
    )

    companion object {
        const val CURRENT_VERSION = 1
        val ALLOWED_MINUTES = listOf(20, 30, 45, 60)
    }
}

internal data class RecoveredOnboarding(
    val snapshot: OnboardingSnapshot,
    val engine: Kasrazen,
    val testSlots: List<Slot>,
    val disciplineSlots: List<Slot>,
    val program: ProgramState?,
)

internal object OnboardingCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    fun encode(snapshot: OnboardingSnapshot): String =
        json.encodeToString(OnboardingSnapshot.serializer(), snapshot)

    fun decode(raw: String?): OnboardingSnapshot {
        if (raw.isNullOrBlank()) return OnboardingSnapshot()
        return runCatching {
            val s = json.decodeFromString(OnboardingSnapshot.serializer(), raw)
            if (s.version != OnboardingSnapshot.CURRENT_VERSION) OnboardingSnapshot() else s
        }.getOrDefault(OnboardingSnapshot())
    }

    /**
     * Validates saved answers and reconstructs the engine/program so rotation or process
     * recreation at placement, disciplines, or the starting path never renders a blank screen.
     */
    fun recover(
        raw: OnboardingSnapshot,
        catalog: Catalog,
        shareConfigured: Boolean,
    ): RecoveredOnboarding {
        val base = if (raw.version == OnboardingSnapshot.CURRENT_VERSION) raw else OnboardingSnapshot()
        val sanitized = base.copy(
            name = base.name.take(24),
            equipment = base.equipment.distinct(),
            age = base.age.coerceIn(10, 95),
            height = base.height.coerceIn(120, 220),
            weight = base.weight.coerceIn(30, 200),
            limitations = base.limitations.distinct(),
            tracks = base.tracks.distinct(),
            days = base.days.coerceIn(2, 6),
            minutes = if (base.minutes in OnboardingSnapshot.ALLOWED_MINUTES) base.minutes else 45,
            maxExercises = base.maxExercises.coerceIn(3, 10),
            reminder = base.reminder.copy(
                days = base.reminder.days.filter { it in 1..7 }.toSet(),
                minute = base.reminder.minute.coerceIn(0, 24 * 60 - 1),
            ),
            testIndex = base.testIndex.coerceAtLeast(0),
            placed = base.placed
                .filter { p -> p.exerciseId in catalog.exercises && p.chainId in catalog.chains && p.max >= 1 }
                .associateBy { it.slot }
                .values
                .toList(),
            currentPickId = base.currentPickId?.takeIf { it in catalog.exercises },
            disciplineIndex = base.disciplineIndex.coerceAtLeast(0),
            disciplinePicks = base.disciplinePicks
                .filterKeys { !it.strength }
                .mapValues { it.value.coerceAtLeast(0) },
        )

        val profile = sanitized.profile()
        val engine = Kasrazen(catalog, profile)
        val testSlots = engine.testSlots()
        val disciplineSlots = profile.enabledSlots().filter { !it.strength }

        val validStep = when (sanitized.step) {
            OnboardingStep.SHARE -> if (shareConfigured) OnboardingStep.SHARE else OnboardingStep.PHOTOS
            OnboardingStep.TESTS -> when {
                testSlots.isEmpty() && disciplineSlots.isNotEmpty() -> OnboardingStep.DISCIPLINES
                testSlots.isEmpty() -> OnboardingStep.PATH
                sanitized.testIndex >= testSlots.size && disciplineSlots.isNotEmpty() -> OnboardingStep.DISCIPLINES
                sanitized.testIndex >= testSlots.size -> OnboardingStep.PATH
                else -> OnboardingStep.TESTS
            }
            OnboardingStep.DISCIPLINES -> if (disciplineSlots.isEmpty()) OnboardingStep.PATH else OnboardingStep.DISCIPLINES
            else -> sanitized.step
        }

        val fixed = sanitized.copy(
            step = validStep,
            testIndex = if (validStep == OnboardingStep.TESTS) {
                sanitized.testIndex.coerceIn(0, (testSlots.size - 1).coerceAtLeast(0))
            } else {
                sanitized.testIndex.coerceIn(0, testSlots.size)
            },
            disciplineIndex = if (validStep == OnboardingStep.DISCIPLINES) {
                sanitized.disciplineIndex.coerceIn(0, (disciplineSlots.size - 1).coerceAtLeast(0))
            } else {
                0
            },
        )

        val program = if (validStep == OnboardingStep.PATH) {
            engine.createProgram(
                fixed.placed,
                fixed.disciplinePicks.mapValues { DisciplineStart(it.value) },
            )
        } else {
            null
        }

        return RecoveredOnboarding(
            snapshot = fixed,
            engine = engine,
            testSlots = testSlots,
            disciplineSlots = disciplineSlots,
            program = program,
        )
    }
}
