# Aphelion Profiles

A kernel profiles manager app for the native Aphelion kernel profile interface introduced in **Aphelion v1.9.0**:

```
/sys/kernel/aphelion_profile/mode
/sys/kernel/aphelion_profile/status
```

This app is inspired by Kernel Profiles from XuxOne's MuktoX 1.0 ROM.

> I maintained this app for my own use. It may be not stable.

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
- **Automation** (migrated from the old app's settings on first launch):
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
  - The old `com.oneuix.kernel` app is left installed for its unrelated extras (Ad-block DNS,
    App lock, Now Bar, Tile windows). Its profile/automation switches should no longer be
    used for kernel profiles.

## Build

No Gradle dependencies; only Android SDK build-tools and a JDK are required.

```bash
cd ~/Aphelion-Profiles
./build.sh
```

The script defaults to the local Android SDK at
`/mnt/c/Users/21727/AppData/Local/Android/Sdk` and NDK `28.2.13676358`; override with
`ANDROID_SDK`, `ANDROID_BUILD_TOOLS`, `ANDROID_PLATFORM` or `ANDROID_NDK` if needed. It
compiles the tiny `libkpwatch.so` property helper, generates `signing/debug.keystore` on
first run, builds `build/AphelionProfiles.apk`, copies it to `AphelionProfiles.apk`, and
verifies the signature (v3).

## Install

```bash
adb install -r AphelionProfiles.apk
```

Root is required only for applying a profile.

## Source layout

```
app/src/main/
  AndroidManifest.xml
  java/com/rt265/aphelionprofiles/   # Java sources (framework-only, no AndroidX)
  jni/kpwatch.c                      # Native sys.oneuiport.game_front reader
  res/drawable/                      # Vector icons
  res/values/strings.xml
build.sh                             # NDK clang + aapt2 + javac + d8 + zipalign + apksigner
docs/screenshot.png                  # UI preview
```

| File | Purpose |
| --- | --- |
| `app/src/main/java/.../Profiles.java` | Kernel sysfs parsing, profile table, drift detection, root apply script |
| `app/src/main/java/.../Shell.java` | Process helper and KernelSU `su` invocation |
| `app/src/main/java/.../Automation.java` | Rules, game auto, 144 Hz switch, prefs migration, boot restore, scheduling |
| `app/src/main/java/.../GameDetect.java`, `GameWatchService.java`, `jni/kpwatch.c` | ROM `game_front` detection and foreground watcher |
| `app/src/main/java/.../MainActivity.java` | Programmatic OneUI-style UI |
| `app/src/main/java/.../ProfileTile.java` + 4 tile classes | Quick Settings tiles |
| `app/src/main/java/.../BootReceiver.java`, `RestoreReceiver.java`, `RuleReceiver.java`, `AutomationJobService.java` | Restore and automation entry points |
| `app/src/main/res/drawable/*.xml` | Vector icons (no external assets) |

## Verification notes

Verified on the tablet (TB375FC, Android 17, kernel `6.1.196-aphelion-v1.9.0+`) with BakaSU:

- All four profiles applied through the UI; `/sys/kernel/aphelion_profile/status` and the
  live sysctls matched the kernel table after each switch.
- Legacy prop mapping: Gaming → `persist.sys.oneuix.kprofile=performance`; old script
  automation disabled (`kprofile_auto=0`, rules cleared).
- Drift created by the old app (switch to Balanced → PELT 2 while kernel profile stays Gaming)
  was detected as `Gaming • Drift`; **Re-apply** restored PELT 4 / vfs 25 / vmstat 20 / dirty 5 s.
- Boot restore tested via `MY_PACKAGE_REPLACED` and a real physical reboot: after boot the
  kernel starts Balanced (with ROM-overridden values), then `BOOT_COMPLETED` restores
  Performance within ~0.5 s (`restore -> performance (was balanced, drift=true)`), and the ROM
  boot script later ran with matching Performance parameters without causing drift.
- Game automation tested by toggling `sys.oneuiport.game_front`: `1` switched the kernel to
  Gaming (PELT ×4 / vfs 25) and `0` returned to Performance within ~1.3 s; disabling the switch
  stopped the watcher service and left the profile unchanged on `game_front=1`. After a
  physical reboot and unlock, `BootReceiver` restored Performance and started the foreground
  watcher (`game watch started (native=true)`).
- 144 Hz switch wrote `persist.sys.oneuix.game_144=1`; the ROM profile log showed
  `refresh 144` while `game_front=1` and restored `refresh 120` on `game_front=0`; toggling
  the switch off cleared the property.
- Fallback path tested by hiding `sys.oneuiport.game_front` and restarting the watcher: it
  switched to `mode=usage-stats`, auto-granted `GET_USAGE_STATS` via root, and detected the
  foreground package. The direct refresh-rate fallback is compiled in for ROMs without
  `oneuiport_kprofile.sh` (not exercised on this ROM).
- Night alarm scheduling/cancellation toggled and checked; JobScheduler keeps one pending job
  with no scheduler warning spam.
- Low-battery (<20 %) and 00:00–07:00 rule firing were exercised through state logic and alarm
  scheduling rather than by draining the battery or changing the clock.

## License

This project is licensed under the MIT License. See [LICENSE](LICENSE) for detail.
