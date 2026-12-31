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
| Jellyfin, FFmpeg | `shipped` in `runtime/versions.json` on `main` | The badge follows the file; the file is edited by hand when the bundled runtime changes. |
| Android 10+ ARM64 | Fixed text | No. Edit it only if `minSdkVersion` or the processor type changes. |

The all-time download total is left out on purpose: the build downloads the runtime pieces from a release of
this repository, and those downloads would swamp the app's own.

Shields.io and GitHub cache badges, so a change can take a few minutes to show. The two version badges read
from `main`, so they work only once the `shipped` entry is there.

`shipped` is separate from the `jellyfin` entry in the same file and from the FFmpeg recipe, which say what the
next runtime build will use. For example, the recipe is at FFmpeg 8.1.4 while the released app has 8.1.3.

## Release checklist

Still manual at each release:

1. Set `versionName` and `versionCode` in `app/build.gradle`.
2. If `runtime/runtime.lock` changed, set `shipped` in `runtime/versions.json` to the versions in the new
   runtime, and update the versions in `THIRD_PARTY_LICENSES.md`.
3. README: move what now ships out of "Coming in 2.0.0" into "Features", and check "Requirements" and
   "Limitations" against what was tested.
4. Update the status in `docs/FEATURE_PLAN.md`.
5. Write the release notes. Attach the APK, its `.sha256` and the patch from `tools/make-patch.sh`. Never
   attach a `.patch.sha256`.
6. Push the release commit and tag by full commit ID, and publish the exact APK that was tested.
7. Open the repository page and check that the badges show the new version.

Once, for 2.0.0:

- Take new screenshots and add them to the README. The files in `docs/screenshots` show the old interface
  inherited from Fishbowl. Use test media and hide addresses and account names.
- Apply the About settings above.
