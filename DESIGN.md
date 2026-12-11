---
name: Kasrazen
description: Gate-sign wayfinding for home training; one decision per screen, monumental, in sign yellow on quiet grey.
colors:
  sign-yellow: "#FFCC00"
  sign-black: "#0B0B0B"
  work-grey: "#F4F4F1"
  card-white: "#FFFFFF"
  card-edge: "#E3E3DE"
  hairline: "#ECECE7"
  ink-soft: "#4D4D49"
  faint: "#9C9C97"
  danger: "#B3261E"
  night-ground: "#111111"
  night-card: "#1D1D1C"
  night-card-edge: "#2C2C2A"
  night-hairline: "#2E2E2B"
  night-ink: "#F3F3F0"
  night-ink-soft: "#B8B8B2"
  night-faint: "#6E6E69"
  night-sign: "#34342F"
  night-danger: "#FFB4AB"
  family-push: "#8E5BD9"
  family-pull: "#E8590C"
  family-core: "#2E9E4F"
  family-legs: "#2F6FD6"
  family-discipline: "#29A3C9"
typography:
  gate-number:
    fontFamily: "Geist, sans-serif"
    fontSize: "128sp"
    fontWeight: 700
    lineHeight: "120sp"
    letterSpacing: "-0.05em"
    fontFeature: "tnum"
  display:
    fontFamily: "Geist, sans-serif"
    fontSize: "40sp"
    fontWeight: 700
    lineHeight: "44sp"
    letterSpacing: "-0.035em"
    fontFeature: "tnum"
  headline:
    fontFamily: "Geist, sans-serif"
    fontSize: "28sp"
    fontWeight: 700
    lineHeight: "34sp"
    letterSpacing: "-0.025em"
  title:
    fontFamily: "Geist, sans-serif"
    fontSize: "19sp"
    fontWeight: 600
    lineHeight: "25sp"
    letterSpacing: "-0.01em"
  body:
    fontFamily: "Geist, sans-serif"
    fontSize: "15sp"
    fontWeight: 400
    lineHeight: "22sp"
  body-strong:
    fontFamily: "Geist, sans-serif"
    fontSize: "15sp"
    fontWeight: 600
    lineHeight: "22sp"
  number:
    fontFamily: "Geist, sans-serif"
    fontSize: "16sp"
    fontWeight: 600
    lineHeight: "22sp"
    fontFeature: "tnum"
  button:
    fontFamily: "Geist, sans-serif"
    fontSize: "16sp"
    fontWeight: 600
    lineHeight: "22sp"
  label:
    fontFamily: "Geist, sans-serif"
    fontSize: "13sp"
    fontWeight: 500
    lineHeight: "18sp"
rounded:
  mark: "3dp"
  chip: "8dp"
  sign: "14dp"
  card: "22dp"
  sheet: "28dp"
  pill: "9999dp"
spacing:
  s1: "4dp"
  s2: "8dp"
  s3: "12dp"
  s4: "16dp"
  s5: "24dp"
  s6: "32dp"
  s7: "48dp"
components:
  button-primary:
    backgroundColor: "{colors.sign-black}"
    textColor: "{colors.card-white}"
    typography: "{typography.button}"
    rounded: "{rounded.pill}"
    height: "56dp"
    padding: "0 16dp"
  button-primary-night:
    backgroundColor: "{colors.sign-yellow}"
    textColor: "{colors.sign-black}"
    rounded: "{rounded.pill}"
    height: "56dp"
  button-plain:
    backgroundColor: "{colors.card-white}"
    textColor: "{colors.sign-black}"
    typography: "{typography.button}"
    rounded: "{rounded.pill}"
    height: "56dp"
    padding: "0 16dp"
  button-danger:
    backgroundColor: "{colors.danger}"
    textColor: "{colors.card-white}"
    rounded: "{rounded.pill}"
    height: "56dp"
  hold-button:
    backgroundColor: "{colors.sign-black}"
    textColor: "{colors.card-white}"
    typography: "{typography.title}"
    rounded: "{rounded.pill}"
    height: "64dp"
  text-action:
    textColor: "{colors.sign-black}"
    typography: "{typography.button}"
    rounded: "{rounded.pill}"
    height: "48dp"
    padding: "0 12dp"
  sign-band:
    backgroundColor: "{colors.sign-yellow}"
    textColor: "{colors.sign-black}"
    rounded: "{rounded.card}"
    padding: "16dp"
  sign-band-quiet:
    backgroundColor: "{colors.card-white}"
    textColor: "{colors.sign-black}"
    rounded: "{rounded.card}"
    padding: "16dp"
  card:
    backgroundColor: "{colors.card-white}"
    textColor: "{colors.sign-black}"
    rounded: "{rounded.card}"
    padding: "16dp"
  choice:
    backgroundColor: "{colors.card-white}"
    textColor: "{colors.sign-black}"
    typography: "{typography.body-strong}"
    rounded: "{rounded.card}"
    height: "56dp"
    padding: "0 16dp"
  choice-selected:
    backgroundColor: "{colors.sign-yellow}"
    textColor: "{colors.sign-black}"
    rounded: "{rounded.card}"
    height: "56dp"
  chip:
    backgroundColor: "{colors.card-white}"
    textColor: "{colors.sign-black}"
    typography: "{typography.label}"
    rounded: "{rounded.chip}"
    height: "32dp"
    padding: "6dp 12dp"
  sign-square:
    backgroundColor: "{colors.sign-black}"
    textColor: "{colors.card-white}"
    rounded: "{rounded.sign}"
    size: "48dp"
  nav-bar:
    backgroundColor: "{colors.card-white}"
    textColor: "{colors.ink-soft}"
    typography: "{typography.label}"
  nav-indicator-active:
    backgroundColor: "{colors.sign-yellow}"
    textColor: "{colors.sign-black}"
    rounded: "{rounded.pill}"
  sheet:
    backgroundColor: "{colors.work-grey}"
    rounded: "{rounded.sheet}"
    padding: "0 24dp 24dp"
  progress-bar:
    backgroundColor: "{colors.hairline}"
    rounded: "{rounded.pill}"
    height: "8dp"
---

# Design System: Kasrazen

## Overview

**Creative North Star: "The Gate Sign"**

An airport wayfinding sign tells a traveller exactly one thing at the moment they need it: where to go next, and the number that matters. Kasrazen borrows that discipline for a beginner training at home with the phone propped at arm's length. Each screen carries one decision, set large on a sign-yellow ground in heavy black Geist: the next move and its number on Today, the set in the player, the seconds left in a rest. Everything else steps back onto a quiet warm grey with borderless white cards.

The system is deliberately light. An earlier rendition with full-yellow header bands, black slabs and a heavier Indian-script-friendly grotesk read to the user as "too heavy, cheap, govt-website font" (user steer, 2026-12-12). What shipped keeps the yellow for the decision only, moves headers onto the grey, and sets everything in Geist with tabular numerals. Structure is stock Material 3 (navigation bar, sheets, switches, snackbars, ripples), re-themed rather than replaced, so the app behaves like an Android app and looks like a sign system.

It refuses the category default of a dark gym dashboard with neon stats. Dark mode exists, but it is the same signs at night: near-black ground, charcoal cards, the yellow unchanged.

**Key Characteristics:**
- One monumental decision per screen, on sign yellow, in black.
- Warm light grey ground, borderless white cards, no shadows.
- Geist throughout, sentence case, tabular numbers that never jump.
- Pills for actions, 22dp rounded rectangles for surfaces, 14dp squares for pictograms.
- Material 3 structure under a custom skin; every press has a haptic.

## Colors

One accent hue on a neutral, warm-grey field, plus five small family colours that tag which ladder a move belongs to.

### Primary
- **Sign Yellow** (sign-yellow): The decision. The next-up band on Today, the set and rest bands in the player, the rank-progress band on Path, a picked answer (Choice, reminder day), the active navigation pill, the sweep inside a hold button. Text on it is always Sign Black. Identical in light and dark.
- **Sign Black** (sign-black): Primary text and lines, the one primary pill action (Hold to start, Done, Next, Log food), pictogram squares and the rank tile. In dark mode the primary action turns Sign Yellow and the rank tile inverts to Night Ink.

### Neutral
- **Work Grey** (work-grey): The ground every screen and sheet sits on. Warm, not blue.
- **Card White** (card-white): Cards, list groups, plain buttons, the navigation bar.
- **Card Edge** (card-edge): The 1dp outline on tappable white surfaces (plain buttons, unpicked choices, chips, stepper keys) so they read as pressable against the grey.
- **Hairline** (hairline): List dividers inside cards and empty progress tracks.
- **Ink Soft** (ink-soft): Secondary lines, labels, inactive navigation items. AA on both grey and white.
- **Faint** (faint): Locked and disabled content.
- **Danger** (danger): Pain flags and destructive confirmations (Hold to train anyway). Never decorative.
- **Night set** (night-ground, night-card, night-card-edge, night-hairline, night-ink, night-ink-soft, night-faint, night-sign, night-danger): the same roles at night; Sign Yellow and Sign Black text on it are unchanged.

### Family marks
- **Push violet, Pull orange, Core green, Legs blue, Discipline cyan** (family-*): 10dp squares beside a move's slot label, the coloured limbs of the exercise figure, ladder dots on Path. They identify; they never act.

### Named Rules
**The One Sign Rule.** Sign Yellow is the only accent hue, and each screen gets at most one yellow band. A second decision on the same screen uses the quiet white variant (the rest screen's "Up next" card). Picked answers and the active navigation pill may also be yellow; nothing else is.

**The Family Marks Are Not Buttons Rule.** Family colours tag content and never fill an action, a band or a background.

## Typography

**Display Font:** Geist (variable, cut at 400/500/600/700/800), Android sans-serif fallback
**Body Font:** Geist
**Label/Mono Font:** Geist with tabular figures (`tnum`); no separate mono face

**Character:** One crisp contemporary grotesk does everything. Rank comes from size and weight, never from case or a second family. Large sizes tighten their tracking so numbers read as a single mark.

### Hierarchy
- **Gate number** (700, 128sp, 120sp line, -0.05em, tabular): The rep count, the set clock, the rest countdown in the player band. Only inside a yellow band. The get-ready countdown scales it by 1.4.
- **Display** (700, 40sp, 44sp line, -0.035em, tabular): The number in a sign band on Today, kcal left on Fuel, rank percentage on Path, stepper values.
- **Headline** (700, 28sp, 34sp line, -0.025em): Questions and sheet titles. Screen titles use it at 1.15x (about 32sp).
- **Title** (600, 19sp, 25sp line, -0.01em): Exercise names in bands, card heads, hold-button labels.
- **Body / Body strong** (400 or 600, 15sp, 22sp line): Instructions and list item names.
- **Number** (600, 16sp, tabular): Targets in rows ("3 × 4"), grams, kcal.
- **Button** (600, 16sp): Pill labels; text actions at about 14sp.
- **Label** (500, 13sp, 18sp line): Secondary lines joined with " · " ("Push · superset", "6 exercises · about 38 min"), navigation labels, field names.

### Named Rules
**The Sentence Case Rule.** Every string is sentence case, including labels and chips; the Label and Chip components lower-case shouting input ("PUSH" becomes "Push"). No all-caps, no letter-spaced small caps.

**The Steady Number Rule.** Any number that counts or compares uses tabular figures, so a ticking clock or a stepper never shifts its neighbours.

## Layout

Single column, edge to edge, 24dp side margins (s5). Spacing is a 4-based scale (s1 4dp through s7 48dp); screens use it instead of ad-hoc values, with 12dp (s3) between related blocks and 24dp (s5) between sections.

Every screen is a Page: a fixed header (screen name in headline-plus, a label line under it, an optional sign or action at the right) on the grey, a scrolling body, and an optional pinned bottom bar that holds the one primary action under the thumb. When content continues below, the last 32dp fades into the grey rather than cutting under the action. The bottom bar steps aside while the keyboard is up on pages that ask for it. The player has no navigation bar: a close icon, "Exercise n of m", Skip, and a segmented progress track sit above its band.

Lists of exercises are one white card with 1dp hairline dividers inset 80dp (past the 48dp figure), not separate cards.

## Elevation & Depth

Flat. No shadows anywhere, and Material tonal elevation is set to zero. Depth comes from tone alone: white cards on warm grey, the yellow band above both. Sheets sit on a 35% black scrim and slide up from the bottom; that motion, not a shadow, says they are on top.

### Named Rules
**The Tone Not Shadow Rule.** Separate surfaces by fill (grey, white, yellow), never by drop shadow or glow.

## Shapes

Three forms, each with one job. Actions are full pills. Surfaces (cards, bands, choices, list groups) are rounded rectangles at 22dp. Pictograms (sign squares, figure tiles, the rank tile) are smaller rounded squares at 14dp, inset inside a band like the symbol panel on a real sign. Chips use a tighter 8dp; family marks 3dp; sheets open with 28dp top corners and a 32 by 4dp drag handle. Circles appear only for stepper keys, reminder days and the selection check.

## Components

### Buttons
Tactile pills that shrink a touch and tick when pressed.
- **Shape:** full pill, 56dp tall (48dp minimum for text actions and icon actions).
- **Primary:** Sign Black with white label; Sign Yellow with black label at night. One per screen, in the bottom bar, often with a leading icon (check, arrow, plus).
- **Plain:** white with the 1dp Card Edge outline and black label (Scan, +15 s, Change setup, food staples).
- **Danger:** Danger fill, used only to confirm a risky choice.
- **Press:** scales to 0.97 on a stiff spring (damping 0.7, stiffness 1400) with a Material ripple and a haptic tick; disabled drops to 40% opacity.
- **Text action:** a bare word in button weight on a pill-shaped ripple, for the secondary path ("Train anyway", "Targets", "Skip").

### Hold button
The commit for starting and finishing a session. A 64dp pill in the primary colour; while held, Sign Yellow sweeps left to right across it over 900ms with the label inverting under the sweep, eight rising haptic ticks mark the fill, and it fires the moment it fills (no need to lift) with a confirm haptic and an expanding ring. Letting go early rewinds the fill. Screen readers get a plain click. On a yellow accent the sweep is Sign Black instead.

### Sign band (signature)
The monumental next decision. Yellow ground, 22dp corners, 16dp padding. On Today: a 64dp white pictogram tile with the exercise figure, then the move name (title), its target at display size, and a label line of context ("First up · 1 of 6") under the number. In the player the band carries the move name, the gate number with its unit, and the set line. The quiet variant is the same layout on white, for a second sign on a screen that already has its yellow one.

### Cards / Containers
- **Corner Style:** 22dp.
- **Background:** Card White (Night Card at night).
- **Shadow Strategy:** none; see Elevation.
- **Border:** none on static cards; 1dp Card Edge only on tappable white surfaces.
- **Internal Padding:** 16dp; list rows 16dp by 12dp.

### Choices
Answers to a question (onboarding placement, gear, goals). A full-width 56dp surface (72dp with a sub-line), body-strong title, label sub-line. Unpicked: white, outlined, an empty 24dp ring at right. Picked: Sign Yellow fill with a Sign Black check circle.

### Chips
Small 8dp-cornered tags, 32dp minimum height, label type, white with outline or filled with a given accent; text flips to grey on dark fills.

### Stepper
Two 56dp circular white keys (− and +) around a display-size value that rolls like an odometer, with an optional unit in label type. Each step ticks; the − key ticks lower than +.

### Navigation
Stock Material 3 navigation bar on Card White, zero tonal elevation, four destinations (Today, Fuel, Path, You) with rounded Material Symbols. The active item sits in a Sign Yellow pill indicator with a black icon and ink label; inactive items are Ink Soft. Destinations cross-fade (out 90ms, in 220ms after 60ms).

### Sheets
Bottom sheets on the grey with 28dp top corners, a drag handle, 24dp padding; they ride above the keyboard and scroll when they cannot fit. Back and a scrim tap both close them.

### Icons and signs
Material Symbols Rounded only, 24dp default, tinted ink. A sign square is a white symbol (or the rank letter) on Sign Black at 14dp corners. Icon-only actions keep a 48dp target, an unbounded ripple and a spoken description.

### Motion and haptics
Motion is short and functional: press springs, the hold fill, tab cross-fades, sheets and full-screen flows sliding up a sixth of the height with a fade. When the system animation scale is zero or the user asks for less motion, celebration effects collapse to instant. Haptics carry as much meaning as motion: a crisp tick on every press, graded ticks for steppers and holds, distinct confirm, go, level-up and rest-done patterns, with sound fallbacks on devices without rich haptics.

## Do's and Don'ts

### Do:
- **Do** put the screen's one decision in a single Sign Yellow band with black type, and the number at display or gate size.
- **Do** keep the one primary action as a black pill (yellow at night) pinned in the bottom bar under the thumb.
- **Do** use Hold to confirm for starting and finishing a session, and for risky overrides.
- **Do** write every string in sentence case and join secondary facts with " · ".
- **Do** set counting numbers with tabular figures.
- **Do** separate surfaces by tone: warm grey ground, white cards, no shadows.
- **Do** give every tap a haptic and every icon-only control a 48dp target and spoken name.

### Don't:
- **Don't** fill headers or whole screens with yellow, or use black slabs; the user rejected that heavier rendition as "too heavy, cheap, govt-website font".
- **Don't** use a second yellow band on one screen; use the quiet white sign band instead.
- **Don't** build a dark gym dashboard with neon stats; dark mode is the same signs at night.
- **Don't** use all caps or letter-spaced labels, and don't place a small label above a title as an eyebrow; context lines go under the number.
- **Don't** use family colours for buttons, bands or backgrounds.
- **Don't** add drop shadows or tonal elevation to cards, bars or buttons.
- **Don't** replace Material 3 structure (navigation bar, sheets, switches, snackbars) with custom look-alikes.
