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
  <a href="https://jellyfin.org"><img src="https://img.shields.io/badge/dynamic/json?url=https%3A%2F%2Fraw.githubusercontent.com%2Fwaadarsh%2FPocketfin%2Fmain%2Fruntime%2Fruntime.lock&query=%24.jellyfin&label=Jellyfin&color=9B59B6&style=flat-square&logo=jellyfin&logoColor=white" alt="Bundled Jellyfin version" /></a>
  <a href="https://github.com/jellyfin/jellyfin-ffmpeg"><img src="https://img.shields.io/badge/dynamic/json?url=https%3A%2F%2Fraw.githubusercontent.com%2Fwaadarsh%2FPocketfin%2Fmain%2Fruntime%2Fruntime.lock&query=%24.ffmpeg&label=FFmpeg&color=007808&style=flat-square&logo=ffmpeg&logoColor=white" alt="Bundled FFmpeg version" /></a>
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

<p align="center">
  <img src="docs/screenshots/2.0-home.png" width="24%" alt="Home: the server running, with Restart, Stop and the phone's readings" />
  <img src="docs/screenshots/2.0-dashboard.png" width="24%" alt="Your server, Dashboard" />
  <img src="docs/screenshots/2.0-libraries.png" width="24%" alt="Your server, Libraries during a scan" />
  <img src="docs/screenshots/2.0-server.png" width="24%" alt="Your server, Server settings" />
</p>

## Features

### Server

- Start, stop and restart Jellyfin. **Open Jellyfin**, on Home's status card, opens its web page inside the app.
- Runs in the background with a notification, and is restarted after a crash or after Android ends it (with a limit that stops crash loops).
- Optionally starts when you open the app, or after the phone restarts and is unlocked.
- Home screen widget in three sizes, whose tall large form also opens the server screens, and a Quick Settings tile.
- Home shows addresses for other devices, processor, memory, temperature and network figures, and what is being converted.

### Your server: administration in the app

The round button beside the navigation bar opens **Your server** once the server is running. Sign in once as
administrator.

- **Setup:** the administrator account, the server's name, language and country, then the first library.
- **Dashboard:** what is playing and why it is converted, with pause, resume, stop and a message to that screen; tasks, storage, item counts, activity, play charts and recently added posters.
- **Libraries:** folders added with Android's folder picker, scans with their progress, details languages and sources, and items you can search, re-match, refresh or delete. An item's details and artwork can be edited, and a film or episode's subtitles listed, searched for, downloaded and removed.
- **Users:** library access, permissions, limits on sessions and internet bitrate, parental controls (maximum rating, unrated items, tags and access hours), passwords, Quick Connect and signed-in devices, including what each has played.
- **Server:** name, details language and country, API keys, plugins and their repositories, networking, task schedules, and the video conversion logs on Activity.

Searching for subtitles needs a subtitle provider such as the Open Subtitles plugin and its account. Each plugin's
own settings pages, Live TV, transcoding settings, branding and HTTPS have no screen here; use Jellyfin's web
dashboard for those.

The web client stays on by default. You can switch it off under **Your server, Server**, from the next server
restart. **Open Jellyfin** then disappears, nothing can be watched in a browser or on the server phone, and,
going by their source code, some Jellyfin apps stop working, among them the official Android, iOS and LG webOS
apps.

### Playback and video conversion

- Conversion runs in software by default. The **Use phone's video chip** switch uses the chip to decode (H.264, HEVC, VP9, AV1) and encode (H.264, and HEVC for players that ask for it), and falls back to software when a trial run on the chip fails. What the chip can do differs between phones.
- HDR10 and HLG (HEVC) to SDR on the phone's video and graphics chips, with the video chip switch on and where the phone's chips can do it.
- **HDR tone mapping** switch: on, converted HDR has normal colours; off, the processor skips that step, which is faster and works on phones with little memory, but looks washed out.
- Subtitle burn-in using the phone's fonts, and fallback fonts for styled subtitles in Indian scripts, Arabic, Hebrew, Thai, Greek and Cyrillic, where the phone has them.
- MKV repair: rewrite the index of files that will not seek, without re-encoding.

### Files and data

- Library folders on internal or USB storage, with notices when a drive is added or removed.
- Importer that sorts downloaded films and episodes into Jellyfin's folder layout, with optional TMDB details using your own API key.
- Storage page showing what uses the space.
- Backup and restore to a file, folder or USB drive, with optional password encryption.
- Scheduled backups, daily or weekly, keeping the last 3, 7 or 14, encrypted with a password unless you switch that off.
- If a new server runtime does not start twice in a row, the previous one is put back (same Jellyfin version only).

### Looking after the phone

- Health alerts for a stopped server, low storage and long use on battery.
- Optional heat guard that refuses new video conversions while the phone is hot, and an option to run heavy library tasks only while charging and cool. Both are off by default.
- Memory limits on phones that report 4 GB of memory or less, or when you choose them: Jellyfin uses less, one video is converted at a time, HDR is not tone mapped on the processor unless tone mapping is switched off (a notification says why), and hidden screens give up memory.
- Fingerprint or PIN before something is erased for good or someone or something new is let in (deleting a user or media, reset and restore, installing a plugin, remote access, API keys), if the phone has a screen lock.
- Activity log, diagnostics and account password reset.
- Updates inside the app, checked by SHA-256 and signature, as a small patch when you are one version behind. The update screen shows the notes of every release you skipped.

### Look

- Jetpack Compose with Material 3 Expressive, layouts for landscape and tablets, and an OLED black mode.
- Change tabs by tapping the pill or dragging along it.
- Optional Pocketfin theme for the Jellyfin pages, which after a server restart also reaches other Jellyfin apps through the server's Custom CSS (your own CSS is kept).

### Away from home

Pocketfin shows the server's Tailscale address and opens the Tailscale app. It does not run a tunnel or open
ports on your router itself.

### Privacy

There is no analytics or tracking. The app itself goes online to check GitHub for updates, and to TMDB if you
add your own API key. The automatic database copies in shared storage leave out signed-in devices and API keys, so
restoring from one asks you to sign in again; they still hold password hashes. Jellyfin fetches posters and details, and installs plugins, as it normally does.

## Requirements

- A 64-bit ARM phone or tablet (`arm64-v8a`)
- Android 10 (API 29) or newer
- At least 1 GB free for the first setup, plus your media

See [Tested phones](#tested-phones) for what each kind of phone can be expected to do.

## Tested phones

| | Samsung Galaxy S23 | Nokia G10 |
| :--- | :--- | :--- |
| Chip | Snapdragon 8 Gen 2 | MediaTek Helio G25 |
| Memory | 8 GB | 4 GB (the memory limits apply) |
| Android | 17 | 13 |
| First-time setup, libraries | Works | Works |
| Playing a file as it is | Works | Works |
| Converting one 4K or 1080p HDR10 video | 4K HDR10 at 4.2x | See below |
| Converting 4K HLG | 3.2x on the chip | Only with tone mapping off: 0.9x (1080p) |
| Converting Dolby Vision profile 5 | 2.2x, colours not checked | Not tried |
| Two conversions at once | Both keep up, about 2x each (4K) | One only; the second is refused with a notification |

On the Nokia G10, with the video chip switch on:

| Conversion on the G10 | Speed |
| :--- | :--- |
| 1080p H.264 or HEVC to 720p | 0.8x to 1.0x, so it may pause to buffer |
| 1080p H.264 or HEVC to 480p | 1.0x to 1.2x |
| 1080p HDR10 to 720p, tone mapping off | 0.7x |
| 4K HDR10, tone mapping off | 0.3x, not usable |
| Any HDR, tone mapping on | Refused: this chip cannot tone map HDR |

A speed of 1.0x keeps up with playback. Speeds are from short test clips and include the start, which took
about 10 seconds on the G10; real films can differ. **On a phone like the G10, play files as they are** (1080p
H.264 suits most players) and treat conversion as a fallback.

Pocketfin has also been used on a Galaxy S26 Ultra. Other chips have not been tested.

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
4. Create the administrator account **straight away**: tap the round button, then **Set up your server**. Jellyfin's web setup works too. Until the account exists, anyone on your network can create it.

From another device, browse to `http://<phone address>:8096`. Do not expose that port directly to the internet.

Media is kept in `/storage/emulated/0/PocketfinMedia/` unless you choose other folders.

Pocketfin's package ID is `dev.waadarsh.pocketfin`, so it installs next to other apps. It serves on port 8096,
so run only one server on that port at a time.

## Limitations

- Tested on the phones above only. Exynos, Tensor and other chips are untested.
- At most two videos are converted at once, and one on phones with 4 GB or less.
- A phone with 4 GB or less does not tone map HDR on the processor. Where its chip cannot either, turn tone mapping off or play the file as it is.
- Only HDR10 and HLG can be converted on the chips. Dolby Vision profile 5 is tone mapped on the processor.
- The memory limits have no measured saving, and Android can still end the server when memory runs short.
- Devices with 16 KB memory pages are checked at build time only, not tried on such hardware.
- No fallback font for Chinese, Japanese or Korean subtitles: the phone keeps those in a format Jellyfin does not read.
- The Nokia G10 figures above were measured on 2.0.0.
- Not yet tried on a phone: setting a user's password, switching remote access off, downloading subtitles and picking artwork found online.
- The internet bitrate limit applies only to connections from outside the home network, and has not been tried from there. Jellyfin's session limit counts signed-in sessions, not streams.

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

A release build needs your own signing key, named in the environment variables that
`app/build.gradle` reads. Keep the key outside git. To only check that release code compiles:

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

The memory profile is adapted from [FinBowl](https://github.com/Suz41/FinBowl) by Sujal Achari and contributors.

Pocketfin is built on:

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

Pocketfin is developed with the help of AI tools.
Changes are built, tested and tried on a physical phone before release; where something has not been tried,
the project notes say so.
