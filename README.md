# ECHOLOOP — *Outrun your past. Then hunt it.*

A one-thumb arcade game for Android in which **you are your own enemy**.

![screens](screenshots/overview.png)

## The hook

Grab the orb. Easy. But the path you took to reach it becomes an **Echo**: a red ghost
that replays your exact movement on a loop, forever. Touch any echo and you die.

Every orb adds another echo, so **you design your own level as you play**. Wander
around carelessly and you fill the arena with your own clutter. Move tight and
efficiently and you stay alive longer. That creates the "one more run" loop:
every death is clearly your own fault, and you always know what to do better next time.

| Mechanic | What it does |
|---|---|
| **Fuse** | Every orb must be grabbed before the fuse burns out (7 s, shrinking to 4.5 s). No camping, constant pressure. |
| **HUNT!** | Every 5th orb is gold. It flips the game for 4.5 s: echoes turn blue, slow down and get scared, and you smash them for 200 → 400 → 800 → 1600 → 3200, with hit-stop, shockwaves and crunch. |
| **Power-ups** | SHIELD (absorbs one hit), SLOW-MO (echoes crawl for 5 s), BOMB (blasts every nearby echo). |
| **Missions** | 3 active goals (orbs, close calls, smashes, chains, score, power-ups) that pay ◆ and level up when cleared. |
| **Combo shouts & waves** | NICE → GREAT → INSANE → UNSTOPPABLE → GODLIKE banners; a WAVE banner every 10 orbs. |
| **Echoes** | Each round's path loops as a deadly ghost. They all restart together at the start of each round, so you can learn their patterns. A spawn ring warns where each one reappears. |
| **Quick-grab combo** | Grab the orb before its ring timer runs out (2.2 s) to build a multiplier up to ×5. |
| **Close calls** | Brush past an echo without touching it for bonus points and shards. This is the risk/reward layer. |
| **Rising pressure** | Echoes replay slightly faster each round, up to 1.5× speed. |
| **Rewind** | Once per run, spend 40 ◆ to erase the echo that killed you and keep going. |
| **Daily Echo** | A seeded daily run (same orb layout for everyone that day), with a daily best and a streak bonus of up to +70 ◆/day. |
| **Skins** | 8 player skins (100 → 2500 ◆). Shards come from score, orbs and close calls. |

The controls are relative drag (your thumb never covers the player), with haptics on
every event. All music and SFX are synthesized in code (`Sfx.kt`), so the APK is about **43 KB**.

## Install & play

Sideload `release/Echoloop-1.1.apk` on any Android 8.0+ phone (enable *Install unknown apps*).
It is signed with a debug key, which is fine for testing but not for the Play Store (see below).

## Build

Requires JDK 17+ and the Android SDK (platform 35).

```bash
./gradlew assembleRelease          # -> app/build/outputs/apk/release/app-release.apk
./gradlew testDebugUnitTest        # headless playthrough + regenerates screenshots/
```

`GameplayTest` drives the real game with touch events through Robolectric. It checks
that orbs create echoes, the gold orb starts HUNT and echoes can be smashed during it, the fuse
kills you if you stand still, touching an echo kills you, and that the daily seed is deterministic. It also renders every screen to `screenshots/`.

## Code map

| File | Role |
|---|---|
| `Game.kt` | All gameplay, rendering (Canvas), UI, shop, daily mode |
| `GameView.kt` | SurfaceView loop: fixed 60 Hz simulation, hardware-canvas render |
| `Sfx.kt` | Procedural WAV synthesis → SoundPool (SFX + 8 s music loop) |
| `Store.kt` | SharedPreferences progress, daily dates/streaks |
| `Haptics.kt`, `MainActivity.kt` | Vibration, immersive fullscreen, back handling |

## Making money: recommended plan

The game is built so these slot straight into the existing economy (◆ shards):

1. **Rewarded video ad → free Rewind** (alongside the 40 ◆ option on the death screen),
   and **"double your ◆"** after a run. Rewarded ads earn the most in hyper-casual games, and players don't resent them because they choose to watch.
2. **Interstitial ad every ~3 deaths**, with a **"Remove Ads" IAP (~$2.99)**, which is usually the
   best-selling IAP in this genre.
3. **Shard packs** (e.g. 500 ◆ $0.99 / 3000 ◆ $4.99) and **premium-only skins / echo colors / trail effects**.
4. **Echo Pass** (optional subscription or season): extra daily rewards, exclusive skins, streak protection.

Integration points: `revive()` and `awardShards()` in `Game.kt`. Use Google Mobile Ads
(AdMob) and Google Play Billing. Neither is included because they need your accounts and keys.

### Before publishing to Google Play
- Create your own upload keystore and replace `signingConfig` in `app/build.gradle.kts`.
- Change `applicationId` if you want a different package name.
- Build an App Bundle: `./gradlew bundleRelease`.
- Add a store listing (the screenshots in `screenshots/` are a start), a privacy policy (required once you add ads), and a content rating.
