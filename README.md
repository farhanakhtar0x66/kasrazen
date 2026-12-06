# Kasrazen

Kasrazen (Kasrat + kaizen, "continuous improvement") is an Android app for bodyweight training and Indian-first food logging.

- **Train:** a short placement test, then a plan where every exercise progresses on its own, so one lagging muscle never holds the rest back. A guided set-by-set player, a rest timer, and a skill-tree path.
- **Fuel:** log food by photo, barcode, nutrition label or search. Calories always come from the food database. Photos are read on the phone in about a second; with your own Gemini key, Gemini reads them and the phone's model learns from it. If a plate is wrong, type what's wrong ("it's rajma not dal, 2 roti").

Test builds are published as [releases](https://github.com/farhanakhtar0x66/kasrazen/releases).

## Build

```bash
JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew :app:assembleRelease
```

Debug builds can read a Gemini key from `local.properties` (`GEMINI_API_KEY=…`, git-ignored). Release builds never contain one. The ML pipeline (food database, dish recognizer, photo router) lives in [`ml-pipeline/`](ml-pipeline/README.md).

## Credits

**Training**
- Progressions: the r/bodyweightfitness "Bodyweight Fitness Progressions" sheet by u/shellerik.
- Skill-tree idea: u/KNightNox.
- Exercise videos belong to their creators.

**Food data**
- [USDA FoodData Central](https://fdc.nal.usda.gov/) (public domain).
- [Indian Nutrient Databank](https://github.com/lindsayjaacks/Indian-Nutrient-Databank-INDB-) (Jaacks et al., 2024).
- [Open Food Facts](https://world.openfoodfacts.org/) (ODbL).

**Plate recognizer training data**
- [Khana](https://khana.omkarprabhu.in/) (Prabhu et al.): non-commercial research use.
- [Food Portion Benchmark](https://huggingface.co/datasets/issai/Food_Portion_Benchmark) (ISSAI): CC BY-NC 4.0.
- Wikimedia Commons photos: CC BY / BY-SA / CC0, with per-photo attribution in `ml-pipeline/data/raw/dish/SOURCES.csv`.

Khana and FPB allow non-commercial use only, so Kasrazen is free.

**Fonts:** Archivo and DM Mono (SIL Open Font License).

Kasrazen is not medical advice.
