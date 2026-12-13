# NEON COIL: *Loop your tail. Crush the swarm.*

A snake × survivors action game for Android. Instead of shooting the horde,
you **wrap your own body around it and squeeze**. A campaign of **40 levels across 8 worlds**,
each with its own look, music, enemies and boss, plus an **endless mode**.

![screens](screenshots/overview.png)

## The hook

You are a glowing neon snake and enemies pour in from every side.
Steer your body into a loop around them. **The moment your head crosses your own body, everything
inside the loop is crushed.** A bigger loop means more enemies at once, and the game reacts:
`COIL ×24 · MEGA COIL!`, hit-stop, screen shake, haptics and a gem shower.

Gems make you longer, and a longer body draws bigger loops. Every few seconds you level up
and pick 1 of 3 cards. Weapons stack on top of the loop mechanic, so every level builds into
a different combo.

| Rule | Why it matters |
|---|---|
| **Loops crush** | Closing a loop (min. size) damages everything inside and pulls in the gems. That's the core skill: herd enemies together, then loop them. |
| **Your head eats small fry** | Drones and runners that touch your head are eaten whole. Being surrounded by small enemies is a buffet, not a death sentence. |
| **Big ones hurt** | Brutes, dashers, bombers, turrets and bosses hit hard. You have to loop them, sometimes twice. |
| **Your body is a wall** | Enemies can't cross your body, and it blocks bullets and stops dashers mid-charge. A long snake becomes a fortress and a weapon. |
| **Every loop counts once** | Circling the same path doesn't re-trigger a loop. Each coil must be drawn with new body, so constant movement is rewarded. |

## Campaign: 8 worlds × 5 levels

![worlds](screenshots/worlds.png)

| # | World | Look | Signature threat | Boss |
|---|---|---|---|---|
| 1 | **NEON GRID** | synthwave grid | brutes | **THE MAW**: bullet rings, summons drones |
| 2 | **TOXIC BOG** | bubbling hex swamp | spitters, splitters | **HIVE QUEEN**: births splitter swarms |
| 3 | **FROST VOID** | ice lattice, snowfall | **dashers** (new): charge in a line | **FROST HEART**: spiral bullets, charges |
| 4 | **MAGMA CORE** | lava cracks, embers | **bombers** (new): explode near you | **MOLTEN TITAN**: four attack patterns |
| 5 | **DEEP ABYSS** | caustic light, currents | **turrets** (new): stand still and spray | **LEVIATHAN**: lunges from the deep |
| 6 | **GOLDEN TEMPLE** | art-deco tiles, gold dust | everything, faster | **SUN IDOL**: solar spirals |
| 7 | **COSMIC RIFT** | parallax stars, nebulae | the most dashers yet | **VOID STAR**: teleports |
| 8 | **GLITCH** | scanlines, corrupted blocks | the full roster | **THE ERROR**: every attack in the game |

![bosses](screenshots/bosses.png)

- **Every world has its own procedurally generated soundtrack** (tempo, key, chord progression,
  bass sound, drum pattern; the GLITCH world is bit-crushed), its own palette for every enemy,
  and its own background with ambient particles (bubbles, snow, embers, plankton, gold dust, stars).
- **Five level types**, mixed per world: **SLAY** N enemies · **SURVIVE** the clock · land N **BIG COILS**
  (N+ enemies in one loop) · defeat N **ELITES** · **BOSS** (stage 5 of every world).
- **3 stars per level**: clear it, finish with 50 %+ HP, land a coil of N+ enemies. That makes 120 stars to collect.
- Bosses enrage at half health. Their attacks include radial bursts, aimed volleys, spirals, summons, telegraphed dashes and teleports.
- New enemy types are introduced on the level briefing and with an in-game banner the first time they appear.
- Levels take about 45 s to 2 min, so a session is a few levels and every level end is a natural break.
- **Endless mode** unlocks after beating world 1. It cycles through all 8 worlds every 2 minutes,
  with a boss every 2.5 minutes and your best time saved.

### Level-up cards (12, during a level)

| Weapons | Coil powers | Stats |
|---|---|---|
| **Spark Pod**: pods on your body zap enemies | **Nova Coil**: every coil blasts outward | **Swift**: +10 % speed and turning |
| **Orbit Blades**: blades circle your head | **Inferno Coil**: coils leave the ground burning | **Magnet**: +40 % pickup range |
| **Tail Mines**: your tail drops mines | **Chain Coil**: coil kills arc lightning | **Vitality**: +25 max HP · **Regen**: +1 HP/s |
| **Venom Skin**: enemies pressed against you take damage | | **Growth**: gems grow you 30 % more |

### Progression (between levels)

- **Crystals ◆** come from kills, time, level reached and bosses, plus a first-clear bonus
  that grows with each level, a smaller replay bonus and +20 for every new star.
- **8 permanent perks**: Tough Scales, Quickness, Attraction, Long Body, Wisdom and Coil Power (10 levels each),
  plus Second Skin (one free revive per level) and Reroll. Later worlds are tuned so that upgrades matter:
  replaying levels for stars and crystals is part of the loop.
- **7 skins**, from NEON (free) to the animated rainbow SPECTRUM (2000 ◆).
- **Revive** after death for 75 ◆ and keep your progress in the level.

Everything is drawn and synthesized in code (no image or audio assets), so the APK is under **100 KB**.

## Install & play

Sideload `release/NeonCoil-1.1.apk` on any Android 8.0+ phone (enable *Install unknown apps*).
It's signed with a debug key, which is fine for testing but not for the Play Store (see below).
Progress from 1.0 is kept when installing over it.

Controls: drag anywhere. A floating joystick appears under your thumb and the snake turns toward it.

## Build

Requires JDK 17+ and the Android SDK (platform 35).

```bash
./gradlew assembleRelease          # -> app/build/outputs/apk/release/app-release.apk
./gradlew testDebugUnitTest        # headless playthroughs + balance sim, regenerates screenshots/
```

`GameplayTest` drives the real game through Robolectric:

- `campaignFlow`: a fresh player clears level 1 (tutorial coil, level-up cards, stars, unlock),
  then goes through the briefing, the world map (with swipes and locked worlds), a boss level,
  a defeat, endless mode and the shop. Renders every screen to `screenshots/`.
- `worldsGallery`: plays in each of the 8 worlds and fights each boss, rendering
  gameplay, boss and map shots to `screenshots/worlds/`.
- `balanceSimulation`: bot runs across the campaign with the perk levels a typical player
  would own by then. Two bots: one that rams everything and one that steers around big enemies.
  It writes results to `build/balance.txt`. Pick levels and repetitions with
  `-DbalanceLevels=21,25,30 -DbalanceReps=6`. In the current tuning the careful bot clears worlds 1–6
  nearly every time and worlds 7–8 about two times in three. The careless bot clears worlds 1–4 and
  then mostly fails.

## Code map

| File | Role |
|---|---|
| `Campaign.kt` | The 8 worlds (palettes, background style, music parameters, boss definitions), enemy rosters, and the generator for all 40 levels (goals, targets, star rules, difficulty curve) |
| `World.kt` | Simulation and world rendering: snake path, coil detection, enemies and their AI, weapons, bosses and their attacks, objectives, spawning, particles |
| `Backdrop.kt` | The 8 animated backgrounds and their ambient particles (batched line/point drawing) |
| `Game.kt` | Screens and UI: menu, world map, level briefing, HUD, joystick, level-up cards, pause, level clear with stars, defeat, endless results, shop, rewards |
| `Audio.kt` | Procedural SFX (SoundPool) and per-world music loops generated on a background thread (static AudioTrack) |
| `Defs.kt` | Upgrade, perk and skin definitions |
| `GameView.kt` | SurfaceView loop: fixed 60 Hz simulation, hardware-canvas rendering, display-cutout insets |
| `Store.kt`, `Haptics.kt`, `MainActivity.kt` | Saved progress (stars, unlocks, perks, records), vibration, immersive fullscreen and back handling |

## Making money: recommended plan

The level structure gives natural, non-intrusive ad slots:

1. **Interstitial ad on the level-clear screen** (e.g. every 2nd–3rd clear, never during play),
   plus a **"Remove Ads" IAP (~$2.99)**.
2. **Rewarded video → free revive** (next to the 75 ◆ option on the defeat screen) and
   **"double your ◆"** on the level-clear screen. Players choose to watch these, so they don't resent them.
3. **Crystal packs** (e.g. 500 ◆ $0.99 / 3000 ◆ $4.99): later worlds reward upgrades, so there's real demand.
4. **Premium skins / trail effects**, and later **new worlds** as content drops or a season pass.

Integration points in `Game.kt`: `enterClear()` (level end), `doRevive()` and `settleRun()`.
Use Google Mobile Ads (AdMob) and Google Play Billing. Neither is included because they need your accounts and keys.

### Before publishing to Google Play
- Create your own upload keystore and replace `signingConfig` in `app/build.gradle.kts`.
- Change `applicationId` if you want a different package name.
- Build an App Bundle with `./gradlew bundleRelease`.
- Add a store listing (`screenshots/` is a start), a privacy policy (required once you add ads) and a content rating.
- Playtest on real devices and tune the curve in `Campaign.kt` (`buildLevels`) based on what real players do.
