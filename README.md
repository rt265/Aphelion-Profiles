# Aphelion Profiles

A rewrite of the ROM's legacy **Kernel Profiles** app (`com.oneuix.kernel`) for the native
Aphelion kernel profile interface introduced in **Aphelion v1.9.0**:

```
/sys/kernel/aphelion_profile/mode
/sys/kernel/aphelion_profile/status
```

- Package: `com.rt265.aphelionprofiles`
- Label: **Aphelion Profiles**
- APK: built locally as `AphelionProfiles.apk` by `./build.sh` (not tracked in git)
- Preview: [`docs/screenshot.png`](docs/screenshot.png)

## Why the old app is outdated

The old `com.oneuix.kernel` app only sets `persist.sys.oneuix.kprofile` and lets the ROM's
root script `oneuiport_kprofile.sh` write a few sysctls. It only knows Battery / Balanced /
Performance, and on the current kernel it fights the native profile driver:

- `oneuiport_perf.sh` rewrites `vfs_cache_pressure=100`, `stat_interval=10`,
  `dirty_writeback_centisecs=1500` at boot, so `status` can report `profile=balanced` while
  the live values are something else.
- `oneuiport_kprofile.sh` writes `/proc/sys/kernel/sched_pelt_multiplier` directly, bypassing
  the profile driver's PELT, sugov_ext margins, GED DCS and VM state.
- The native `gaming` profile (PELT 8 ms + 25/25/25 margins + GED DCS off) was not reachable.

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
  - Battery when low: below 20 % and not charging → Battery until charging/above 20 %.
  - Battery at night: 00:00–07:00 → Battery.
  - A manual pick while a rule is active wins until that rule ends.
  - Uses a 15-minute persisted `JobScheduler` job, battery/power broadcasts and a 00:00/07:00
    alarm — no polling daemons. (Run check never reschedules the running job.)
- **Quick Settings tiles**: Battery, Balanced, Performance, Gaming. Add them from the QS edit
  panel. Clicking a tile selects that profile.
- **Legacy compatibility**:
  - Once the app applies a profile it disables the old root script's own automation
    (`persist.sys.oneuix.kprofile_auto=0`, `persist.sys.oneuix.kp_rule_low/night=0`,
    clears `sys.oneuiport.kp_rule`) so it cannot overwrite PELT behind the kernel driver.
  - It still keeps `persist.sys.oneuix.kprofile` in sync for the ROM's extra tuning
    (uclamp, cpuset, refresh-rate cap, read-ahead, freezer). Gaming maps to Performance there.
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
`/mnt/c/Users/21727/AppData/Local/Android/Sdk`; override with `ANDROID_SDK`,
`ANDROID_BUILD_TOOLS` or `ANDROID_PLATFORM` if needed. It generates
`signing/debug.keystore` on first run, builds `build/AphelionProfiles.apk`, copies it to
`AphelionProfiles.apk`, and verifies the signature (v3).

## Install

```bash
adb install -r AphelionProfiles.apk
```

Root is required only for applying a profile. On this tablet (BakaSU/KernelSU) the app was
granted `ROOT` automatically; if the status line says `Root: not granted`, open
**BakaSU Manager → 超级用户 / Superuser** and enable it for **Aphelion Profiles** (tapping the
status line opens the manager). Until then the app still displays live status and telemetry.

## Source layout

```
app/src/main/
  AndroidManifest.xml
  java/com/rt265/aphelionprofiles/   # Java sources (framework-only, no AndroidX)
  res/drawable/                      # Vector icons
  res/values/strings.xml
build.sh                             # aapt2 + javac + d8 + zipalign + apksigner
docs/screenshot.png                  # UI preview
```

| File | Purpose |
| --- | --- |
| `app/src/main/java/.../Profiles.java` | Kernel sysfs parsing, profile table, drift detection, root apply script |
| `app/src/main/java/.../Shell.java` | Process helper and KernelSU `su` invocation |
| `app/src/main/java/.../Automation.java` | Rules, prefs migration, legacy handoff, boot restore, scheduling |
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
- Night alarm scheduling/cancellation toggled and checked; JobScheduler keeps one pending job
  with no scheduler warning spam.
- Low-battery (<20 %) and 00:00–07:00 rule firing were exercised through state logic and alarm
  scheduling rather than by draining the battery or changing the clock.
