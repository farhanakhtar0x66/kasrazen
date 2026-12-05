package app.kasrazen.fuel

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VisionTest {
    private val rajmaPlate = """
        Here you go:
        ```json
        {"meal_name":"Rajma chawal with dahi","items":[
          {"display_name":"Rajma","canonical_search_term":"Rajma","prep_method":"curry","estimated_grams":152,"likely_hidden_fats":true,"confidence":0.9,
           "fallback_kcal_per_100g":140,"fallback_macros_per_100g":{"protein_g":6,"carbs_g":16,"fat_g":6}},
          {"display_name":"Rice","canonical_search_term":"rice","prep_method":"BOILED","estimated_grams":205,"likely_hidden_fats":false,"confidence":0.95,
           "fallback_kcal_per_100g":130,"fallback_macros_per_100g":{"protein_g":2.7,"carbs_g":28,"fat_g":0.3}},
          {"display_name":"Dahi","canonical_search_term":"dahi","prep_method":"raw","estimated_grams":148,"likely_hidden_fats":false,"confidence":1.7,"extra":"ignored",
           "fallback_kcal_per_100g":61,"fallback_macros_per_100g":{"protein_g":3.5,"carbs_g":4.7,"fat_g":3.3}}
        ]}
        ```
    """.trimIndent()

    @Test fun `schema is valid json`() {
        val o = Json.parseToJsonElement(Vision.SCHEMA) as JsonObject
        assertTrue("items" in (o["properties"] as JsonObject))
    }

    @Test fun `parses a fenced reply and makes values safe`() {
        val seen = assertNotNull(Vision.parse(rajmaPlate))
        assertEquals(listOf("rajma", "rice", "dahi"), seen.items.map { it.term })
        assertEquals("boiled", seen.items[1].prep)
        assertEquals(1.0, seen.items[2].confidence)
        assertTrue(seen.items[0].hiddenFat)
    }

    @Test fun `a reply cut off by the output cap keeps its finished items`() {
        // The real Gemma 4 E2B reply on a rajma-chawal photo that hit the old 300-token cap.
        val cut = """{ "meal_name": "Indian Rice and Rajma", "items": [ { "display_name": "rice", "canonical_search_term": "rice",
            "prep_method": "boiled", "estimated_grams": 200, "likely_hidden_fats": false, "confidence": 0.95 , "fallback_kcal_per_100g": 130,
            "fallback_macros_per_100g": { "protein_g": 2.7, "carbs_g": 28.0, "fat_g": 0.3 } }, { "display_name": "rajma {red}",
            "canonical_search_term": "rajma", "prep_method": "curry", "estimated_grams": 150, "likely_hidden_fats": true, "confidence": 0.9 ,
            "fallback_kcal_per_100g": 220, "fallback_macros_per_100g": { "protein_g": 18.0, "carbs_g":"""
        val s = assertNotNull(Vision.parse(cut))
        assertEquals("Indian Rice and Rajma", s.mealName)
        assertEquals(listOf("rice"), s.items.map { it.term })
        assertEquals(200.0, s.items[0].grams)
        assertNull(Vision.parse("""{ "meal_name": "x", "items": [ { "display_name": "ri"""))
    }

    @Test fun `repeats go and a curry's gravy joins the curry`() {
        fun item(t: String, g: Double, prep: String = "other") = SeenItem(term = t, displayName = t, grams = g, prep = prep)
        // Real Gemma 4 E2B lists from the online test plates.
        assertEquals(listOf("roti" to 150.0, "chole" to 150.0, "onion" to 30.0),
            Vision.tidy(listOf(item("roti", 150.0), item("roti", 150.0), item("chole", 150.0), item("onion", 30.0), item("onion", 30.0))).map { it.term to it.grams })
        assertEquals(listOf("basmati rice" to 350.0, "rajma" to 250.0),
            Vision.tidy(listOf(item("basmati rice", 350.0), item("rajma", 150.0), item("rajma gravy", 100.0))).map { it.term to it.grams })
        assertEquals(listOf("rajma" to 250.0, "basmati rice" to 150.0),
            Vision.tidy(listOf(item("rajma", 150.0), item("basmati rice", 150.0), item("gravy", 100.0, "curry"))).map { it.term to it.grams })
        assertEquals(listOf("basmati rice" to 150.0, "rajma masala" to 150.0, "cucumber raita" to 80.0),
            Vision.tidy(listOf(item("basmati rice", 150.0), item("rajma masala", 100.0, "curry"), item("rajma masala gravy", 50.0, "curry"), item("cucumber raita", 80.0))).map { it.term to it.grams })
        // Written with an underscore, as Gemma did once: still folds in.
        assertEquals(listOf("dal" to 300.0, "rice" to 150.0),
            Vision.parse("dal | 150 | boiled\nrice | 150 | steamed\ndal_gravy | 150 | curry\nmeal: x")!!.items.map { it.term to it.grams })
        // Two different rotis stay two items.
        assertEquals(2, Vision.tidy(listOf(item("roti", 40.0), item("roti", 45.0))).size)
    }

    @Test fun `the model's own numbers for a wet dish are capped`() {
        val curry = SeenItem(term = "green curry", displayName = "green curry", grams = 150.0, prep = "curry", fallbackKcal = 350.0,
            fallbackMacros = FallbackMacros(10.0, 40.0, 16.0))
        val f = assertNotNull(Ground.fallbackFood(curry))
        assertEquals(220.0, f.per100.kcal, 0.01)
        assertEquals(10.0 * 220 / 350, f.per100.protein, 0.01)   // macros shrink by the same factor
        // Fried food keeps a believable number, but not the 646 kcal/100 g Gemma gave a medu vada it took for a donut.
        assertEquals(600.0, Ground.fallbackFood(curry.copy(term = "donut", prep = "fried", fallbackKcal = 646.0, fallbackMacros = null))!!.per100.kcal, 0.01)
        assertEquals(880.0, Ground.fallbackFood(curry.copy(term = "mustard oil", prep = "other", fallbackKcal = 880.0, fallbackMacros = null))!!.per100.kcal, 0.01)
        assertEquals(500.0, Ground.fallbackFood(curry.copy(prep = "fried", fallbackKcal = 500.0, fallbackMacros = null))!!.per100.kcal, 0.01)
    }

    @Test fun `reads the short line format`() {
        val reply = """
            ```
            meal: Dal chawal with dahi
            - dal | 200 | curry | 120 | 6 | 15 | 4
            * rice | 150 g | boiled | 130 | 2.7 | 28 | 0.3
            | dahi | 100 | raw | 61 |
            food | grams | prep | kcal | protein | carbs | fat
            ghee | 10
            spoon | 15 | other
            ```
        """.trimIndent()
        val s = assertNotNull(Vision.parse(reply))
        assertEquals("Dal chawal with dahi", s.mealName)
        assertEquals(listOf("dal" to 200.0, "rice" to 150.0, "dahi" to 100.0, "ghee" to 10.0), s.items.map { it.term to it.grams })
        assertEquals(listOf("curry", "boiled", "raw", "other"), s.items.map { it.prep })
        assertEquals(2.7, s.items[1].fallbackMacros!!.protein)
        assertEquals(61.0, s.items[2].fallbackKcal); assertNull(s.items[2].fallbackMacros)
        // Nothing on the plate, and a reply that is neither format.
        assertEquals(0, Vision.parse("meal: none")!!.items.size)
        assertNull(Vision.lines("I can't tell what this is."))
    }

    @Test fun `what the model is trained to write reads back the same`() {
        val seen = Seen("Rajma chawal", listOf(
            SeenItem(displayName = "rajma", term = "rajma", prep = "curry", grams = 150.0, fallbackKcal = 144.0, fallbackMacros = FallbackMacros(6.0, 16.4, 5.8)),
            SeenItem(displayName = "rice", term = "rice", prep = "boiled", grams = 200.0, fallbackKcal = 130.0, fallbackMacros = FallbackMacros(2.7, 28.0, 0.3))))
        val text = Vision.render(seen)
        assertEquals("rajma | 150 | curry | 144 | 6 | 16.4 | 5.8\nrice | 200 | boiled | 130 | 2.7 | 28 | 0.3\nmeal: Rajma chawal", text)
        val back = Vision.parse(text)!!
        assertEquals(seen.items.map { it.term to it.grams }, back.items.map { it.term to it.grams })
        assertEquals(seen.items.map { it.fallbackMacros }, back.items.map { it.fallbackMacros })
    }

    @Test fun `junk and empty replies`() {
        assertNull(Vision.parse("I can't see any food."))
        assertEquals(0, Vision.parse("""{"meal_name":"","items":[]}""")!!.items.size)
        // Items with no name or no weight are dropped; silly weights are capped.
        val s = Vision.parse("""{"items":[{"canonical_search_term":"","estimated_grams":100},{"canonical_search_term":"rice","estimated_grams":0},
            {"canonical_search_term":"dal","estimated_grams":99999,"prep_method":"stewed","fallback_kcal_per_100g":5000}]}""")!!
        assertEquals(1, s.items.size)
        assertEquals(2000.0, s.items[0].grams)
        assertEquals("other", s.items[0].prep)
        assertNull(s.items[0].fallbackKcal)
    }

    @Test fun `grounded item uses database numbers, not the model's`() {
        val seen = Vision.parse(rajmaPlate)!!
        val rajmaDb = Food(75, "Rajma (kidney bean curry)", Nutrients(143.7, 5.95, 16.41, 5.78))
        val item = Ground.grounded(rajmaDb, seen.items[0])
        assertEquals(150.0, item.grams) // 152 g rounds to the nearest 5
        assertEquals(215.55, item.nutrients.kcal, 1e-6)
        assertEquals(Trust.GROUNDED, item.trust)
    }

    @Test fun `fallback food is amber and its kcal agrees with its macros`() {
        val s = SeenItem("Mystery curry", "mystery curry", "curry", 200.0, true, 0.4, 900.0, FallbackMacros(5.0, 10.0, 8.0))
        val f = assertNotNull(Ground.fallbackFood(s))
        assertEquals(4 * 5 + 4 * 10 + 9 * 8.0, f.per100.kcal) // 900 disagreed with the macros, so Atwater wins
        assertEquals(Trust.GUESS, Ground.guess(f, s).trust)
        assertNull(Ground.fallbackFood(SeenItem(term = "x", grams = 10.0)))
    }

    @Test fun `a named plate splits over its combo in proportion`() {
        val rajma = Item(Food(1, "Rajma", Nutrients(143.7)), 150.0)
        val rice = Item(Food(2, "Rice", Nutrients(130.0)), 200.0)
        val dahi = Item(Food(3, "Dahi", Nutrients(61.0)), 150.0)
        val split = Ground.splitCombo(listOf(rajma, rice, dahi), 600.0)
        assertEquals(listOf(180.0, 240.0, 180.0), split.map { it.grams })
        assertTrue(split.all { it.source == Source.PHOTO })
    }

    @Test fun `prompt carries the scale hint`() {
        assertTrue("27 cm" in Vision.prompt(ScaleHint.Depth(27.2)))
        assertTrue("katori 10 cm" in Vision.prompt(ScaleHint.Anchors))
    }

    @Test fun `router short-circuits packets and only wakes the model for a plate`() {
        assertEquals(Route.BARCODE_PACKAGE, Router.decide(RouteSignals(barcode = "8901719134845", food = 0.9)).route)
        assertEquals(Route.NUTRITION_LABEL, Router.decide(RouteSignals(label = Label.Read(Nutrients(450.0, 7.0, 70.0, 15.0), null, 4))).route)
        assertEquals(Route.BLURRY_UNUSABLE, Router.decide(RouteSignals(sharpness = 12.0, food = 0.95)).route)
        assertEquals(Route.PLATED_MEAL, Router.decide(RouteSignals(food = 0.93, foodLabels = 3)).route)
        assertEquals(Route.NOT_FOOD, Router.decide(RouteSignals(food = 0.6)).route)
        // A food-looking packet covered in print stays below the threshold.
        assertEquals(Route.NOT_FOOD, Router.decide(RouteSignals(food = 0.95, textWords = 60)).route)
    }

    @Test fun `classifier router - reads win, plated needs the threshold`() {
        fun p(plated: Double, pack: Double = 0.0, label: Double = 0.0, blurry: Double = 0.0) = mapOf(
            Route.PLATED_MEAL to plated, Route.BARCODE_PACKAGE to pack, Route.NUTRITION_LABEL to label,
            Route.BLURRY_UNUSABLE to blurry, Route.NOT_FOOD to (1 - plated - pack - label - blurry))
        val table = Label.Read(Nutrients(450.0, 7.0, 70.0, 15.0), null, 4)
        // A barcode or label that was read beats whatever the classifier thought.
        assertEquals(Route.BARCODE_PACKAGE, Router.fromClassifier(p(0.95), 0.9, "8901719134845", null).route)
        assertEquals(Route.NUTRITION_LABEL, Router.fromClassifier(p(0.9), 0.9, null, table).route)
        // Plated only at ≥ 0.85; a hesitant plate is "not food" (the user can still insist).
        assertEquals(Route.PLATED_MEAL, Router.fromClassifier(p(0.91), 0.9, null, null).route)
        assertEquals(Route.NOT_FOOD, Router.fromClassifier(p(0.6), 0.9, null, null).route)
        // Seen as a packet but nothing read: keeps the route, carries no barcode.
        val pack = Router.fromClassifier(p(0.05, pack = 0.8), 0.9, null, null)
        assertEquals(Route.BARCODE_PACKAGE, pack.route); assertNull(pack.barcode)
        assertEquals(Route.BLURRY_UNUSABLE, Router.fromClassifier(p(0.2, blurry = 0.7), 0.1, null, null).route)
        // A label with too few fields isn't a read.
        assertNull(Router.fromClassifier(p(0.9), 0.9, null, table.copy(found = 2)).label)
    }
}
