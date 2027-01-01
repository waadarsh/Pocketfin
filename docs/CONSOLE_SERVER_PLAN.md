# Pocketfin 2.0.0: a console-only server

Pocketfin is set up and run from its own screens through the server's API, and can run Jellyfin
without its web client. **Decided by the owner (2027-01-01): the web client stays in the runtime and
stays on by default.** It can be turned off under Your server, Server. The sections below on what
stops working apply only to a server whose owner has turned it off.

Paths are relative to `app/src/main/java/dev/waadarsh/pocketfin/`.

## How the server runs without it

`--nowebclient` on Jellyfin's command line (the same as `hostwebclient=false` in its configuration).
`Jellyfin.Server/StartupOptions.cs` turns the flag into that setting, and `Startup.cs` then serves
nothing under `/web`, while `Program.cs` sends `/` to the API description page and no longer requires
a web client folder ([source, release-12.z](https://github.com/jellyfin/jellyfin/tree/release-12.z/Jellyfin.Server)).
The API, the live socket, discovery and streaming are the same.

Checked on a PC on 2027-01-01 with `tools/check-console-server.py`, against the official Windows
server **12.3.0** (the phone runs 12.4.0; not yet checked there):

| Check | With web client | `--nowebclient`, no web folder |
|---|---|---|
| `/` | 302 to `web/` | 302 to `api-docs/swagger` |
| `/web/`, `/web/index.html`, `/web/manifest.json`, `/web/config.json` | 200 | 404 |
| `/health`, API description page | 200 | 200 |
| First-time setup, sign-in, keys, configuration, plugins, tasks | work | work |
| Quick Connect, library scan, direct play, HLS transcode, playback reporting, live socket | work | work |

## What stops working

| Client | Without the web client | How we know |
|---|---|---|
| Jellyfin for Android (official) | **Cannot be used.** It loads the server's `/` into a WebView and waits for the web client to report in; otherwise it times out back to the connect screen with an error | [WebViewFragment.kt](https://github.com/jellyfin/jellyfin-android/blob/master/app/src/main/java/org/jellyfin/mobile/webapp/WebViewFragment.kt) |
| Jellyfin for iOS (official "Jellyfin Mobile") | **Cannot be used**: a WebView of the server | [HomeScreen.js](https://github.com/jellyfin/jellyfin-ios/blob/master/screens/HomeScreen.js) |
| LG webOS | **Cannot be used**: reads `/web/manifest.json`, then shows the server's page | [index.js](https://github.com/jellyfin/jellyfin-webos/blob/master/frontend/js/index.js) |
| Jellyfin Media Player / Desktop, 1.11 and later | **Cannot be used**: uses the server's web client | [release discussion](https://github.com/jellyfin/jellyfin-desktop/discussions/682) |
| Xbox | Expected not to work: it "wraps the official Jellyfin Web interface". Whether it takes that from the server is not confirmed | [README](https://github.com/jellyfin/jellyfin-xbox) |
| Any web browser, phone or computer | **Nothing to show**; only the API description page | checked |
| Samsung Tizen | Expected to work: the web client is built into the TV app | [README](https://github.com/jellyfin/jellyfin-tizen) |
| Findroid | Expected to work: "completely native interface" | [README](https://github.com/jarnedemeulemeester/findroid) |
| Android TV, Roku, Swiftfin, Kodi add-ons, Streamyfin, Infuse | Expected to work: their own interfaces over the API. **Not confirmed from their sources or tried** | |

So a household with only iPhones, Android phones using the official app, LG TVs or computers would
have no client left without installing another one.

## What depends on the web client in Pocketfin

| Where | What it does | Without the web client |
|---|---|---|
| `JellyfinWebActivity` (Home's round button, notification, widget, Storage) | Shows the web client | Done: opens Your server instead |
| `PocketfinActivity.openPasswordResetPage` | Opens `/web/…forgotpasswordpin` | Done: opens Your server; Users, Password sets a new one without a PIN |
| `WebTheme`, `BrandingCss`, the theme switch in Settings | Styles web pages | Has no effect; hide or remove |
| `WebFolderPicker` | Folder button in the web dashboard | Unused; native screens pick folders |
| `WebPasswordCapture` | Remembers a password typed in the web page | Unused |
| Home's "Open Jellyfin" and "Starting web page…" | Wording | To be reworded |
| Server health checks (`/health`, `/System/Info/Public`) | | Unaffected |

## Inventory: native screens against the web dashboard

| Area | Native now | Still only in the web dashboard |
|---|---|---|
| First-time setup | Administrator, server name, details language and country, then first library | |
| Libraries | Add, rename, remove, folders, scan, six options | Per-library languages, metadata and image sources and their order, NFO, subtitle and lyric settings |
| Users | Add, delete, password, libraries, **permissions** | Parental ratings and tags, access times, bitrate limit, device and channel limits, home screen preferences |
| Devices, Quick Connect | List, sign out, sign a device in, **turn Quick Connect on or off** | |
| Dashboard | Playing, tasks (run, stop), activity, counts, plays, formats, storage | Stop or message a playing device, task schedules, server log files |
| Server | **Name, language, country, API keys**, web client switch | Branding, resume thresholds, trickplay, chapter images, cache paths |
| Plugins | **Turn on or off, uninstall**; two can be installed from Settings | Catalog, repositories, **each plugin's settings pages** |
| Playback | Video chip switch, HEVC output | Other transcoding settings |
| Network | | Remote access, base URL, published addresses, HTTPS |
| Items | Importer names new files | **Fix a wrong match, edit details or artwork, refresh, delete, collections** |
| Live TV | | All of it |
| Backups | Pocketfin's own | |
| Watching on the server phone | (through the web client) | Gone; a native client app is needed |

Bold in the middle column is new in phase 1.

## Phases

**Phase 1 (done on `feat/console-server`, with `main` 1.15.1 merged in; not tried on a phone).** Native setup with server name,
language and country, then the first library; a setup that stopped half way can be finished; a Server
page (name, language, country, Quick Connect, API keys, plugins); user permissions; the switch that
starts the server with `--nowebclient`; the PC check script.

**Phase 2: what an owner cannot do without the web pages.**
1. Item management: search for and fix a wrong match, refresh, delete.
2. Library settings: languages, metadata and image sources.
3. Plugin catalog and repositories; settings for the plugins people use (a plugin's settings are
   readable and writable as JSON at `/Plugins/{id}/Configuration`, but each needs its own screen).
4. Networking: remote access and published addresses.
5. Server log files and task schedules.
6. Rework Home, Settings and the widget for a server with no web pages.

**Phase 3: release.** Nothing to remove, as the web client stays. The release notes should say
plainly which apps stop working if it is turned off.

Left out unless asked for: Live TV, branding, parental schedules.

## Test on the phone

Before installing: the APK must be signed with the same key as the Pocketfin on the phone, and have a
version code no lower. A debug APK will not install over a release. **Do not uninstall to get round
it: that deletes the server's data.**

1. Install the build over the installed Pocketfin and start the server. Open Your server, Server.
2. Turn **Web client** off, confirm, then restart the server from Home.
3. From the PC: `adb forward tcp:18096 tcp:8096`, then
   - `curl -i http://127.0.0.1:18096/web/` gives 404;
   - `curl -i http://127.0.0.1:18096/` gives 302 to `api-docs/swagger`;
   - `curl http://127.0.0.1:18096/health` gives `Healthy`.
4. Force-stop the official Jellyfin app and open it. Expected: after a wait, the connect screen with an
   error. Note what it really does.
5. With a native client (Findroid, or Android TV on a TV): connect with Quick Connect from Users, play
   one file that plays directly and one that transcodes.
6. Home's round button, the notification and the widget's Open button lead to Your server.
7. Turn the web client on again, restart, and check that `/web/` answers 200 and the official app
   works as before.
8. Server page and Users, Permissions: change the server name and one permission, then change them back.

9. Dashboard: "Recently added" shows posters and a tap opens the item. With the web client off they
   show but do not open. Home has none.
10. With the web client off, stop the server and open Your server: "Turn the web client back on" is
    offered. Tap it, start the server, and check that `/web/` answers 200.

First-time setup needs a new server (after Reset Jellyfin, which erases it): test it only on a phone
whose server can be thrown away.

## Recently added posters

On the dashboard of "Your server" (`RecentPosters`, `LibraryPosters`, `ui/PosterSection`), in place of
the list of titles that was there. They were taken off Home in 1.15.1 and stay off it. An item opens
in the web client, so with that off the posters cannot be tapped.

## Fixed in the admin screens after merging

- An administrator that Jellyfin turned off after wrong passwords could not be turned on again, and
  still counted as a second administrator, so the last working one could be demoted or deleted.
- Permissions, library access and library options were saved from what had been read earlier, which
  could undo a newer change (for options, the library's folders too). Each is now read again first.
- With the web client off and no sign-in, there was no way to turn it back on. The sign-in and
  "not answering" screens now offer it.
