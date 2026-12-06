package app.kasrazen.fuel

import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Gemini calls against a local mock server: what's sent, what's read back, and every way it can fail. */
class CloudTest {
    private var server: HttpServer? = null
    private var seenKey: String? = null
    private var seenPath: String? = null
    private var seenBody: String = ""

    private fun serve(code: Int, body: String, delayMs: Long = 0): String {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.createContext("/") { ex ->
            seenKey = ex.requestHeaders.getFirst("x-goog-api-key")
            seenPath = ex.requestURI.toString()
            seenBody = ex.requestBody.bufferedReader().readText()
            if (delayMs > 0) Thread.sleep(delayMs)
            val b = body.toByteArray()
            ex.sendResponseHeaders(code, b.size.toLong())
            ex.responseBody.use { it.write(b) }
        }
        s.start()
        server = s
        return "http://127.0.0.1:${s.address.port}"
    }

    @AfterTest fun stop() { server?.stop(0) }

    private fun answer(inner: String) = """{"candidates":[{"content":{"parts":[{"text":${Json.encodeToString(kotlinx.serialization.serializer<String>(), inner)}}]}}]}"""

    @Test fun `sends the photo, schema, minimal thinking and the key in a header, then reads the foods`() {
        val base = serve(200, answer("""{"items":[{"n":"Rajma","g":160,"oil":"m","conf":0.9},{"n":"rice","g":190},{"n":"Roti","g":80,"cnt":2,"oil":"l"}]}"""))
        val seen = GeminiClient({ "test-key" }, base = base).read(byteArrayOf(1, 2, 3), "prompt here")
        assertEquals("test-key", seenKey)
        assertTrue(seenPath!!.startsWith("/v1beta/models/${GeminiClient.MODEL}:generateContent"))
        assertTrue("key" !in seenPath!!)   // never in the URL
        val req = Json.parseToJsonElement(seenBody).jsonObject
        val parts = req["contents"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
        assertEquals("AQID", parts[0].jsonObject["inlineData"]!!.jsonObject["data"]!!.jsonPrimitive.content)
        assertEquals("prompt here", parts[1].jsonObject["text"]!!.jsonPrimitive.content)
        val gen = req["generationConfig"]!!.jsonObject
        assertEquals("minimal", gen["thinkingConfig"]!!.jsonObject["thinkingLevel"]!!.jsonPrimitive.content)
        assertEquals("application/json", gen["responseMimeType"]!!.jsonPrimitive.content)
        assertTrue("temperature" !in gen)
        assertEquals(listOf("rajma", "rice", "roti"), seen.items.map { it.term })
        assertEquals(listOf(160.0, 190.0, 80.0), seen.items.map { it.grams })
        assertEquals("Roti ×2", seen.items[2].displayName)
    }

    @Test fun `no key means a clear message and no request`() {
        val e = assertFailsWith<CloudError> { GeminiClient({ "  " }, base = "http://127.0.0.1:9").read(byteArrayOf(1), "p") }
        assertContains(e.message!!, "Photo reading")
    }

    @Test fun `api errors become plain words`() {
        val bad = serve(400, """{"error":{"message":"API key not valid. Please pass a valid API key.","status":"INVALID_ARGUMENT"}}""")
        assertContains(assertFailsWith<CloudError> { GeminiClient({ "k" }, base = bad).read(byteArrayOf(1), "p") }.message!!, "didn't accept the key")
        server?.stop(0)
        val busy = serve(429, """{"error":{"status":"RESOURCE_EXHAUSTED"}}""")
        val e = assertFailsWith<CloudError> { GeminiClient({ "k" }, base = busy).read(byteArrayOf(1), "p") }
        assertEquals(429, e.code); assertContains(e.message!!, "limit")
    }

    @Test fun `slow, offline or garbled answers keep the phone's reading`() {
        val slow = serve(200, answer("""{"items":[]}"""), delayMs = 1500)
        assertContains(assertFailsWith<CloudError> { GeminiClient({ "k" }, base = slow, timeoutMs = 300).read(byteArrayOf(1), "p") }.message!!, "too long")
        server?.stop(0)
        assertContains(assertFailsWith<CloudError> { GeminiClient({ "k" }, base = "http://127.0.0.1:1").read(byteArrayOf(1), "p") }.message!!, "No connection")
        val junk = serve(200, "<html>oops</html>")
        assertContains(assertFailsWith<CloudError> { GeminiClient({ "k" }, base = junk).read(byteArrayOf(1), "p") }.message!!, "couldn't be read")
    }

    @Test fun `parse is safe on its own and drops utensils`() {
        assertEquals(0, Cloud.parse(answer("""{"items":[]}"""))!!.items.size)
        assertNull(Cloud.parse(answer("not json")))
        val s = Cloud.parse("""{"items":[{"n":"steel plate","g":300},{"n":"dal","g":150},{"n":"x","g":-5}]}""")!!
        assertEquals(listOf("dal"), s.items.map { it.term })
    }

    @Test fun `the prompt carries the guesses, the user's words and the dishware`() {
        val p = Cloud.prompt(listOf("Rajma (kidney bean curry)", "Rice, plain (boiled chawal)"), "2 roti", Dishware(28, 180, 300),
            current = listOf("Veg pulao 250 g"), correction = "it's rajma not pulao")
        assertContains(p, "Rajma (kidney bean curry); Rice, plain (boiled chawal)")
        assertContains(p, "\"2 roti\""); assertContains(p, "28 cm"); assertContains(p, "katori 180 ml")
        assertContains(p, "Veg pulao 250 g"); assertContains(p, "\"it's rajma not pulao\"")
        assertContains(p, "Do not calculate calories")
        assertContains(Cloud.prompt(emptyList(), null, Dishware(), menu = listOf("Ghee", "Dahi (curd, whole milk)")), "exact database names when one fits; otherwise a plain common name: Ghee; Dahi (curd, whole milk).")
    }

    @Test fun pastedKeysAreCleaned() {
        val k = "AQ." + "x".repeat(50)   // a made-up key of the newer shape
        assertEquals(k, Cloud.cleanKey(k))
        assertEquals(k, Cloud.cleanKey("  \"$k\"\n"))
        assertEquals(k, Cloud.cleanKey(k.substring(0, 20) + "\n" + k.substring(20)))   // broken across two lines
        assertEquals(k, Cloud.cleanKey("GEMINI_API_KEY=$k"))
        assertEquals(k, Cloud.cleanKey("API key: $k"))
        assertEquals(k, Cloud.cleanKey("\u200B$k\uFEFF"))
        val old = "AIza" + "y".repeat(35)
        assertEquals(old, Cloud.cleanKey(" $old "))
    }

    @Test fun shortenedOrPartialKeysAreCaught() {
        kotlin.test.assertNotNull(Cloud.keyProblem("...xYz9"))
        kotlin.test.assertNotNull(Cloud.keyProblem("AQ.Ab8R…xYz9"))
        kotlin.test.assertNotNull(Cloud.keyProblem("AQ.Ab8RN6"))
        kotlin.test.assertNull(Cloud.keyProblem("AQ." + "x".repeat(50)))
        assertContains(Cloud.explain(401, "ACCESS_TOKEN_TYPE_UNSUPPORTED"), "copy button")
    }
}
