---
name: Kasrazen
description: A native Android training system built around individual exercise progress, quest windows and an offline skill archive.
colors:
  midnight: "#020814"
  panel: "#091C34"
  edge: "#23517A"
  ice: "#80E6FF"
  ink: "#F0F9FF"
  secondary: "#A8C4DE"
  danger: "#FFB4AB"
  day: "#EDF6FF"
  day-ink: "#07172D"
  day-accent: "#005C97"
typography:
  window:
    fontFamily: Cinzel
    fontWeight: 610
    fontSize: 20sp
  target:
    fontFamily: Rajdhani
    fontWeight: 700
    fontSize: 62sp
  body:
    fontFamily: Geist
    fontSize: 15sp
    lineHeight: 22sp
  label:
    fontFamily: Geist
    fontSize: 13sp
    lineHeight: 18sp
spacing:
  s1: 4dp
  s2: 8dp
  s3: 12dp
  s4: 16dp
  s5: 20dp
  s6: 32dp
  s7: 48dp
---

# Kasrazen

## Visual language

One luminous window carries the current decision. The atmospheric backdrop, thin double frames, diamond rules and notification ring are drawn in Compose. Reserve large lettering for the active target. Keep instructions, names and units in sentence case. Do not place character art behind text.

A new player enters through a short invitation. The first rank is an estimate until a session is logged. New profiles default to the midnight palette. The Player tab offers system, light and dark modes, and saved preferences take precedence. Use high-contrast red only for pain and destructive actions. Yellow and blue in the squat atlas have their own legend.

## Navigation

- **Quests** shows the current player, separate strength rank and XP, today’s ordered exercise targets, estimated base reward and weekly objective. The estimate assumes every planned set and the session bonus. The result screen shows the actual award, including advances and milestones.
- **Fuel** opens the meal log, showing logged nutrients or remaining targets. Quick add opens an editable portion. Calories and body shape never affect rank.
- **Status** shows the rank thresholds from the engine. Previewing another letter leaves the program unchanged. Tapping an active attribute reveals its component exercises. The 3D skill archive links directly to exercise details, including moves outside the current plan.
- **Player** groups the profile, loadout, reminders, schedule, app settings and history.

## Training flow

Begin a quest with one tap. The objective title opens the quest log during a working set. The log distinguishes pending, active, logged and skipped exercises. Log a set through the set report. Recovery counts down to the next movement. The result window distinguishes a full clear from saved partial progress. Training through a recovery lock requires confirmation.

The active exercise shows the live 3D athlete, shaped by the user's body details, and can link to a video. A Blender loop or a rotatable diagram takes over on phones that cannot draw it. Each clip has a dedicated exercise ID. The full squat also offers two athlete presets, 32 views of the bottom pose and an independent muscle reference. See [motion tooling](tools/motion/README.md).

## Implementation

[SystemWindow.kt](app/src/main/kotlin/app/kasrazen/ui/kit/SystemWindow.kt) draws reusable frames and the background. [Crest.kt](app/src/main/kotlin/app/kasrazen/ui/kit/Crest.kt) contains the six original vector badges. [SystemNavigation.kt](app/src/main/kotlin/app/kasrazen/feature/main/SystemNavigation.kt) owns the blade, flask, crystal and player symbols.

Use 20 dp page gutters, a 4 dp spacing grid, 48 dp interaction targets and system insets. Keep the active action reachable below scrolling content. Honor reduced motion and keep diagrams and videos pausable. At small widths or larger font scales, provide an accessible list below the stats chart.
