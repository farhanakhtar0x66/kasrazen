package app.kasrazen.fuel

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.Base64

/** The user's plate and katori, measured once in settings. Defaults are a common steel thali and katori. */
data class Dishware(val plateCm: Int = 26, val katoriMl: Int = 150, val glassMl: Int = 250)

/** Why a cloud read didn't happen, in words for the screen. The phone's own reading is kept. */
/** [detail]: the API's own error text (never the key), for the log. */
class CloudError(message: String, val code: Int = 0, val detail: String = "") : Exception(message)

/**
 * Gemini as the second reader of a plate photo, with the user's own API key. Plain JSON over HTTPS (no SDK), so it
 * runs and is tested on the JVM. It names foods and estimates grams only; calories always come from the database.
 *
 * Only the photo and this prompt are sent: no name, diary or account data.
 */
class GeminiClient(
    private val key: () -> String?,
    private val model: String = MODEL,
    private val base: String = BASE,
    private val timeoutMs: Int = 15_000,
) {
    /** Blocking; call it off the main thread. Throws [CloudError] with a message fit for the user. */
    fun read(jpeg: ByteArray, prompt: String): Seen {
        val k = key()?.trim().orEmpty()
        if (k.isEmpty()) throw CloudError("No Gemini key yet. Add yours in You → Photo reading.")
        val body = Cloud.request(Base64.getEncoder().encodeToString(jpeg), prompt).toString().toByteArray()
        return post(body, k)
    }

    private fun post(body: ByteArray, k: String): Seen {
        val c = (URL("$base/v1beta/models/$model:generateContent").openConnection() as HttpURLConnection)
        try {
            c.requestMethod = "POST"
            c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("x-goog-api-key", k)   // in a header, never in the URL
            c.outputStream.use { it.write(body) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw CloudError(Cloud.explain(code, text), code, text.replace(k, "<key>").take(600))
            return Cloud.parse(text) ?: throw CloudError("Gemini's answer couldn't be read. The phone's reading is kept.")
        } catch (e: SocketTimeoutException) {
            throw CloudError("Gemini took too long. The phone's reading is kept.")
        } catch (e: IOException) {
            throw CloudError("No connection to Gemini. The phone's reading is kept.")
        } finally {
            c.disconnect()
        }
    }

    companion object {
        const val MODEL = "gemini-3.5-flash-lite"
        const val BASE = "https://generativelanguage.googleapis.com"
    }
}

/** The pieces of a Gemini call that don't need the network: prompt, request body, answer parsing, error words. */
object Cloud {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * What Gemini is asked. [guesses] are the phone recognizer's best rows (exact database names), so a right guess
     * comes back spelled the way the database grounds it. [current] and [correction] are set when the user says what's
     * wrong with the plate on screen.
     */
    fun prompt(guesses: List<String>, hint: String?, dishware: Dishware, current: List<String> = emptyList(), correction: String? = null,
               menu: List<String> = emptyList()): String = buildString {
        appendLine("List every food and drink in this photo for a nutrition log. Name each food separately (dal and rice are two foods) and estimate its cooked weight in grams.")
        appendLine("Use the common Indian name for Indian dishes. Plates, bowls, katoris and spoons are not food. Do not calculate calories.")
        appendLine("For countable foods (roti, idli, puri, egg, samosa) give the count too. oil is how oily or ghee-rich it looks: l, m or h.")
        appendLine("Sizes: plate ${dishware.plateCm} cm across, katori ${dishware.katoriMl} ml, glass ${dishware.glassMl} ml.")
        if (guesses.isNotEmpty()) appendLine("A quick on-phone guess, which may be wrong: ${guesses.joinToString("; ")}. Where one of these is right, use that exact name.")
        // The app's database names: an answer spelled like one of these is looked up exactly, never mis-matched.
        if (menu.isNotEmpty()) appendLine("Name each food with one of these exact database names when one fits; otherwise a plain common name: ${menu.joinToString("; ")}.")
        hint?.takeIf { it.isNotBlank() }?.let { appendLine("The person says: \"${it.trim().take(200)}\". Trust this.") }
        if (current.isNotEmpty()) appendLine("Currently logged: ${current.joinToString("; ")}.")
        correction?.takeIf { it.isNotBlank() }?.let { appendLine("The person says this is wrong: \"${it.trim().take(300)}\". Fix the list to match what they say and what you see.") }
        append("If there is no food, return an empty list.")
    }

    /** The request body: the photo inline, structured JSON out, minimal thinking (Gemini 3.x), no sampling overrides. */
    fun request(imageB64: String, prompt: String): JsonObject = buildJsonObject {
        putJsonArray("contents") {
            add(buildJsonObject {
                put("role", "user")
                putJsonArray("parts") {
                    add(buildJsonObject { putJsonObject("inlineData") { put("mimeType", "image/jpeg"); put("data", imageB64) } })
                    add(buildJsonObject { put("text", prompt) })
                }
            })
        }
        putJsonObject("generationConfig") {
            put("responseMimeType", "application/json")
            put("responseSchema", SCHEMA)
            put("maxOutputTokens", 600)
            putJsonObject("thinkingConfig") { put("thinkingLevel", "minimal") }
        }
    }

    /** {"items":[{"n":name,"g":grams,"cnt":count,"oil":"l|m|h","conf":0..1}]}: short keys, few output tokens. */
    val SCHEMA: JsonObject = buildJsonObject {
        put("type", "OBJECT")
        putJsonObject("properties") {
            putJsonObject("items") {
                put("type", "ARRAY")
                putJsonObject("items") {
                    put("type", "OBJECT")
                    putJsonObject("properties") {
                        putJsonObject("n") { put("type", "STRING") }
                        putJsonObject("g") { put("type", "NUMBER") }
                        putJsonObject("cnt") { put("type", "INTEGER"); put("nullable", true) }
                        putJsonObject("oil") { put("type", "STRING"); put("enum", buildJsonArray { add(JsonPrimitive("l")); add(JsonPrimitive("m")); add(JsonPrimitive("h")) }) }
                        putJsonObject("conf") { put("type", "NUMBER") }
                    }
                    put("required", buildJsonArray { add(JsonPrimitive("n")); add(JsonPrimitive("g")) })
                }
            }
        }
        put("required", buildJsonArray { add(JsonPrimitive("items")) })
    }

    /**
     * Gemini's reply → foods, made safe by [Vision.clean]. Accepts the full API response or just the inner JSON text.
     * Null when there's nothing readable (an empty list is a valid "no food" answer).
     */
    fun parse(response: String): Seen? {
        val root = runCatching { json.parseToJsonElement(response).jsonObject }.getOrNull() ?: return null
        val inner = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray
            ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }?.joinToString("")
        val obj = if (inner != null) runCatching { json.parseToJsonElement(inner.trim().removePrefix("```json").removeSuffix("```")).jsonObject }.getOrNull() ?: return null else root
        val arr = obj["items"] as? JsonArray ?: return null
        val items = arr.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val name = o["n"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val grams = o["g"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            val oil = o["oil"]?.jsonPrimitive?.contentOrNull
            val count = o["cnt"]?.jsonPrimitive?.intOrNull
            SeenItem(
                displayName = if (count != null && count > 1) "$name ×$count" else name,
                term = name, prep = "other", grams = grams,
                hiddenFat = oil == "h",
                confidence = o["conf"]?.jsonPrimitive?.doubleOrNull ?: 0.7,
            )
        }
        return Vision.clean(Seen(items.joinToString(" + ") { it.term }, items))
    }

    /**
     * A pasted key with what pasting drags along removed: spaces and line breaks (also inside it), invisible
     * characters, quotes, and a "GEMINI_API_KEY=" or "API key:" label in front.
     */
    fun cleanKey(raw: String): String {
        val s = raw.replace(Regex("[\\s\u200B-\u200D\u2060\uFEFF]"), "")
            .replace(Regex("^(?i)[a-z_\\-]*key[a-z_\\-]*[:=]"), "")
        return s.filter { (it.code < 128 && it.isLetterOrDigit()) || it in "._-" }
    }

    /** Why a pasted key can't be right, before asking Google: the masked copy from a key list, or far too short. */
    fun keyProblem(raw: String): String? = when {
        "…" in raw || "..." in raw || "•" in raw || "*" in raw -> "That's the shortened key from the list. In AI Studio, tap the copy button next to the key."
        cleanKey(raw).length < 30 -> "That's too short for a key. Copy the whole key from AI Studio."
        else -> null
    }

    /** API errors in plain words; the API's own message goes to the log, not the screen. */
    fun explain(code: Int, body: String): String = when (code) {
        400 -> if ("API_KEY" in body || "API key" in body) "Gemini didn't accept the key. Check it in You → Photo reading."
               else "Gemini couldn't read this photo. The phone's reading is kept."
        // Google answers 401 ACCESS_TOKEN_TYPE_UNSUPPORTED for any "AQ." text it can't accept: cut short, mistyped,
        // deleted, or not a key at all. Whole "AQ." and "AIza" keys both work.
        401 -> if ("ACCESS_TOKEN_TYPE_UNSUPPORTED" in body) "Google didn't accept this key. Make a new key in AI Studio, copy it with its copy button, and paste it here."
               else "Gemini didn't accept the key. Check it in You → Photo reading."
        403 -> "Gemini didn't accept the key. Check it in You → Photo reading."
        404 -> "This Gemini model isn't available to your key."
        429 -> "Gemini's free limit is used up for now. Try again in a minute."
        in 500..599 -> "Gemini is having trouble. The phone's reading is kept."
        else -> "Gemini said no ($code). The phone's reading is kept."
    }
}
