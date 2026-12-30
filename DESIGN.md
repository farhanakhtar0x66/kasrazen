---
name: Kasrazen
description: A home training and Indian food app where one ring shows today's work, and the athlete on the card is shaped like you.
colors:
  ink: "#0D1D33"
  soft: "#55606F"
  paper: "#FFFFFF"
  fill: "#F2F0ED"
  line: "#DEDAD4"
  red: "#D23110"
  red-text: "#C22C0D"
  card: "#16304D"
  card-deep: "#0E213A"
  ring-goal: "#FF8F70"
  ring-push: "#7FD6CB"
  fuel: "#C98A1B"
  discipline: "#2F86B0"
  night-paper: "#070F1B"
  night-ink: "#F3F1EE"
  night-soft: "#A9B6C6"
  night-fill: "#182739"
  night-line: "#2C3F57"
  night-red-text: "#FF9478"
typography:
  number:
    fontFamily: Anek Latin
    fontWeight: 750
    fontStretch: 118%
  title:
    fontFamily: Anek Latin
    fontWeight: 720
    fontStretch: 112%
    fontSize: 26sp
  body:
    fontFamily: Anek Latin
    fontWeight: 400
    fontSize: 16sp
    lineHeight: 23sp
  label:
    fontFamily: Anek Latin
    fontWeight: 620
    fontSize: 13sp
    lineHeight: 16sp
rounded:
  card: 32dp
  panel: 28dp
  corner-button: 20dp
  badge: 16dp
  control: 999dp
spacing:
  s1: 4dp
  s2: 8dp
  s3: 12dp
  s4: 16dp
  s5: 20dp
  s6: 32dp
---

# Kasrazen

The owner approved this look on 2026-12-30. The clickable reference is [docs/ui-prototype/final.html](docs/ui-prototype/final.html); open it before building a screen.

## Status

| Screen | Look |
|---|---|
| Home, Choose, ring button | **This document** |
| Workout, Run, Food, You | Designed in the reference, not built yet. They still use the earlier "System" look: `Kz.colors`, `SystemWindow.kt`, Cinzel, Rajdhani and Geist |

Move one screen at a time. When the last one moves, delete the System components and their fonts. Never mix the two on one screen.

## Principles

- **Few words.** If an icon, a number or the ring already says it, leave the sentence out. Screen readers still get the full sentence.
- **One red thing.** Red is the action to take next. It never decorates.
- **One thumb.** What you use most sits at the bottom of the screen.
- **Say only what the app knows.** Future days are "Likely". Rank is "?" until the first workout.
- **No penalties.** Rank follows strength and can go either way. A missed or easy day never lowers it.

## The ring

The pill-shaped ring around the Start button is the signature. It runs clockwise from the top centre and shows sets done today.

- A wedge marks **today's goal**, the first whole set at or past 80%.
- Up to the wedge the ring fills in `ring-goal`. Past it, in `ring-push`: a little push to 100%.
- At 100% the button says Done and the advice is to rest.
- The button itself holds only a play sign and the minutes left.
- Sore, OK and Fresh change how much 100% is: about half the sets, the plan as it is, or one more set each. The answer lasts for the day and locks once training starts.
- Stopping early keeps the ring. Starting again the same day carries on at the next set, and the day counts as one workout.

Use the same ring wherever a session's progress shows. Don't use it for anything else. The three small rings on Home are plain circles.

## Home

Top to bottom:

1. **Rank panel:** the rank letter, a bar from the rank below to the rank above, and rings for Strength (moves that went up in 28 days), Fuel (today's kcal) and Discipline (days trained in 28 days against the plan).
2. **Day cards:** a pile, today in front, with plain blurred edges of up to two days above and below. Flicking up slides the next day in from below, exactly with the finger, over a card that shrinks, blurs and fades into the pile. Flicking down is the same in reverse. Later days always lie on top, so cards never cross or show through each other. Below Android 12 there is no blur.
3. **Corners:** You on the left, Food on the right. Home has no tab bar.

Today's card holds the user's own athlete doing the next move, the workout's name (tap for the moves), the feel question and the ring.

## Choose

Opens from the workout's name on Home and slides up from below, like a later day.

- The planned workout on top, with one short reason ("Legs are behind this week") and its own ring button. Tapping its name shows the moves.
- Below it Run, Swim and Rest, with their minutes. Picking one puts it on Home, ready to start; it doesn't start by itself. The planned workout moves to tomorrow.
- A move the user can't do because of a sore spot isn't offered. Rest costs nothing and can be undone with "Train after all".
- Once today's workout has started there is nothing left to choose, so the name opens the moves instead.

## Colour and type

Navy cards on plain white, or on near-black at night. Warm greys for fills, never blue-grey. `red` is for fills with white text; use `red-text` for words.

Anek Latin everywhere, including Indian dish names. Numbers are wide, heavy and tabular. Sentence case, no tracked capitals.

## Motion

Cards follow the finger one to one and settle on a spring with no bounce. The ring fills once when Home opens. With reduced motion, everything jumps to its end state.

## Build rules

- **One grid on Home:** 16 dp gutter for every block, 20 dp inset inside the card, 12 dp between rows and between blocks. The feel question and the ring are both full-width pills. Every day card has the same split between picture and words, so nothing jumps from day to day.
- **Icons:** 24 dp, or 20 dp inside a small ring.
- 48 dp touch targets and system insets.
- Home fits one screen. On short screens or with large text it scrolls instead of shrinking controls.
- Text contrast is at least 4.5:1.
- Colours and type for this look live in [Look.kt](app/src/main/kotlin/app/kasrazen/ui/theme/Look.kt), the ring in [Ring.kt](app/src/main/kotlin/app/kasrazen/ui/kit/Ring.kt), the cards in [DayStack.kt](app/src/main/kotlin/app/kasrazen/feature/home/DayStack.kt).

The live 3D athlete, its fallbacks and the squat atlas work as described in [motion tooling](tools/motion/README.md).
