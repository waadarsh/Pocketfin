# Fishbowl's limitations and Pocketfin, for 2.0.0

Compared with the "Known Limitations" and requirements in Fishbowl's README on `main` (v1.5.0-beta.2, its
newest release when this was written). Pocketfin was checked by reading its code and notes. No new tests
were run. Effort is a rough size: small, medium or large.

Which two limits were meant is not confirmed. The two below that come first are the likely ones.

## 1. Memory limits on 3 to 4 GB phones

Fishbowl: heavy apps in front, two 1080p hardware conversions at once, or software HDR tone mapping at 1080p
can still get the server killed by Android.

**Pocketfin has this too**, in principle. It has not been run on such a phone.

What it has now:

- A memory profile (`MemoryProfile.java`): a .NET heap limit, two encoding threads, throttling and segment
  removal. Automatic only when the phone reports 3584 MB or less.
- A restart after Android kills the server, limited to 3 in 10 minutes.
- HDR10 conversion on the chips, which avoids software tone mapping when the video chip switch is on and the
  phone's chips can do it. Its memory saving has not been measured.

Gaps found in the code:

- A "4 GB" phone that reports more than 3584 MB gets **no limits** on Auto.
- Nothing limits how many conversions run at once.
- When the chip path does not apply (other HDR types, switch off, a chip that cannot), tone mapping is in
  software.

What can be done:

| Step | How | Effort |
| :--- | :--- | :--- |
| Cover 4 GB phones | Raise the Auto threshold for the Low profile to about 4096 MB, and change the text that says "less than 4 GB" | Small |
| One conversion at a time on limited profiles | The app writes a flag, and the FFmpeg launcher refuses a second encode while another is alive, as the heat guard refuses one | Small to medium |
| No software HDR tone mapping on limited profiles | Refuse it in the launcher, or cap the output size | Small |
| Free app memory under pressure | Drop cached pictures and the web view when Android asks | Small |
| Web view in its own process | So that its memory can be reclaimed apart from the app | Medium |

A refused conversion shows in the player as a playback error, so it needs a clear notification. These steps
make a kill less likely; they cannot prevent one. One earlier measurement on the S23 showed no saving in idle
memory with the Low profile (about 400 MB either way), so no saving should be promised.

**Needs a device we do not have:** a 3 or 4 GB phone. Forcing the Low profile on the S23 tests that the settings
apply and playback still works, not behaviour under memory pressure.

## 2. One tested chip

Fishbowl: tested on one Snapdragon 6 Gen 1; MediaTek, Exynos, Tensor, Unisoc and Kirin are untested.

**Pocketfin partly has this.** It has run on a Galaxy S23 and a Galaxy S26 Ultra, but both are flagship
Snapdragon phones from one maker, and most testing was on the S23.

What the code already does for other chips: reads the chip's codec list instead of assuming a model; tries a
few frames on the chip before using it and falls back to software; falls back when the decoder cannot tone map (the fully chip-side HDR path needs Android 12 or newer).

Where another chip could still fail:

- Resizing and tone mapping on the graphics chip copies `/vendor/lib64/libOpenCL.so`. Other phones may not have
  it, or it may not load.
- Keyframe placement and repeated video headers were fixed for behaviour seen on the S23. The short trial run
  would not catch a different fault of this kind: seeking could break.
- HEVC encoding relies on the chip's native encoder interface behaving as it does on the S23.

What can be done:

| Step | How | Effort |
| :--- | :--- | :--- |
| Compatibility report | A button that copies chip name, Android version, codec list and the result of a short conversion test, plus an issue form | Medium |
| Collect reports | Ask users of other phones and list confirmed phones in the README | Small, depends on others |
| Borrow remote phones | Samsung Remote Test Lab or Firebase Test Lab offer real phones, some with other chips. Check that they allow what is needed (large APK, file access, playback) | Medium |
| Segment check in the trial | Check that a later segment decodes by itself before using the chip for a codec | Medium |

**Needs a device we do not have:** MediaTek, Exynos and Tensor phones. Until one has been tried, the
limitation stays.

## Other limitations in Fishbowl's README

| Fishbowl limitation | Pocketfin | Can we overcome it | How and effort | Needs other hardware |
| :--- | :--- | :--- | :--- | :--- |
| Android 7 to 15 devices untested | Needs Android 10 or newer. No record of testing across versions | Partly | Remote test phones or user reports. Medium | Yes |
| No 16 KB page hardware tested | Same. The build checks alignment (`tools/check-16kb.py`) | Yes, with a device | Run on a 16 KB device or a phone with a 16 KB developer option. Small | Yes |
| OpenCL blocked for apps on Android 16 | Overcome on the S23: the driver is copied into app storage and loaded from there | Done for the S23 | Confirm on other chips | For other chips |
| Web view not in a separate process | Same | Yes | `android:process` and message passing. Medium | No |
| No multi-hour endurance test | Same, none recorded | Yes | Play for several hours and record memory, heat and restarts. Small work, long run | No |
| Playback Reporting plugin logs an error on stop | Not checked. The plugin is offered in the starter pack | Not ours to fix | Watch the log after installing it. Small | No |
| Connection by custom IP, URL or QR removed | Addresses are shown under "Connect a device". Published addresses are in unreleased 2.0.0 work. No QR code found | Yes | Show the address as a QR code. Small | No |
| Server reports `127.0.0.1` as its local address | The default `network.xml` publishes the address the player asked on. Not verified on a phone | Probably done | Read `/System/Info/Public` from another device. Small | No |
| HDR playback in real clients not tried | HDR10+ clips played on the S23; other clients not recorded | Yes | Try a TV and a browser. Small | Needs those players |
| No Dolby Vision profile 5 or HDR10+ samples | HDR10+ tried. Dolby Vision profile 5 untried and not on the chip path | Test: yes | Get a sample and see what software conversion does. Small to test | A sample file |
| Automatic chip-to-software fallback during playback untried | No mid-playback fallback: the choice is made before starting. A stalled HDR converter ends after 15 seconds | Partly | Restart the same conversion in software after a chip failure. Medium | No |
| Several clients converting at once untested | Same | Yes, test it | Two players against the S23 or S26 Ultra. Small | No |
| Screen-off hosting and Wi-Fi to mobile data switch untried | No recorded test of both. Server DNS is fixed to `8.8.8.8` and `1.1.1.1` | Yes, test it | Screen off, then change networks. Small | No |
| Replacing a single runtime component untried | Not the same design: Pocketfin patches the whole APK | Not applicable | | |
| Kotlin and Robolectric updates deferred | Already on Kotlin 2.4.21 and Robolectric 4.18.1 | Done | | |

## Requirements compared

| | Fishbowl README | Pocketfin |
| :--- | :--- | :--- |
| Processor | ARM64 | ARM64 |
| Android | 7.0 or newer | 10 or newer |
| Memory | 3 GB minimum, 4 GB or more advised | No minimum stated, none tested below a flagship |
| Port | 8096 | 8096 |

Pocketfin should not state a memory minimum until a low-memory phone has been tried.

## Suggested order for 2.0.0

1. Raise the Auto memory threshold, and limit conversions to one on limited profiles.
2. Two-player and screen-off tests on the phones we have.
3. The compatibility report, so that other chips can be judged from real reports.

The README can then say what was done, but not that either of the first two limitations is gone.
