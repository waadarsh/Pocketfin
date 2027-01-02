# Feature plan

Plan for Pocketfin. Status as of version 1.3.0 (2026-12-19). Paths are relative to
`app/src/main/java/dev/waadarsh/pocketfin/`.

## Built since this plan was written

These were not in the steps below. They are in 1.2.0 unless noted (the Vitals cards are new in 1.3.0): Jellyfin only, with the companion
services removed; target API 35 and Android 10 as the minimum; the Jetpack Compose interface with
Material 3 Expressive; the "Use phone's video chip" switch with chip decoding and encoding, and one
FFmpeg 8.1.3 with MediaCodec; subtitle fonts for burn-in; the memory profile; the bulk movie
importer; the Live Update notification (Android 16, limited on Samsung); the web theme, also sent to
other Jellyfin apps through the server's Custom CSS; the Vitals cards on Home (battery, temperature, CPU, memory, storage, network, transcodes, video chip); the in-app Jellyfin reset; the folder helper in
Jellyfin's web view; the TMDB address fix; and a runtime that is pinned by checksum and downloaded at
build time instead of living in git.

## Releases by phase

Phased plan of 2026-12-29 ([plan doc](https://claude.ai/artifact/SfpKBb3CNm6a8Cn8WnUZp8)). The numbered
items further down are the ones planned earlier; each phase says where they went.

Rules for every phase: logic in Java, interface in Compose with Material 3 Expressive; each feature is
tested on the S23 with the real library before the phase is done; no push, merge, release, download or
install without the owner's word; the running Jellyfin server is not stopped without asking; what
Jellyfin or the phone already does is reused, not rebuilt.

### Phase 0 (1.3.1): patch updates and strict checks

Status: released as 1.3.1 on 2026-12-29.

- **Patch updates.** Copied from Drive Assist. Each release ships a patch from the previous APK
  (`tools/make-patch.sh`, using `tools/patchgen/PatchGen.java`). The phone rebuilds the new APK from the
  installed one (`BsPatch.java`), checks it against the release's `.sha256`, and downloads the full APK
  if anything fails or a version was skipped.
- **Strict update checks.** An update is refused when the APK's `.sha256` file or its signature is missing.

1.3.0 has no patch code, so the step from 1.3.0 to 1.3.1 is a full download. The first patch a phone can
use is the one from 1.3.1 to the release after it.

### Phase 1 (1.4.0): keep the server alive and safe

- **Battery exemption prompt** (item 2 below).
- **Health alerts:** server crash or crash loop, low storage, running on battery too long.
- **App lock:** fingerprint or PIN before Reset Jellyfin, Reinstall runtime and other wiping buttons.
- **Storage page:** database, metadata, artwork, trickplay, transcode cache and logs. Clearing the cache
  and logs works only while nothing is playing.

Order: storage page first (its sizes feed the low-storage alert), then alerts, then the prompt and lock.

Status: released as 1.4.0 on 2026-12-29, partly tested on the S23. "Nothing is playing" is
judged from running transcodes and the app's outgoing traffic, not from Jellyfin's Sessions API, which
needs a login. A paused direct play can go unnoticed.

### Phase 2 (1.5.0): heat and power

- **Heat guard,** including transcoding (item 3 below). Direct play is left alone.
- **Heavy Jellyfin tasks** (library scan, trickplay, chapter images, intro detection) only while charging
  and cool.

1.5.1 adds a 1 to 50 GB slider for the low-storage alert.

Status: released as 1.5.0 on 2026-12-29, partly tested on the S23. Both switches are off
until turned on. While hot, new video conversions are refused (copying the video and audio-only
conversion still run). Heavy tasks are stopped and started again through Jellyfin's API, signing in
with an administrator password the app keeps encrypted. "Run only while charging" from item 3 is not
part of this phase.

### 1.6.0: new interface

A floating navigation bar with a round Open Jellyfin button, a shorter Home with a "Connect another device"
page, and Settings split into seven pages. Released as 1.6.0 on 2026-12-29, partly tested on the S23.

### Phase 3 (1.7.0): your data

- **USB storage** (item 4 below). An unplugged drive must not make Jellyfin drop items.
- **Backup and restore** to a folder or USB drive, and a **move to a new phone** with library paths fixed.
  Use Jellyfin's own backup if 12.4 has one. A backup is taken before Reset Jellyfin and Reinstall runtime.

Status: released as 1.7.0 on 2026-12-29, partly tested. Jellyfin 12.4 has a backup API, but restoring through it needs
a running server and an administrator sign-in, so Pocketfin's own file backup was completed instead.
Export was tested on the S23; restore, a USB drive and a second phone were not. A new drive is pointed
out, but its folders are not yet added to a library for you.

### Phase 4 (1.8.0): reach and extras

- **LAN discovery** (released in 1.8.0): hold a Wi-Fi multicast lock while the server runs.
- **DLNA:** dropped. Jellyfin apps find the server without it.
- **Animations:** Material 3 Expressive motion for tab switches, predictive back, pages, sheets and
  expanding cards and rows, respecting "Remove animations".
- **Plugin starter pack:** Playback Reporting, Intro Skipper (third-party repository). Chapter images are
  part of Jellyfin, so need no plugin.
- **Start on boot** (item 1 below, start-on-boot part; released in 1.8.0, tested on the S23).

### Phase 5 (1.9.0): run the server from Pocketfin

The admin jobs move into native screens that use the server's own API on the phone. The web stays for
watching and for editing metadata and artwork.

- **Libraries:** add, rename and remove libraries and folders with Android's folder picker, so no path is
  typed; library options; folders that are not on the phone; USB drives.
- **First-time setup:** the administrator account through the Startup API, without the web wizard.
- **Dashboard:** what is playing and why it transcodes, scheduled tasks, activity, drives, item counts and
  recently added, updated live over the server's socket.
- **Users:** add, delete, set passwords, choose the libraries each one sees; Quick Connect and
  signed-in devices.
- **Also:** Stop asks first; charts for plays, library make-up, processor, memory and storage.

The owner signs in once; Pocketfin keeps only the server's API key, encrypted with the phone's keystore.

Status: released as 1.9.0 on 2026-12-30, partly tested. Tried on the S23 against the signed-in server with a temporary
library and user, removed afterwards: folders added and removed, rename, options, library access, live
task progress. Not tried: first-time setup, setting or removing a password, moving a missing folder, and a
stream on the dashboard. The screens then took the look of Home and Settings. Quick Connect with a real code and signing out a
real device were not tried.

### 1.10.0: new components and three screen fixes

expressive-charts 0.3.0. Loading placeholders, a live status line, library figures with the week's plays
against the week before (only when the server's log goes back that far), an event timeline and a sortable
table of signed-in devices on the server screens; rolling processor, memory and temperature figures on
Home; a stepper for setup and restore, showing only stages the app really reports. Fixed: the setup
screen on an installed phone, the layout of benchmark and codec audit results, and the memory profile
choice (now a Material 3 Expressive segmented list).

Also: server log search, level colours, wrap and pause; a frosted glass bottom bar with a switch; tabs that
slide and a predictive back preview; a larger bar in landscape; versions read from the installed runtime;
one Installed card on the setup screen.

Status: released as 1.10.0. Partly tested on the S23; the restore stepper has not been run.

1.10.1 (released): dialog fixes. Report a bug uses the app's own style, long choice lists wrap, and fields and
Cancel buttons match the rest of the app.

1.11.0 (released): a redesigned home screen widget in small, medium and large sizes. The large size and the
two last picker fixes have not been checked on a phone, and Stop has not been tried while something plays.

1.12.0 (released): HDR video converted entirely on the chip (decode, tone map and resize, encode) with a live
Video chip card on Home; layouts for landscape and tablets; the home screen widget refreshed off the screen's
thread, which ended the tab lag; CPU and memory trends as areas. HDR conversion has only been run on the S23.

1.12.1 (released): H.264 headers repeated on every keyframe in MPEG-TS segments, so a seek into a
conversion no longer hangs the Jellyfin app. HEVC output from the chip is still open.

### Next releases (agreed 2027-01-01)

Ask before starting each release.

- **1.12.x fixes:** a restart limit that holds, no rewrite of network.xml at every start, wake lock renewal past 24 h,
  leftover FFmpeg cleanup after a crash, reset PIN hidden on the lock screen, check the .NET ThreadPool
  ForceMin/ForceMax settings, Wi-Fi lock during playback, unused API key hiding code, signing that
  refuses the public test key, and a 16 KB alignment check in CI.
- **1.13.0 safety:** encrypted backups or a warning, staged install with rollback, recovery preferring an old zip over a
  newer copy, the unauthenticated library scan after import, and an empty or mismatched database
  overwriting a good backup (verify first).
- **1.14.0:** remove Termux. Move pathfix into the app first; keep paths, applicationId and sharedUserId.

### Added 2027-01-01, after the releases above

- **OLED mode:** a true black theme for the whole app.
- **Native server screens:** what Jellyfin's web dashboard offers for running the server, rebuilt as Material 3 Expressive
  screens on Jellyfin's APIs, reusing what Pocketfin already has. Order: server management, then the APIs, then the screens.
- **After that:** try running Jellyfin without its web client (headless).

1.12.2 (released): the 1.12.x fixes and OLED mode. The .NET thread pool rename was left out on purpose, since it
would cap the server's threads for the first time. A server that freezes after start-up is still not detected.

1.13.0 (released): safety. Backups never replace a good copy with a blank or unrelated database, can be locked with
a password, and the database is checked before the server starts. A runtime install that is cut off leaves the working
one in place. Restore with a password and a reinstall cut off part way were checked on the S23; a damaged database was
not tried on a phone.

1.14.0 (released): the Termux modules are gone and the app lives in its own namespace. On the S23 it installed over
1.13.0, and playback, restore, a runtime reinstall and the widget restart were checked. A first install on a clean phone
and start on boot were not tried.

1.15.0 (released): HEVC pieces from the video chip decode on their own, MKV seek repair, recently added posters on
Home and client device checks. On the S23: HEVC pieces were checked one by one (not by seeking in a player), a broken
test MKV was repaired and played, posters opened their item and one device was recorded. Not tried: large or HDR files
in MKV repair, and devices other than the S23.

1.15.1: recently added posters removed from Home. They belong in the admin screens planned for 2.0.0; the code
(HomePosters, LibraryPosters, ui/PosterSection) is kept for that.

1.16.0: jellyfin-ffmpeg 8.1.4-1 (runtime-12.4.0-2). The installed marker is now named after the runtime, so an update
that changes the runtime unpacks it on the next start.
1.17.0: the admin screens of
`CONSOLE_SERVER_PLAN.md` (first-time setup, a Server page, user permissions, a switch to run without the
web client), with the posters on the dashboard (`HomePosters` is now `RecentPosters`). The web client
stays and stays on by default.

On the S23: posters, rotation, the Server page, renaming and library options. Not tried: first-time setup, anything that
asks for the phone lock (permissions, API keys, the web client switch), and non-admin library access.

1.18.0: browse, identify, refresh and delete items; per-library languages and sources. On the S23: search, identify,
refresh, the delete warning (cancelled) and reordering a source. Not tried: confirming a delete, which asks for the phone lock.

1.19.0: plugin catalog and repositories, networking, task schedules and server logs. On the S23: all four pages load, a log
opens at its end, and a schedule was added. Publishing an address and removing a schedule ask for the phone lock and
were not completed; installing a plugin and switching remote access were not tried.

2.0.0: the app is the server console. The round button opens Your server and Open Jellyfin moved to the status
card; Material 3 Expressive pass over the admin screens (pickers, rows, buttons, fields, menus); library scan
progress on Libraries; memory limits up to 4 GB; release notes for skipped versions.
At most two conversions at once (three 4K ones had Android end the app on the S23), one on phones with 4 GB or
less. HDR tone mapping switch under Video chip and codecs; Jellyfin's own setting does not reach software tone
mapping. Runtime `runtime-12.4.0-3` drops a leftover settings file. Tested on the S23 and a Nokia G10 (4 GB,
Helio G25): figures in the README. The G10's decoder cannot tone map and its graphics driver is closed to apps,
so HDR there converts only with tone mapping off.

2.1.0: HLG converted on the video chip (3.2x against 1.8x for a 4K clip on the S23, the converter
alone); a new runtime is on trial until the server has started on it; scheduled backups; a limit on what a backup
may unpack. Also: the plugin catalog waits as long as the server does; no plain key file when a phone's keystore
is missing; the reset PIN is never written to a file. Rollback and scheduled backups tried on the S23.
Jellyfin now gets a folder of fallback fonts (it was given a single file), and the automatic database copies no
longer hold signed-in devices or API keys.

2.1.1: recovery unpacks no more than a backup should hold; a scheduled backup is encrypted unless that is
switched off. The pill can be dragged, along the bottom and up the side, and moves on one spring with its pages.
Converted playback with seeking, HDR10 and HLG was run through the server on the S23.

2.1.2: a backup's description file is read only up to 1 MB, so a crafted one cannot fill the memory.

2.2.0: native screens for what still needed the web dashboard: pause, stop or message a playing device; session and
internet bitrate limits and parental controls per user; an item's details and artwork; its subtitles. The screen
lock is now asked only when something is erased or someone is let in. Tried on the S23; subtitle downloading and
online artwork were not.

### Charts

Add `io.github.waadarsh:expressive-charts` 0.2.0 (Maven Central) for Vitals (temperature, CPU and memory
over time), the phase 1 storage page (what uses the space) and the phase 2 heat guard (temperature with
the limit as a line).

### Open questions

- Heat guard: lower the bitrate, allow fewer streams, or refuse new transcodes?
- One release per phase, or one per feature?

## Order

The order the earlier items were first planned in. The phases above now set the release order.

| Step | Feature | Size | Status |
|---|---|---|---|
| 0 | Make the app ours | small | Done |
| 1 | Stay alive: start on boot, restart after a kill | medium | Start on boot released in 1.8.0; no periodic restart check |
| 2 | Battery optimisation prompt | small | Not built |
| 3 | Charging and heat rules | medium | Not built |
| 4 | USB and SD drives: add and rescan | large | Not built |
| 5 | Remote access: Tailscale switch | small to medium | Card built (address, open or install Tailscale); the connect switch is not |
| Held | NPU subtitles | large | On hold |

Item 2 ships in phase 1, items 3 and 4 in phases 2 and 3, and start on boot in phase 4. Restarting after a
kill (the rest of item 1) is not in a phase yet.

## 0. Make the app ours

**Done:** the app is called Pocketfin (`dev.waadarsh.pocketfin`), the updater and bug reports point at
this repository, release builds are signed with a private key kept outside git, and releases are published
(1.3.0 is the latest). The media folder is `PocketfinMedia`.

**Left:**
- `assets/fpcalc` is gone with Lidarr, so there is nothing to rebuild.
- Releases are built and signed on the maintainer's PC and uploaded by hand. The "Release Bot"
  workflow is switched off on purpose, so the key is not stored on GitHub.

## 1. Stay alive

**Status:** start on boot is built and tested on the S23 (the server started by itself after a restart), released in 1.8.0. The periodic restart check is not built.

**Now:** `JellyfinServerService.java` returns `START_STICKY` and restarts the server after Android
kills it. `BootReceiver.java` starts it after a restart and first unlock when "Start when the phone
starts" is on and it was running.

**Approach:** add a boot receiver that starts the service when a new "Start on boot" switch is on and
the server was running before. Renew the wake lock while the server runs. Add a periodic check
(`JobScheduler`) that restarts a server that should be running.

**Files:** new `BootReceiver.java`, `AndroidManifest.xml`, `JellyfinServerService.java`,
`PocketfinActivity.java` (switch), tests.

**Risks:** app data is locked until the first unlock after a reboot, so the server cannot start
before that. Samsung can still put the app to sleep. The app now targets API 35, so check the
background-start and foreground-service rules of Android 14 and newer.

## 2. Battery optimisation prompt

**Status:** not built. The prompt is still shown only during setup.

**Now:** `PocketfinActivity.requestIgnoreBatteryOptimizationsIfNeeded()` asks during setup, and there
are shortcuts to maker-specific settings screens. Nothing shows later whether it is still granted.

**Approach:** a status row on the home screen when the exemption is missing, with a button that asks
again. Ask when the user turns on "Start on boot". Never nag on every launch.

**Files:** `PocketfinActivity.java`.

**Risks:** Samsung's sleeping-app lists are separate and can only be explained, not read.

## 3. Charging and heat rules

**Status:** not built.

**Now:** `diagnostics/ResourceMonitor.kt` can read the thermal status, but nothing calls it. There is
no charging logic. (Read from "wait on it" as possibly meaning heat; to be confirmed.)

**Approach:** two settings, both off by default: run only while charging, and stop new video
transcodes when the phone is hot. Direct play keeps working. The FFmpeg launcher
(`assets/videochip/ffmpeg-launcher.sh`) can check a flag file that the app writes, as it does for the
video chip switch.

**Files:** new `PowerRules.java`, `JellyfinServerService.java`, `diagnostics/ResourceMonitor.kt`,
`VideoChip.java`, the launcher script, `PocketfinActivity.java`, tests.

**Risks:** a refused transcode looks like a playback error in Jellyfin. Android limits how full the
battery charges only through its own setting, which the app cannot change.

## 4. USB and SD drives

**Status:** not built. Library folders can be chosen on internal or external drives, but nothing
reacts when a drive is plugged in or removed.

**Now:** `StorageDriveHelper.java` lists volumes and `MediaStorageManager.java` checks them.
`PocketfinActivity.java` refreshes the screen on plug and unplug, only while it is open.

**Approach:** listen from the service. When a known drive appears, add its media folders to Jellyfin
through the local API and start a scan. When it goes, pause the scan and keep the library entries.
Ask once for each new drive.

**Files:** new `DriveWatcher.java`, `StorageDriveHelper.java`, `MediaStorageManager.java`,
`JellyfinServerService.java`, `PocketfinActivity.java`, tests.

**Risks:** Jellyfin runs as a plain process and may not read a drive the app can see. Test this first
on the real drive. Removing a drive during a scan must not delete library data. The app needs a
Jellyfin login or API key to add folders.

## 5. Remote access

**Status:** partly built (1.1.0). Settings has a Remote access card that shows whether the Tailscale
app is installed, opens it or sends you to the store, and shows the server's Tailscale address
(`NetworkUtils.java`). The switch below is not built.

**Approach:** a switch that asks the official Tailscale app to connect or disconnect, with a link to
install it. Check that the installed Tailscale version accepts this request before building.
Building Tailscale into Pocketfin is a much larger job and is not planned.

**Files:** new `TailscaleControl.java`, `AndroidManifest.xml` (package query), `PocketfinActivity.java`,
tests.

**Risks:** the user still signs in inside Tailscale. Only one VPN can run on Android at a time.

## 2.0.0: small phones and skipped releases

- **Memory limits.** Auto now limits phones reporting 4096 MB or less. Limited profiles convert one video
  at a time and refuse HDR tone mapping on the processor (HDR10 on the chips still runs), with a
  notification saying why. Hidden screens give up posters and, when Android is short of memory and
  nothing plays, the web view. No saving has been measured. Tried on a 4 GB Nokia
  G10 (see above). From Android 14 a running server is told little beyond "hidden", so the web view is rarely given up.
- **Release notes.** The update screen shows the notes of every release newer than the installed one.

## Held: NPU subtitles

**Now:** on hold, nothing in the app. Separate tests on the S23 show an app can use the NPU for a language
model, but speech recognition has not been tested.

**Approach when resumed:** first measure a Whisper-type model on the NPU, then write an `.srt` file
next to the video while the phone is idle and charging.

**Files:** to be decided after the test.

**Risks:** large model download, heat, accuracy in languages other than English, and a much bigger
app if the runtime is bundled.
