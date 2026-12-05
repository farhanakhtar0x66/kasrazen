package app.kasrazen.fuel

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The phone and the training pipeline must use the same words. The app's [Vision] is the source of truth; the
 * pipeline reads copies in ml-pipeline/schema/. Run with KZ_WRITE_CONTRACT=1 to refresh them after changing the prompt.
 */
class ContractTest {
    private val dir = File("../ml-pipeline/schema")
    private val files = mapOf(
        "food_vision.schema.json" to Vision.SCHEMA,
        "system.txt" to Vision.SYSTEM,
        "prompt_anchors.txt" to Vision.prompt(ScaleHint.Anchors),
        // {plate_cm} is filled by the pipeline exactly as the app rounds it.
        "prompt_depth.txt" to Vision.prompt(ScaleHint.Depth(PLACEHOLDER_CM)).replace("$PLACEHOLDER_CM_TEXT cm", "{plate_cm} cm"),
    )

    @Test fun `pipeline uses the app's schema and prompts`() {
        if (System.getenv("KZ_WRITE_CONTRACT") == "1") {
            dir.mkdirs()
            files.forEach { (name, text) -> File(dir, name).writeText(text) }
        }
        assertTrue(dir.isDirectory, "missing ${dir.path}; run the fuel tests once with KZ_WRITE_CONTRACT=1")
        files.forEach { (name, text) -> assertEquals(text, File(dir, name).readText(), "$name drifted; rerun with KZ_WRITE_CONTRACT=1") }
    }

    private companion object {
        const val PLACEHOLDER_CM = 99.0
        const val PLACEHOLDER_CM_TEXT = "99"
    }
}
