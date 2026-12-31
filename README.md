<p align="center">
  <img src="art/pocketfin_logo.svg" width="120" height="120" alt="Pocketfin logo" />
</p>

<h1 align="center">Pocketfin</h1>

<p align="center">
  <b>A Jellyfin server that runs on your Android phone.</b><br>
  No root, no container, no computer left switched on.
</p>

<p align="center">
  <a href="https://github.com/waadarsh/Pocketfin/releases/latest"><img src="https://img.shields.io/github/v/release/waadarsh/Pocketfin?style=flat-square&label=release&color=00A4DC" alt="Latest release" /></a>
  <a href="https://github.com/waadarsh/Pocketfin/releases/latest"><img src="https://img.shields.io/github/release-date/waadarsh/Pocketfin?style=flat-square&label=released" alt="Release date" /></a>
  <a href="https://github.com/waadarsh/Pocketfin/releases/latest"><img src="https://img.shields.io/github/downloads/waadarsh/Pocketfin/latest/total?style=flat-square&label=downloads%20(latest)" alt="Downloads of the latest release" /></a>
  <a href="https://github.com/waadarsh/Pocketfin/actions/workflows/build.yml"><img src="https://img.shields.io/github/actions/workflow/status/waadarsh/Pocketfin/build.yml?branch=main&style=flat-square&label=build" alt="Build status" /></a>
  <a href="https://github.com/waadarsh/Pocketfin/commits/main"><img src="https://img.shields.io/github/last-commit/waadarsh/Pocketfin/main?style=flat-square" alt="Last commit" /></a>
  <br>
  <a href="https://jellyfin.org"><img src="https://img.shields.io/badge/dynamic/json?url=https%3A%2F%2Fraw.githubusercontent.com%2Fwaadarsh%2FPocketfin%2Fmain%2Fruntime%2Fversions.json&query=%24.shipped.jellyfin&label=Jellyfin&color=9B59B6&style=flat-square&logo=jellyfin&logoColor=white" alt="Bundled Jellyfin version" /></a>
  <a href="https://github.com/jellyfin/jellyfin-ffmpeg"><img src="https://img.shields.io/badge/dynamic/json?url=https%3A%2F%2Fraw.githubusercontent.com%2Fwaadarsh%2FPocketfin%2Fmain%2Fruntime%2Fversions.json&query=%24.shipped.ffmpeg&label=FFmpeg&color=007808&style=flat-square&logo=ffmpeg&logoColor=white" alt="Bundled FFmpeg version" /></a>
  <img src="https://img.shields.io/badge/Android-10%2B%20ARM64-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 10 or newer, ARM64" />
  <a href="LICENSE"><img src="https://img.shields.io/github/license/waadarsh/Pocketfin?style=flat-square&color=F1C40F" alt="Licence" /></a>
</p>

<p align="center">
  <a href="https://github.com/waadarsh/Pocketfin/releases/latest"><b>Download</b></a> ·
  <a href="#features">Features</a> ·
  <a href="#requirements">Requirements</a> ·
  <a href="#install">Install</a> ·
  <a href="#limitations">Limitations</a> ·
  <a href="#build-from-source">Build</a> ·
  <a href="#credits">Credits</a>
</p>

---

## What it does

Pocketfin runs Jellyfin Server directly on an ARM64 Android phone, with .NET 10 and a Jellyfin build of
FFmpeg packed inside the app. Other devices connect to it like any Jellyfin server. The first start needs no
download.

It runs Jellyfin only. Unlike the project it started from, it has no Radarr, Sonarr, Lidarr, Prowlarr,
Jackett, Bazarr, Seerr or Transmission.

## Features

### Server

- Start, stop and restart Jellyfin, and open its web page inside the app.
- Runs in the background with a notification, and is restarted after a crash or after Android ends it (with a limit that stops crash loops).
- Optionally starts when you open the app, or after the phone restarts and is unlocked.
- Home screen widget in three sizes and a Quick Settings tile.
- Home shows addresses for other devices, processor, memory, temperature and network figures, and what is being converted.

### Your server, without the web dashboard

Under **Settings, Your server** (sign in once as administrator):

- First-time setup of the administrator account.
- Libraries and folders, added with Android's folder picker.
- A dashboard with what is playing and why it is converted, tasks, storage, item counts, activity and play charts.
- Users and their library access, passwords, Quick Connect and signed-in devices.
- What each device has played and why something was converted.

### Playback and video conversion

- Conversion runs in software by default. The **Use phone's video chip** switch uses the chip to decode (H.264, HEVC, VP9, AV1) and encode (H.264, and HEVC for players that ask for it), and falls back to software when a trial run on the chip fails.
- HDR10 (HEVC) to SDR on the phone's video and graphics chips, with the video chip switch on and where the phone's chips can do it.
- Subtitle burn-in using the phone's fonts.
- MKV repair: rewrite the index of files that will not seek, without re-encoding.

### Files and data

- Library folders on internal or USB storage, with notices when a drive is added or removed.
- Importer that sorts downloaded films and episodes into Jellyfin's folder layout, with optional TMDB details using your own API key.
- Storage page showing what uses the space.
- Backup and restore to a file, folder or USB drive, with optional password encryption.

### Looking after the phone

- Health alerts for a stopped server, low storage and long use on battery.
- Optional heat guard that refuses new video conversions while the phone is hot, and an option to run heavy library tasks only while charging and cool. Both are off by default.
- Memory profile that limits Jellyfin on phones that report less than about 3.5 GB of memory, or when you choose it.
- Fingerprint or PIN before actions that wipe or replace data, if the phone has a screen lock.
- Activity log, diagnostics and account password reset.
- Updates inside the app, checked by SHA-256 and signature, as a small patch when you are one version behind.

### Look

- Jetpack Compose with Material 3 Expressive, layouts for landscape and tablets, and an OLED black mode.
- Optional Pocketfin theme for the Jellyfin pages, which after a server restart also reaches other Jellyfin apps through the server's Custom CSS (your own CSS is kept).

### Away from home

Pocketfin shows the server's Tailscale address and opens the Tailscale app. It does not run a tunnel or open
ports on your router itself.

### Privacy

There is no analytics or tracking. The app itself goes online to check GitHub for updates, and to TMDB if you
add your own API key. Jellyfin fetches posters and details, and installs plugins, as it normally does.

## Coming in 2.0.0

**None of this is in a release yet.** It is being built on development branches and still needs testing on a
phone before it ships:

- A Server settings page, per-user permissions, a fuller first-time setup and recently added posters on the dashboard. An option to run the server without the web client; the web client stays on by default.
- Plugin catalogue and repositories, networking settings, task schedules and server logs.
- Browsing library items, matching and refreshing their details, and library settings.

## Requirements

- A 64-bit ARM phone or tablet (`arm64-v8a`)
- Android 10 (API 29) or newer
- At least 1 GB free for the first setup, plus your media

Pocketfin has been developed and tested on a Samsung Galaxy S23, and also used on a Galaxy S26 Ultra. Both have
Snapdragon chips. Other chips and phones with little memory have not been tested; see
[Limitations](#limitations).

## Install

Download `Pocketfin-v<version>-release-arm64-v8a.apk` from the
[latest release](https://github.com/waadarsh/Pocketfin/releases/latest), check it against the `.sha256` file
next to it, and install it. To install from a computer:

```bash
adb install -r Pocketfin-v<version>-release-arm64-v8a.apk
```

Then:

1. Open Pocketfin, allow **all files access**, and set battery use to **Unrestricted** so the server keeps running.
2. Wait for the first-time setup to unpack the server.
3. Tap **Start server**.
4. Create the administrator account **straight away**, under Settings, Your server, or in Jellyfin's web setup. Until it exists, anyone on your network can create it.

From another device, browse to `http://<phone address>:8096`. Do not expose that port directly to the internet.

Media is kept in `/storage/emulated/0/PocketfinMedia/` unless you choose other folders.

Pocketfin's package ID is `dev.waadarsh.pocketfin`, so it installs next to Fishbowl. Both use port 8096,
so run one server at a time.

## Limitations

- Tested on two Snapdragon Galaxy phones only. MediaTek, Exynos, Tensor and other chips are untested.
- Not tested on a phone with 3 or 4 GB of memory. Android can end the server when memory runs short.
- Several video conversions at once have not been tested.
- HDR other than HDR10 (for example Dolby Vision profile 5 or HLG) is not converted by the chip path.
- Devices with 16 KB memory pages are checked at build time only, not tried on such hardware.

What could be done about these is in [docs/LIMITATIONS_2.0.md](docs/LIMITATIONS_2.0.md).

## Build from source

You need JDK 17 or newer, Android SDK platform 37.1 and Android NDK 29.0.14206865. Gradle comes with the
wrapper. The first build downloads the server runtime (about 74 MB, checked by SHA-256 against
`runtime/runtime.lock`), so it needs a network connection. To use local copies instead, pass
`-PruntimeSource=<folder or URL ending in />`.

```bash
git clone https://github.com/waadarsh/Pocketfin.git
cd Pocketfin

./gradlew testDebugUnitTest
./gradlew assembleDebug
```

A release build needs your own signing key, given through `FISHBOWL_RELEASE_KEYSTORE_PATH`,
`FISHBOWL_RELEASE_KEY_ALIAS`, `FISHBOWL_RELEASE_STORE_PASSWORD` and `FISHBOWL_RELEASE_KEY_PASSWORD`
(the names are inherited from Fishbowl). Keep the key outside git. To only check that release code compiles:

```bash
./gradlew assembleRelease -PvalidateReleaseCompilation=true
```

## Project status

Released regularly since 1.0.0; see the [releases](https://github.com/waadarsh/Pocketfin/releases) for notes.
It is a personal project, so expect changes and rough edges. Plans are in
[docs/FEATURE_PLAN.md](docs/FEATURE_PLAN.md). See [CONTRIBUTING.md](CONTRIBUTING.md) to help, and
[SECURITY.md](SECURITY.md) to report a security problem.

## Author and maintainer

**Aadarsh Unni Wilson** ([@waadarsh](https://github.com/waadarsh))

## Credits

Pocketfin started as a fork of [Suz41/Fishbowl](https://github.com/Suz41/Fishbowl) by Sujal Achari
([@Suz41](https://github.com/Suz41)) and contributors. The original work remains their copyright. The memory
profile is adapted from [FinBowl](https://github.com/Suz41/FinBowl) by the same author and contributors.
Pocketfin is not an official Fishbowl release, so please report its problems here, not there.

It is built on:

| Component | Licence |
| :--- | :--- |
| [Jellyfin](https://jellyfin.org) server and web client | GPL-2.0 |
| [Jellyfin FFmpeg](https://github.com/jellyfin/jellyfin-ffmpeg) | GPL-3.0 (as built here) |
| [.NET](https://dotnet.microsoft.com) | MIT |
| Libraries from [Termux packages](https://github.com/termux/termux-packages) | each its own |
| [OpenSSL](https://www.openssl.org) | Apache-2.0 |
| [SQLite](https://www.sqlite.org) | public domain |

## Licence

[GNU General Public License v3.0](LICENSE). Bundled components, their licences and where their source is are
listed in [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).

Pocketfin is not affiliated with or endorsed by the Jellyfin project, Microsoft, Termux, Samsung or Google.

## Lawful use

Pocketfin is a media server for media you have the right to keep and play. It does not host, index,
download or distribute any content. You are responsible for following the copyright law where you live.

## AI assistance

Pocketfin is developed with the help of AI tools, as was the Fishbowl code it started from.
Changes are built, tested and tried on a physical phone before release; where something has not been tried,
the project notes say so.
