package app.kasrazen.data

import app.kasrazen.data.share.Share
import android.content.Context
import android.util.AtomicFile
import app.kasrazen.data.fuel.ai.CnnRouter
import app.kasrazen.data.fuel.ai.DishNet
import app.kasrazen.data.fuel.ai.CloudKey
import app.kasrazen.data.fuel.ai.DeviceClass
import app.kasrazen.data.fuel.ai.GeminiCloud
import app.kasrazen.data.fuel.ai.KitRouter
import app.kasrazen.data.fuel.ai.RouterEngine
import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.ProgramState
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.SessionLog
import app.kasrazen.engine.schedule.Readiness
import app.kasrazen.feature.session.SessionDraft
import app.kasrazen.feel.Feel
import app.kasrazen.feel.Voice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/** Everything the app keeps on the phone. No account, no server. */
@Serializable
data class Saved(
    val profile: Profile? = null,
    val program: ProgramState? = null,
    val onboarded: Boolean = false,
    /** Epoch day the program started; the engine counts days from here. */
    val startEpochDay: Long = 0,
    val dark: Boolean? = null,
    /** Wall-clock millis when the last session was saved; the next quest unlocks after recovery. */
    val lastSessionAt: Long = 0,
    val haptics: Boolean = true,
    val sound: Boolean = true,
    /** Read each exercise's form out loud when it comes up in a session. */
    val voiceCoach: Boolean = false,
    /** Keep the next quest shut for [app.kasrazen.AppModel.RECOVERY_HOURS] after a session. It can still be skipped. */
    val restLock: Boolean = true,
    val reminder: Reminder = Reminder(),
    /** Fuel (nutrition) targets: body numbers for the energy maths and what the user is eating for. */
    val fuel: FuelSettings = FuelSettings(),
    /**
     * 1 once the profile's gear has types (doorway or fixed bar, straps or gymnastic rings, v0.5). Profiles from
     * before had only "pull-up bar" and "rings or straps", which meant the full kind; [Store.load] upgrades them once.
     */
    val gearTypes: Int = 0,
    /** The workout in progress, saved after every set; null between workouts. */
    val session: SessionDraft? = null,
    /** A finished workout already counted in [program] but maybe not yet in the history file (see [Store.settle]). */
    val unfiled: SessionLog? = null,
    /** The part of the same workout that [unfiled] takes the place of in the history. */
    val replaces: SessionLog? = null,
    /** The last workout's day and ring; it can be gone on with until midnight. */
    val today: TodayWork? = null,
    /** How the user said they feel, and the day they said it. */
    val readiness: Readiness = Readiness.OK,
    val readinessDay: Long = 0,
    /** What the user chose to do instead of the planned workout, and the day they chose it. */
    val pick: Pick? = null,
    val pickDay: Long = 0,
    /** Glasses of water (250 ml) on [waterDay]. */
    val water: Int = 0,
    val waterDay: Long = 0,
    /** Weigh-ins, oldest first. The newest is the weight used everywhere: see [weighed]. */
    val weights: List<WeighIn> = emptyList(),
)

@Serializable
enum class Pick { RUN, SWIM, REST }

/** Unset fields fall back to the workout profile's body details. */
@Serializable
data class FuelSettings(
    val aim: app.kasrazen.fuel.Aim? = null,
    val weightKg: Float? = null,
    val heightCm: Float? = null,
    val age: Int? = null,
    val male: Boolean? = null,
)

/** A nudge on chosen days at a chosen time. Days are 1 (Mon) to 7 (Sun). */
@Serializable
data class Reminder(val on: Boolean = false, val days: Set<Int> = setOf(1, 3, 5), val minute: Int = 18 * 60) {
    companion object {
        /** Spread [n] training days over the week: 3 → Mon Wed Fri, 4 → Mon Tue Thu Fri … */
        fun daysFor(n: Int): Set<Int> = when (n.coerceIn(1, 7)) {
            1 -> setOf(1); 2 -> setOf(2, 5); 3 -> setOf(1, 3, 5); 4 -> setOf(1, 2, 4, 5)
            5 -> setOf(1, 2, 3, 5, 6); 6 -> setOf(1, 2, 3, 4, 5, 6); else -> (1..7).toSet()
        }
    }
}

/**
 * Manual dependency container (no DI framework). The catalog is parsed once, in the background,
 * as soon as the process starts; screens await it.
 */
class AppContainer(context: Context) {
    val app: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        // v0.2.x could download a 2.6 GB food model; v0.3 doesn't use it, so give the space back.
        scope.launch(Dispatchers.IO) { DeviceClass.removeOldFoodModel(app) }
    }

    val catalog: Deferred<Catalog> = scope.async {
        app.assets.open("catalog.json").bufferedReader().use { Catalog.parse(it.readText()) }
    }

    val store = Store(File(app.filesDir, "kasrazen"))
    val feel = Feel(app)
    val voice = Voice(app)
    /** The run being run. Here, not on a screen, so the service that measures it can reach it. */
    var run by androidx.compose.runtime.mutableStateOf<app.kasrazen.feature.run.LiveRun?>(null)

    // Photo reading lives as long as the process, not a screen.
    val cloudKey by lazy { CloudKey(app) }
    /** Opt-in anonymous beta sharing (training plates, crashes, usage counts). */
    val share by lazy { Share(app) }
    val gemini by lazy {
        GeminiCloud(cloudKey, menu = {
            // Every dish the recognizer knows (its exact row), plus sides people add that aren't dishes of their own.
            (dishes?.meta?.classes.orEmpty().filterNot { it.isCombo }.map { it.row } + SIDES).distinct()
        })
    }
    private val SIDES = listOf("Ghee", "Butter", "Green chutney", "Onions, raw", "Mango pickle (Aam ka achaar)",
        "Dahi (curd, whole milk)", "Green salad (kachumber)", "Papad", "Raita (cucumber)", "Roti with ghee", "Lemon rice")

    /** The fast dish recognizer shipped in assets/dish/ (null if this build has none): the first reader of every plate photo. */
    val dishes: DishNet? by lazy { DishNet.open(app) }
    /** The trained classifier when the app ships one (assets/router/), else the ML Kit heuristics. */
    val router: RouterEngine by lazy {
        CnnRouter.open(app) ?: KitRouter()
    }
}

/**
 * Atomic JSON files: state.json (profile + program) and log.json (session history).
 * AtomicFile writes to a temp file and renames, so a crash never leaves half a file.
 */
class Store(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; coerceInputValues = true }

    suspend fun load(): Saved = (read("state.json", Saved.serializer()) ?: Saved()).let(::withGearTypes)

    /** An older profile's bar and rings keep meaning what they did: a fixed bar and gymnastic rings. */
    private fun withGearTypes(s: Saved): Saved {
        if (s.gearTypes >= 1) return s
        val p = s.profile ?: return s.copy(gearTypes = 1)
        val gear = p.equipment.toMutableSet()
        if (Equip.PULLUP_BAR in gear) gear += Equip.FIXED_BAR
        if (Equip.RINGS_STRAPS in gear) gear += Equip.GYM_RINGS
        return s.copy(profile = p.copy(equipment = gear), gearTypes = 1)
    }
    suspend fun save(s: Saved) = write("state.json", Saved.serializer(), s)

    suspend fun sessions(): List<SessionLog> = read("log.json", ListSerializer(SessionLog.serializer())) ?: emptyList()

    /** Files a finished workout. Safe to repeat: after a crash in between, the same workout is never listed twice. */
    suspend fun settle(s: Saved): Saved {
        val log = s.unfiled ?: return s
        val all = sessions()
        val next = all.filing(log, s.replaces)
        if (next != all) write("log.json", ListSerializer(SessionLog.serializer()), next)
        return s.copy(unfiled = null, replaces = null).also { save(it) }
    }

    /** Gives every session its calendar date, before a new program starts counting days from zero. */
    suspend fun dateHistory(startEpochDay: Long) {
        val all = sessions()
        if (all.any { it.epochDay == null }) write("log.json", ListSerializer(SessionLog.serializer()),
            all.map { if (it.epochDay == null) it.copy(epochDay = startEpochDay + it.day) else it })
    }

    /** Everything as one JSON document, for backup through the system file picker. */
    suspend fun exportAll(fuel: app.kasrazen.data.fuel.FuelDump? = null): String = json.encodeToString(Backup.serializer(), Backup(load().copy(session = null, unfiled = null, replaces = null, today = null), sessions(), fuel = fuel))

    /** Throws if [text] is not a Kasrazen backup; nothing is written in that case. */
    suspend fun importAll(text: String): Backup {
        val b = json.decodeFromString(Backup.serializer(), text)
        require(b.saved.onboarded && b.saved.program != null) { "not a Kasrazen backup" }
        save(b.saved.copy(session = null, unfiled = null, replaces = null, today = null))
        write("log.json", ListSerializer(SessionLog.serializer()), b.sessions)
        return b
    }

    @Serializable
    data class Backup(val saved: Saved, val sessions: List<SessionLog>, val format: Int = 1, val fuel: app.kasrazen.data.fuel.FuelDump? = null)

    private suspend fun <T> read(name: String, ser: KSerializer<T>): T? = withContext(Dispatchers.IO) {
        val f = AtomicFile(File(dir, name))
        if (!f.baseFile.exists()) return@withContext null
        runCatching { json.decodeFromString(ser, f.readFully().decodeToString()) }.getOrElse {
            // Starting fresh would overwrite it on the next save: keep what's there for recovery.
            android.util.Log.e("Store", "$name is unreadable, kept as $name.bad", it)
            runCatching { f.baseFile.copyTo(File(dir, "$name.bad"), overwrite = true) }
            null
        }
    }

    private suspend fun <T> write(name: String, ser: KSerializer<T>, value: T) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val f = AtomicFile(File(dir, name))
        val out = f.startWrite()
        try {
            out.write(json.encodeToString(ser, value).encodeToByteArray())
            f.finishWrite(out)
        } catch (e: Exception) {
            f.failWrite(out); throw e
        }
    }
}
