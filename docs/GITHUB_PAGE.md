# GitHub page for 2.0.0

Proposed settings for the repository page. Nothing here has been applied.

## About

**Description**

> A Jellyfin media server that runs on your Android phone. No root, no computer left on. Video conversion on the phone's video chip.

**Website**

`https://github.com/waadarsh/Pocketfin/releases/latest`

**Topics** (the repository has none today)

`jellyfin`, `jellyfin-server`, `media-server`, `android`, `android-app`, `self-hosted`, `homelab`, `arm64`,
`ffmpeg`, `mediacodec`, `transcoding`, `dotnet`, `jetpack-compose`, `material-design-3`

To apply, after the owner agrees:

```bash
gh repo edit waadarsh/Pocketfin \
  --description "A Jellyfin media server that runs on your Android phone. No root, no computer left on. Video conversion on the phone's video chip." \
  --homepage "https://github.com/waadarsh/Pocketfin/releases/latest" \
  --add-topic jellyfin,jellyfin-server,media-server,android,android-app,self-hosted,homelab,arm64,ffmpeg,mediacodec,transcoding,dotnet,jetpack-compose,material-design-3
```

Releases are already tagged `vX.Y.Z`. "Tags" in the About box are the topics above.

## Badges

| Badge | Source | Updates by itself |
| :--- | :--- | :--- |
| Release, release date | GitHub releases | Yes, when a release is published. Pre-releases are not counted. |
| Downloads (latest) | GitHub release assets | Yes. It adds up every file of the latest release (APK, checksum, patch). |
| Build | `build.yml` on `main` | Yes, on every push to `main`. |
| Last commit | `main` | Yes. |
| Licence | GitHub's reading of `LICENSE` | Yes. |
| Jellyfin, FFmpeg | `jellyfin` and `ffmpeg` in `runtime/runtime.lock` on `main` | Yes. `tools/make-runtime-lock.py` reads them from the packed runtime, and the app build uses that same lock. |
| Android 10+ ARM64 | Fixed text | No. Edit it only if `minSdkVersion` or the processor type changes. |

The all-time download total is left out on purpose: the build downloads the runtime pieces from a release of
this repository, and those downloads would swamp the app's own.

Shields.io and GitHub cache badges, so a change can take a few minutes to show. The two version badges read
from `main`, so they work only once a lock with these two entries is there. No badge has a version number to
edit by hand.

The badges follow `main`, not the latest release. Merge a new runtime to `main` with the release that ships it.

## Release checklist

Still manual at each release:

1. Set `versionName` and `versionCode` in `app/build.gradle`.
2. For a new runtime, write `runtime/runtime.lock` with `tools/make-runtime-lock.py` (it fills in the two
   versions; do not type them), and update the versions in `THIRD_PARTY_LICENSES.md`.
3. README: add what now ships to "Features", and check "Requirements" and "Limitations" against what was
   tested. Take an action off the "not tried on a phone" line only after trying it.
4. Update the status in `docs/FEATURE_PLAN.md`.
5. Write the release notes, with a `versionCode:` line. Attach the APK, its `.sha256` and the patch from
   `tools/make-patch.sh`. Never attach a `.patch.sha256`. The update screen shows these notes to everyone
   who skips the release.
6. Push the release commit and tag by full commit ID, and publish the exact APK that was tested.
7. Open the repository page and check that the badges show the new release and the bundled versions.

Once, for 2.0.0, in this order:

1. Merge the 2.0.0 code and these documents into `main`. If `README.md` conflicts, keep this version.
2. Take new screenshots on the 2.0.0 build: Home with the round button and **Open Jellyfin**, the Your server
   dashboard, Libraries during a scan, the Server page, and one landscape view. Use test media and hide
   addresses and account names.
3. Add them to the README, between the introduction and "Features". The files in `docs/screenshots` show the
   old interface inherited from Fishbowl, so do not use them.
4. After the owner agrees, apply the About settings above with the `gh repo edit` command.
5. Open the repository page and check the description, website, topics, screenshots and all the badges.
   The two version badges show an error until step 1 is done.
