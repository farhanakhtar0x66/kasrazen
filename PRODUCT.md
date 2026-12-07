# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users
Beginners to bodyweight training, released publicly (Play Store or similar). They want a place to start: a plan that finds their level, then adapts to them exercise by exercise, without a gym or much equipment. Many are Indian home users who eat home food and log it in Indian terms (katori, roti, Hinglish dish names).

## Product Purpose
Kasrazen (Kasrat + kaizen, "continuous improvement") turns a bodyweight progressions catalogue into a personal path: a short placement test, then sessions that progress each exercise on its own, so one lagging muscle never holds back the rest. FUEL logs food beside training: photo, barcode, nutrition label or search, with calories always taken from the food database. Success is a beginner who keeps showing up and keeps getting a little stronger, and a meal logged in seconds.

## Positioning
Per-exercise progressive overload with lagging-muscle balancing, built from the r/bodyweightfitness progressions and a muscle skill tree, plus Indian-first food logging. The on-phone dish recognizer is trained on Indian dishes, and portions use Indian measures.

## Operating Context
- Used mid-workout, on the floor or at a bar: the phone is at arm's length, hands are sweaty, attention is on the movement. The guided player, the rest timer and set logging happen here.
- Food is logged at the plate, often a home thali with several dishes, sometimes before eating and sometimes after.
- Photo reading: the on-phone recognizer guesses instantly; with the user's own Gemini key, Gemini reads the plate and the phone's model learns from it. A typed "What's wrong?" fixes the plate. An empty day offers one-tap staples (roti, dal, rice, dahi, egg, paneer, soya chunks).

## Capabilities and Constraints
- Native Android (Kotlin, Jetpack Compose), single activity, about 22 MB; test devices start at 4 GB RAM (Android 16 emulator) and include a mid-range realme P3 Ultra. Beta (v0.4).
- Training: onboarding, placement tests, an adaptive engine, a guided set-by-set player, a path/skill tree, an RPG-style rank from strength and XP from sessions (no penalties).
- FUEL: offline foods.db (USDA + Indian Nutrient Databank + a curated Indian core), barcode and nutrition-label reading, a dish recognizer (about 110 classes), optional Gemini reading with the user's own key, corrections that teach the recognizer, a cooking-oil adjustment, and plate/katori/glass sizes.
- No accounts. Two things can leave the phone, both the user's choice: plate photos to Google when they add their own Gemini key (offered, skippable, in onboarding), and opt-in anonymous beta sharing (photos, readings, fixes, crashes, usage counts) to the developer's Supabase project for retraining. See PRIVACY.md.
- Undecided: release channel details, monetisation (constrained to free, see Brand Commitments).

## Brand Commitments
- Name: Kasrazen.
- Free. The dish recognizer is trained on non-commercial datasets (Khana, Food Portion Benchmark), so the app must stay free while that model ships.
- Indian food first: Indian dishes, katori/roti portions and Hinglish names are first-class, not an add-on.
- Fast above all: every flow is quick. A plate is read in about a second; a set is logged with one tap.

## Evidence on Hand
- Credits: the progressions sheet by u/shellerik (r/bodyweightfitness), the skill-tree concept by u/KNightNox, USDA FoodData Central, the Indian Nutrient Databank, Open Food Facts, Khana, FPB and Wikimedia Commons.
- No testimonials, user counts, reviews or benchmarks exist yet; do not invent any.

## Product Principles
1. Every action is fast: the beginner's attention belongs on the movement or the meal, not the app.
2. Progress is personal and per exercise: never hold the strong parts back to wait for the weak.
3. Honest numbers: calories come from data; estimates are shown as estimates and are easy to correct.
4. Indian home life is the default case, not an edge case.
5. Correcting the app teaches it, so the same mistake doesn't happen twice.

## Accessibility & Inclusion
Usable mid-workout: glanceable at arm's length with sweaty hands, so tap targets are large, contrast is high and the important number reads at a glance. Plus standard needs: TalkBack labels, readable contrast, and reduced motion respected.
