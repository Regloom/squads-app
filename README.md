# Squads 0.10.0 — Optional Calling Beta 2

Unofficial Android test builds from [caa86ab](https://github.com/Regloom/squads-app/tree/caa86abbdea5828a86e6b3087362fa1de8a92db5). All three are minified `releaseDev` APKs signed with the same development key as the previous preview.

**Use a test device or a separate Android profile.** All three APKs use `com.squads.app.dev` and replace each other. Do not install over another development build with data you need. The extended fork uses a different database version.

| Download | Size | Contents |
|---|---:|---|
| [Standard](https://github.com/Regloom/squads-app/raw/preview/calling-0.10.0/squads-standard.apk) | 2.54 MiB | No WebRTC or calling permissions |
| **[Calling (ARM64)](https://github.com/Regloom/squads-app/raw/preview/calling-0.10.0/squads-calling-arm64.apk)** | **13.83 MiB** | Recommended for phones running 64-bit ARM Android. Includes Teams calls and meetings. |
| [Calling (Universal)](https://github.com/Regloom/squads-app/raw/preview/calling-0.10.0/squads-calling.apk) | 44.18 MiB | Teams calls and meetings, WebRTC for ARM64, ARMv7, x86 and x86_64 |

## Changes since Beta 1

- Press Home during a full-screen video call to enter picture-in-picture on supported devices. A shared presentation takes priority over the camera.
- Expand the call notification to mute, unmute, switch between speaker and earpiece where available, or hang up.
- Outgoing camera video adapts to connection quality, with ceilings of 720p30, 480p20 and 240p12.
- The H.264 decoder checks frame size support and can return to hardware decoding on a compatible keyframe. The statistics panel shows HW, SW or both for multiple streams.
- Background connections send fewer heartbeats during extended idle periods and avoid unnecessary reconnects when the same network validates again.

## What to test

On an ARM64 phone we confirmed hardware H.264 decoding from 320×180 through 1280×720. The software-to-hardware transition passed automated tests but still needs a live stream that starts below the hardware decoder’s minimum size. Reports on low-bandwidth video and background message delivery are welcome.

If media stalls, the app may rejoin a meeting with the microphone and camera off. Direct calls are never automatically redialed.

We still need reports on incoming calls with the screen locked and Bluetooth headset controls. For background calls, enable **Profile → Instant Push → Background push service** and allow notifications. [Share feedback in Discussion #42](https://github.com/kernoeb/squads-app/discussions/42) with your device, Android version, build and steps. Please omit private meeting links, tokens and participant details.

[Previous preview: Beta 1](https://github.com/Regloom/squads-app/tree/c027f5373d808e2d9e7e3861b3aa71cba2debd53)

## SHA-256

```text
8d7d52f2f77367e46ff17c637e268b06a0c1aa611bf340fd5c56595ac60ce33a  squads-calling-arm64.apk
1d8c0af6ffe8ba168b08d7a9b47762c3e80cb50d2ae66061bbbb68a6fcf263ee  squads-calling.apk
cf3614954461a9a19bc668b63d3159fd4f9b20ba940e63f5bda241f9ebba3fa7  squads-standard.apk
```
