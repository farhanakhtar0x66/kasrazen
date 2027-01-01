# Kasrazen

Kasrazen (Kasrat + kaizen, "continuous improvement") is a free Android app for bodyweight training and Indian-first food logging. It's in beta.

- **Train:** a short placement test, then a plan where every exercise progresses on its own, so one lagging muscle never holds the rest back. A guided set-by-set player with a 3D demo, a rest timer, and a skill-tree path with a rank that follows your strength.
- **Fuel:** log food by photo, barcode, nutrition label, search, or one tap (roti, dal, rice, dahi, egg, paneer, soya chunks). Calories always come from the food database. The phone reads a plate in about a second; with your own free Gemini key, Gemini reads it and the phone's model learns from it. If a plate is wrong, type what's wrong ("it's rajma not dal, 2 roti").

## What's in it

- **Home:** today's workout on a card with your own 3D athlete, and one ring that shows how much of today is done. Say if you feel sore, OK or fresh, and the workout changes size.
- **Workout:** one set at a time. Easy, Solid or Max logs it, and that answer sets your next targets. The finish page says what changes next time, and why.
- **Run:** runs and walks on one clock. Outside, GPS draws your route and measures it, also with the screen off. On a ground or treadmill, count laps.
- **Food:** roti, dal and rice with one tap, in katoris and plates. Search, or photograph a plate.
- **You:** your rank, every move you're building, your weight, and your history.

Every one of the 543 exercises is shown by a live athlete shaped by your body details, which you can turn. The first screen with an exercise's name leads to its tips and the whole ladder it belongs to.

## Install

1. Download the newest `kasrazen-test.apk` from [Releases](https://github.com/farhanakhtar0x66/kasrazen/releases) on your phone.
2. Open it and allow installing from your browser when Android asks.

Needs Android 8 or newer on a 64-bit phone (any phone from the last several years). Barcode and nutrition-label scanning need Google Play services.

Found a bug or have an idea? [Open an issue](https://github.com/farhanakhtar0x66/kasrazen/issues). Kasrazen is a free beta built by one person, so feedback really helps.

## First run

A few questions: goal, experience, gear, what hurts, your body (optional), your week, and anything else you train. Then, unless you're brand new, tap the hardest of five pictured steps you can do 5 clean reps of, for each movement. No max tests: the first workouts fine-tune it.

A Gemini key for more accurate plate reading is optional and lives in You → Settings → Reading photos. Sharing with the developer is off until you turn it on. See [Privacy](PRIVACY.md).

Gear comes in types where it matters: a doorway pull-up bar can't take muscle-ups or levers the way a fixed bar can, and suspension straps can't take ring dips. Moves your setup can't do are swapped for alternatives, and "Can't do it here" in a workout swaps one on the spot.

## Build

```bash
JAVA_HOME=/path/to/jdk-17-or-newer ./gradlew :app:assembleRelease
```

The APK is about 27 MB, 64-bit ARM only. Barcode and label reading come from Google Play services and download on first use.

`local.properties` (git-ignored) can hold:

| key | for |
|---|---|
| `GEMINI_API_KEY` | debug builds only: the developer's own Gemini key. Release builds never contain one. |
| `SUPABASE_URL`, `SUPABASE_KEY` | opt-in beta sharing: the project URL and its **publishable** key. Leave them out and sharing is hidden. |

Release signing reads `keystore.properties` (git-ignored) when it exists, else the debug key:

```properties
storeFile=kasrazen-release.jks
storePassword=…
keyAlias=kasrazen
keyPassword=…
```

Make the keystore once with `keytool -genkeypair -v -keystore kasrazen-release.jks -alias kasrazen -keyalg RSA -keysize 4096 -validity 10000`, and keep it and its passwords somewhere safe: Play needs the same key for every update.

## Beta sharing (Supabase)

1. Create a Supabase project (free tier is enough).
2. SQL Editor → paste [`supabase/schema.sql`](supabase/schema.sql) → Run. It makes the `plates` and `events` tables and a private `plates` photo bucket, and lets the app's key **add** rows and photos only: it can't read, change or delete anything.
3. Project Settings → API keys: put the project URL and the publishable key in `local.properties` as `SUPABASE_URL` and `SUPABASE_KEY`, and build.

The secret key is only for retraining and stays in your shell (see [`ml-pipeline/README.md`](ml-pipeline/README.md#retraining-from-shared-plates)).

## Repository

| path | what |
|---|---|
| `app/` | the Android app (Kotlin, Jetpack Compose) |
| `engine/` | the training engine: placement, progression, balancing, rank and XP (pure Kotlin, JVM tests) |
| `fuel/` | food maths, plate reading contract, Gemini client, the "what's wrong" parser (pure Kotlin, JVM tests) |
| `figure/` | the 3D exercise figure |
| `ml-pipeline/` | food database, dish recognizer and photo router: data, training, export ([README](ml-pipeline/README.md)) |
| `supabase/` | the beta-sharing schema |

Tests: `./gradlew :engine:test :fuel:test` and, in `ml-pipeline/`, `.venv/bin/python -I -m pytest -q tests`.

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

**Font:** Anek Latin (SIL Open Font License).

## Licence

The source code is [MIT](LICENSE). The data and models it ships with keep their own terms:

- The dish recognizer (`app/src/main/assets/dish/`) is trained on Khana and the Food Portion Benchmark, which allow **non-commercial use only**. That's why Kasrazen is free, and anyone building on it must keep that model non-commercial or retrain it on open data.
- The food database includes Open Food Facts (ODbL: credit it and share changes to the database alike).

See [NOTICE.md](NOTICE.md) for the full list, and [PRIVACY.md](PRIVACY.md) for what the app sends and when.

Kasrazen is not medical advice.
