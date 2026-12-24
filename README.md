# Squads 0.10.0 — Optional Calling Beta 1

Unofficial Android test builds from [62ce767](https://github.com/Regloom/squads-app/tree/62ce767a1345789146cde5ae278702ad908b44a3). All three are minified `releaseDev` APKs signed with the same development key as the previous preview.

**Use a test device or a separate Android profile.** All three APKs use `com.squads.app.dev` and replace each other. Do not install over another development build with data you need. The extended fork uses a different database version.

| Download | Size | Contents |
|---|---:|---|
| [Standard](https://github.com/Regloom/squads-app/raw/preview/calling-0.10.0/squads-standard.apk) | 2.54 MiB | No WebRTC or calling permissions |
| **[Calling (ARM64)](https://github.com/Regloom/squads-app/raw/preview/calling-0.10.0/squads-calling-arm64.apk)** | **13.82 MiB** | Recommended for phones running 64-bit ARM Android. Includes Teams calls and meetings. |
| [Calling (Universal)](https://github.com/Regloom/squads-app/raw/preview/calling-0.10.0/squads-calling.apk) | 44.16 MiB | Teams calls and meetings, WebRTC for ARM64, ARMv7, x86 and x86_64 |

## What to test

On an isolated ARM64 build we tested two-way audio and video, receiving a desktop screen share, joining an active meeting and recovering after Wi-Fi/LTE changes. If media stalls, the app may rejoin a meeting with the microphone and camera off. Direct calls are never automatically redialed.

We still need reports on incoming calls with the screen locked and Bluetooth headset controls. For background calls, enable **Profile → Instant Push → Background push service** and allow notifications. [Share feedback in Discussion #42](https://github.com/kernoeb/squads-app/discussions/42) with your device, Android version, build and steps. Please omit private meeting links, tokens and participant details.

## SHA-256

```text
7130ae168add46df182ed290e13beeb35ec300ca0967f3d5df1f4f816baebcea  squads-calling-arm64.apk
5a61661f66775030cf3c6d3da8cf3243da6abb47c9bcbc74c810544e527f9aca  squads-standard.apk
a4d5159e49a0463c3e94bbdb1859a2451bd225e743b57045c6ee926ce7171781  squads-calling.apk
```
