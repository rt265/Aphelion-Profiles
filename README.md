# Aphelion Profiles

A kernel profiles manager app for the native Aphelion kernel profile interface introduced in **Aphelion v1.9.0**:

```
/sys/kernel/aphelion_profile/mode
/sys/kernel/aphelion_profile/status
```

This app is inspired by Kernel Profiles from XuxOne's MuktoX 1.0 ROM.

> I maintained this app for my own use. It may be not stable.

In version 2.0, the app is rewritten in Kotlin + Jetpack Compose with the
[Miuix](https://github.com/compose-miuix-ui/miuix) UI library.

## What this app does

- **Native profiles**: Battery / Balanced / Performance / Gaming. Writes
  `/sys/kernel/aphelion_profile/mode` as root via KernelSU/BakaSU `su`; one write applies all
  kernel-side knobs atomically (PELT, sugov_ext margins, GED DCS, `vfs_cache_pressure`,
  `vmstat`, `dirty_writeback_interval`).
- **Live status & drift detection**: parses `/sys/kernel/aphelion_profile/status` and compares
  the live values with the kernel table. If another tweaker/script overrides them, the app
  shows `Drift` and a **Re-apply** button. The kernel ignores a write of the already-current
  profile, so Re-apply forces the transition (alternate profile → target profile) when needed.
- **Live telemetry**: CPU/battery temperature, small/big/prime clocks, battery level and
  charge/discharge power (read-only, 2 s refresh).
- **Boot / update restore**: re-applies the saved profile after boot or app update, including
  a backup pass after ROM boot scripts have run. If the kernel driver is already on the same
  profile but its values drifted, it forces a full re-apply.
- **Automation**:
  - Gaming while playing: watches the ROM's `sys.oneuiport.game_front` property through a
    lightweight foreground service (`GameWatchService`, native property read) and applies the
    Gaming profile while a game is on screen, then returns to your profile/active rule.
  - Battery when low: below 20 % and not charging → Battery until charging/above 20 %.
  - Battery at night: 00:00–07:00 → Battery.
  - 144 Hz in games: toggles `persist.sys.oneuix.game_144`; the ROM's thermal-aware
    `oneuiport_kprofile.sh` forces the panel to 144 Hz while a game is in front and restores
    your normal refresh-rate setting when the game exits.
  - A manual pick while a rule is active wins until that rule ends; game detection wins while
    the game stays on screen.
  - Uses a 15-minute persisted `JobScheduler` job, battery/power broadcasts and a 00:00/07:00
    alarm — no polling daemons. (Run check never reschedules the running job.)
- **Languages**: English and Simplified Chinese, with an in-app language setting (follow
  system, 简体中文, English).
- **Quick Settings tiles**: Battery, Balanced, Performance, Gaming. Add them from the QS edit
  panel. Clicking a tile selects that profile.
- **Other ROMs / portability**:
  - The kernel side (`/sys/kernel/aphelion_profile`) is the only hard requirement.
  - If `sys.oneuiport.game_front` is absent, game detection automatically falls back to
    `UsageStatsManager` (the app grants itself `GET_USAGE_STATS` via root) and classifies the
    foreground package as a game by `android:category="game"` or common game-engine native
    libraries (Unity, Unreal, il2cpp, Cocos, Godot, GameCore, etc.), with leave debounce.
  - If `/system/bin/oneuiport_kprofile.sh` is absent, the 144 Hz switch falls back to direct
    refresh-rate management: the app saves the current `peak_refresh_rate`/`min_refresh_rate`,
    applies the panel's maximum supported refresh rate while a game is in front, and restores
    the saved values when the game exits.
  - On the OneUI-port ROM it still uses the ROM's `game_front` property and thermal-aware
    `oneuiport_kprofile.sh` path, and keeps `persist.sys.oneuix.kprofile` in sync for the
    ROM's extra tuning (uclamp, cpuset, refresh-rate cap, read-ahead, freezer). Gaming maps to
    Performance there. Legacy automation in that script is disabled so it cannot overwrite PELT.

## Build

This project uses [mise](https://mise.jdx.dev/) to manage the development environment.

```bash
ANDROID_SDK_ACCEPT_LICENSES=1 mise install
mise run build
mise run install
```

`mise install` provides JDK 21, Gradle 9.7.1, Android SDK platform-tools, platform 37.0,
build-tools 37.0.0 and NDK 28.2.13676358. `mise run build` builds and signs
`AphelionProfiles.apk`, `mise run install` installs it on the connected device, `mise run fmt`
formats Kotlin sources with ktlint, and `mise run check` runs `ktlintCheck` and builds the
release APK. The first build creates `signing/debug.keystore` if it is missing. A Gradle
wrapper is also included for IDE use.

## Install

Download the APK file in [GitHub Releases](https://github.com/rt265/Aphelion-Profiles/releases).

Root is required only for applying a profile.

## License

This project is licensed under the MIT License. See [LICENSE](LICENSE) for detail.
