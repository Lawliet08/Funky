# NEON COIL: *Loop your tail. Crush the swarm.*

A snake × survivors roguelite for Android. Instead of shooting the horde,
you **wrap your own body around it and squeeze**.

![screens](screenshots/overview.png)

## The hook

You are a glowing neon snake in an endless arena, and hundreds of enemies pour in from every side.
Steer your body into a loop around them. **The moment your head crosses your own body, everything
inside the loop is crushed.** A bigger loop means more enemies at once, and the game reacts:
`COIL ×24 · MEGA COIL!`, hit-stop, screen shake, haptics and a gem shower.

Gems make you longer, and a longer body draws bigger loops. Every few seconds you level up
and pick 1 of 3 cards. Weapons stack on top of the loop mechanic, so each run builds into
a different combo. A run lasts 5 minutes and ends with a final boss.

| Rule | Why it matters |
|---|---|
| **Loops crush** | Closing a loop (min. size) damages everything inside and pulls in the gems. That's the core skill: herd enemies together, then loop them. |
| **Your head eats small fry** | Drones and runners that touch your head are eaten whole. Being surrounded by small enemies is a buffet, not a death sentence. |
| **Big ones hurt** | Brutes, spitters, splitters and bosses hit hard on contact. You have to loop them, sometimes twice. |
| **Your body is a wall** | Enemies can't cross your body, and it also blocks enemy bullets. A long snake becomes both a fortress and a weapon. |
| **Every loop counts once** | Circling the same path doesn't re-trigger a loop. Each coil must be drawn with new body, so constant movement is rewarded. |

### A run

| Time | What happens |
|---|---|
| 0:00 | First runs start with a sleeping cluster and a dashed ring: *LOOP AROUND THEM!* |
| 0:20+ | Brutes appear, then spitters (0:50) and splitters (1:30). Each one is introduced with a banner in your first runs. |
| Every 40 s | An **elite** (gold ring, 3× HP) drops a pile of gems and a heal. |
| 0:45 · 1:45 · 3:15 · 4:10 | **SWARM!** A ring of 26+ enemies closes in around you. The perfect coil setup. |
| 2:30 | **BOSS: THE MAW.** Too big to eat. Loops take 12 % of its HP plus your coil damage. |
| 5:00 | **FINAL BOSS: THE ELDER MAW.** Beat it to win the run. |

### Level-up cards (12)

| Weapons | Coil powers | Stats |
|---|---|---|
| **Spark Pod**: pods on your body zap enemies | **Nova Coil**: every coil blasts outward | **Swift**: +10 % speed and turning |
| **Orbit Blades**: blades circle your head | **Inferno Coil**: coils leave the ground burning | **Magnet**: +40 % pickup range |
| **Tail Mines**: your tail drops mines | **Chain Coil**: coil kills arc lightning | **Vitality**: +25 max HP · **Regen**: +1 HP/s |
| **Venom Skin**: enemies pressed against you take damage | | **Growth**: gems grow you 30 % more |

Each card goes up to level 5. Rerolls come from a permanent perk.

### Between runs

- **Crystals ◆** are earned from kills, time survived, level reached, bosses (+60) and victory (+150).
- **8 permanent perks**: Tough Scales, Quickness, Attraction, Long Body, Wisdom, Coil Power,
  Second Skin (one free revive per run) and Reroll.
- **7 skins**, from NEON (free) to the animated rainbow SPECTRUM (2000 ◆).
- **Revive** after death for 75 ◆ and keep your build. Records for best time, biggest coil and most kills are tracked.

All music (a 124 BPM synthwave loop that speeds up for boss fights) and sound effects are synthesized in code,
so the whole APK is about **70 KB**.

## Install & play

Sideload `release/NeonCoil-1.0.apk` on any Android 8.0+ phone (enable *Install unknown apps*).
It's signed with a debug key, which is fine for testing but not for the Play Store (see below).

Controls: drag anywhere. A floating joystick appears under your thumb and the snake turns toward it.

## Build

Requires JDK 17+ and the Android SDK (platform 35).

```bash
./gradlew assembleRelease          # -> app/build/outputs/apk/release/app-release.apk
./gradlew testDebugUnitTest        # headless playthrough + balance sim, regenerates screenshots/
```

`GameplayTest` drives the real game with touch events through Robolectric:

- `fullPlaythrough`: a bot plays a real run (tutorial coil, level-up cards, boss, death,
  results, shop) and renders every screen to `screenshots/`.
- `balanceSimulation`: 4 full bot runs. Writes survival time, level, kills, damage taken by
  enemy type and boss-fight durations to `build/balance.txt`. The bot loops enemies well but never
  dodges, and it currently survives between about 1:30 and 5:00+ and sometimes wins.

## Code map

| File | Role |
|---|---|
| `World.kt` | Simulation and world rendering: snake path, coil detection (polygon + point-in-polygon), enemies, weapons, bosses, spawning, particles |
| `Game.kt` | Screens and UI: menu, HUD, joystick, level-up cards, pause, results, shop/skins, rewards |
| `Defs.kt` | Upgrade, perk and skin definitions |
| `Audio.kt` | Procedural SFX (SoundPool) and the music loop (static AudioTrack) |
| `GameView.kt` | SurfaceView loop: fixed 60 Hz simulation, hardware-canvas rendering, display-cutout insets |
| `Store.kt`, `Haptics.kt`, `MainActivity.kt` | Saved progress, vibration, immersive fullscreen and back handling |

## Making money: recommended plan

The crystal economy is built so these slot straight in:

1. **Rewarded video ad → free revive** (next to the 75 ◆ option on the results screen) and
   **"double your ◆"** after a run. Players choose to watch these ads, so they don't resent them, and rewarded ads earn the most in this genre.
2. **Interstitial ad every ~3 runs**, plus a **"Remove Ads" IAP (~$2.99)**.
3. **Crystal packs** (e.g. 500 ◆ $0.99 / 3000 ◆ $4.99) and **premium skins / trail effects**.
4. **Later: new arenas, bosses and characters** as paid unlocks or a season pass.
   Survivors-likes live on content drops.

Integration points: `doRevive()` and `settleRun()` in `Game.kt`. Use Google Mobile Ads (AdMob) and
Google Play Billing. Neither is included because they need your accounts and keys.

### Before publishing to Google Play
- Create your own upload keystore and replace `signingConfig` in `app/build.gradle.kts`.
- Change `applicationId` if you want a different package name.
- Build an App Bundle with `./gradlew bundleRelease`.
- Add a store listing (`screenshots/` is a start), a privacy policy (required once you add ads) and a content rating.
- Playtest on real devices and tune the numbers in `World.kt` (`pickType`, `spawn`, `need`) based on what real players do.
