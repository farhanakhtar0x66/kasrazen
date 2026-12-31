package app.kasrazen.data

import app.kasrazen.engine.Kasrazen
import app.kasrazen.engine.model.ProgramState
import app.kasrazen.engine.model.SessionLog
import app.kasrazen.feature.session.SessionDraft
import kotlinx.serialization.Serializable

/**
 * The day's workout after it was stopped or finished: what the ring on Home shows, and what starting again carries on.
 * The part already done is counted in the program. Going on later replaces it with the whole day, so one day is
 * always one workout.
 */
@Serializable
data class TodayWork(
    val epochDay: Long,
    val draft: SessionDraft,
    /** What was filed for this day so far. */
    val log: SessionLog,
    /** The program before the workout. Null when no sets are left to go on with. */
    val base: ProgramState? = null,
)

/** Files what [draft] logged, on [date] or on the day it carries on from. Null when nothing was logged. */
internal fun Saved.filed(engine: Kasrazen, draft: SessionDraft, at: Long, date: Long): Pair<Saved, Kasrazen.LogOutcome>? {
    val results = draft.results()
    if (results.isEmpty()) return null
    val earlier = today?.takeIf { draft.continued && it.base != null }
    val before = earlier?.base ?: program ?: return null
    val day = earlier?.epochDay ?: date
    val log = SessionLog((day - startEpochDay).toInt().coerceAtLeast(0), results, day, draft.metres)
    val outcome = engine.log(before, log)
    return copy(
        program = outcome.state, lastSessionAt = at, session = null, unfiled = log, replaces = earlier?.log,
        today = TodayWork(day, draft, log, before.takeIf { draft.pending }),
    ) to outcome
}

/** Changes the plan, and the copy that going on with today's workout counts from. */
internal fun Saved.edited(change: (ProgramState) -> ProgramState): Saved =
    copy(program = program?.let(change), today = today?.copy(base = today.base?.let(change)))

/** The history with [log] in it once: in place of [replaces], the earlier part of the same workout, or at the end. */
internal fun List<SessionLog>.filing(log: SessionLog, replaces: SessionLog?): List<SessionLog> = when {
    lastOrNull() == log -> this
    replaces != null && lastOrNull() == replaces -> dropLast(1) + log
    else -> this + log
}
