package app.kasrazen.feature.figure

import app.kasrazen.engine.model.Catalog
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class RenderedMoveTest {
    @Test fun archiveUsesRealExercisesAndUniqueClips() {
        val catalog = Catalog.parse(File("src/main/assets/catalog.json").readText())
        val moves = RenderedMove.entries
        assertEquals(moves.size, moves.distinctBy { it.clip }.size)
        moves.forEach { move ->
            assertEquals(move, RenderedMove[catalog.ex(move.exerciseId).id])
            assertTrue(move.ratio > 0 && move.previewMs >= 0)
        }
    }

    @Test fun variantsDoNotInheritSimilarMotions() {
        assertEquals(RenderedMove.SQUAT, RenderedMove["full_squat"])
        assertEquals(RenderedMove.ASSISTED, RenderedMove["assisted_squat"])
        assertNull(RenderedMove["paused_deep_squat"])
        assertNull(RenderedMove["elbow_plank"])
        assertNull(RenderedMove["diamond_pushup"])
    }
}
