package app.kasrazen.data.fuel.ai

import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.kasrazen.fuel.Label
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/** What ML Kit reads off label photos pushed to files/foodtest (names containing "label"), and what Label.parse makes of it. Tag "LabelOcr". */
@RunWith(AndroidJUnit4::class)
class LabelOcrTest {
    @Test fun readLabels() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        for (f in ctx.getExternalFilesDir("foodtest")!!.listFiles().orEmpty().filter { "label" in it.name }) {
            val text = ocr.process(InputImage.fromBitmap(BitmapFactory.decodeFile(f.path), 0)).await().text
            Log.i("LabelOcr", "${f.name} text:\n$text")
            Log.i("LabelOcr", "${f.name} parse: ${Label.parse(text)}")
        }
    }
}
