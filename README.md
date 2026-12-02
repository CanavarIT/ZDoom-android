<div align="center">

<img src="docs/logo.png" alt="ZDoom for Android" width="160" height="160">

# ZDoom for Android

**A native Android port of the ZDoom 2.9pre engine: touch controls, mod launcher, demo recording and LAN multiplayer.**

[![Android](https://img.shields.io/badge/Android-5.0%2B-9E1B1B?style=for-the-badge&logo=android&logoColor=white)](#requirements)
[![ABI](https://img.shields.io/badge/ABI-arm64--v8a-444?style=for-the-badge&logo=arm&logoColor=white)](#building-from-source)
[![Engine](https://img.shields.io/badge/engine-ZDoom%202.9pre-9E1B1B?style=for-the-badge)](#credits--licenses)
[![Demos](https://img.shields.io/badge/demos-record%20%26%20playback-9E1B1B?style=for-the-badge)](#demo-recording--playback)

![SDL2](https://img.shields.io/badge/SDL2-2.30.9-1f6feb?style=flat-square)
![OpenAL Soft](https://img.shields.io/badge/OpenAL%20Soft-1.23.1-1f6feb?style=flat-square)
![NDK](https://img.shields.io/badge/NDK-29.0.14033849-3DDC84?style=flat-square&logo=android&logoColor=white)
![Gradle](https://img.shields.io/badge/Gradle-9.0.0-02303A?style=flat-square&logo=gradle&logoColor=white)
![AGP](https://img.shields.io/badge/AGP-8.13.0-3DDC84?style=flat-square&logo=android&logoColor=white)
![C++](https://img.shields.io/badge/C%2B%2B-14-00599C?style=flat-square&logo=cplusplus&logoColor=white)
![Java](https://img.shields.io/badge/Java-17-ED8B00?style=flat-square&logo=openjdk&logoColor=white)
![Languages](https://img.shields.io/badge/UI-EN%20%7C%20RU-555?style=flat-square)

[Features](#features) ·
[Quick start](#quick-start) ·
[Controls](#touch-controls) ·
[Demos](#demo-recording--playback) ·
[Multiplayer](#multiplayer) ·
[Build](#building-from-source) ·
[Licenses](#credits--licenses)

</div>

---

## Features

- **Real ZDoom engine, not a clone.** ZDoom 2.9pre (`2.9pre-android`) with DECORATE, **ZScript**, ACS, FraggleScript, DEHACKED/BEX, MAPINFO/SBARINFO, voxels and the full resource-file stack (WAD, PK3, PK7, 7z, GRP, PAK, RFF, directories).
- **Games:** Doom, Doom II, Final Doom (TNT, Plutonia), Heretic, Hexen (+ Deathkings), Strife, Chex Quest, HacX, Freedoom, Blasphemer and more. See [Supported games](#supported-games).
- **Simple launcher:** pick an IWAD, tick mods, type extra command-line options, press **Play**. Your choices are remembered.
- **Touch controls built for Doom:** floating analog stick, drag-to-look, on-screen buttons, and a **drag-and-drop layout editor**.
- **Demo support:** `-record`, `-playdemo`, `-timedemo` with demos stored in a shared folder, `/sdcard/ZDEMO`, that any file manager can reach. See [Demo recording & playback](#demo-recording--playback).
- **LAN / hotspot multiplayer:** `-host` / `-join` over UDP, with a waiting screen that shows the host's IP addresses.
- **Software renderer** at an automatic phone-friendly resolution (about 360 lines, same aspect ratio as your screen, so no black bars).
- **Music:** MIDI (via the bundled software synths), OPL emulation (MUS/MIDI), tracker formats (MOD/IT/XM/S3M…), chiptune formats through Game Music Emu, plus OpenAL Soft for 3D sound.
- **Lifecycle-safe:** config is written when you close a menu or leave the app, so settings survive Android killing the process.
- **UI in English and Russian**, with light and dark themes.

## Requirements

| | |
|---|---|
| Android | **5.0+** (API 21), target API 34 |
| CPU | **arm64-v8a** (64-bit ARM) |
| Graphics | OpenGL ES 2.0 (used by SDL to present the frame) |
| Game data | **Not included.** You need your own IWAD, or a free one such as [Freedoom](https://freedoom.github.io/) |

## Quick start

1. Install the APK (from the Releases page, or [build it yourself](#building-from-source)).
2. Open the app and tap **Add WAD**. Pick your IWAD (`doom2.wad`, `freedoom2.wad`, …) and, optionally, mods. Files are copied into the app's folder.
3. Choose the game in the **Game (IWAD)** drop-down, tap the mods you want (long-press a mod to delete it).
4. *(Optional)* Type extra options, e.g. `+skill 3 -warp 1 5`.
5. Tap **Play**.

Prefer to copy files by hand? Drop them into:

```
/storage/emulated/0/Android/data/com.canavar.zdoom/files/
```

The launcher shows the exact path at the top of the screen.

## Supported games

The launcher treats these file names as IWADs (matched case-insensitively). Anything with the extension `.ipk3` / `.ipk7` is also treated as an IWAD.

| File | Game |
|---|---|
| `doom.wad`, `doom1.wad` | Doom / Doom Shareware |
| `doom2.wad`, `doom2f.wad` | Doom II (English / French) |
| `tnt.wad`, `plutonia.wad` | Final Doom |
| `heretic.wad` | Heretic |
| `hexen.wad`, `hexdd.wad` | Hexen, Hexen: Deathkings of the Dark Citadel |
| `strife1.wad` | Strife |
| `chex.wad`, `chex3.wad` | Chex Quest, Chex Quest 3 |
| `hacx.wad` | HacX |
| `freedoom1.wad`, `freedoom2.wad`, `freedm.wad` | Freedoom |
| `blasphem.wad` | Blasphemer |
| `rotwb.wad`, `square1.pk3` | Rise of the Wool Ball, Square |

**Mods and add-ons**

| Extension | How it is loaded |
|---|---|
| `.wad` `.pk3` `.pk7` `.pke` | passed with `-file` |
| `.deh` `.bex` | passed with `-deh` |

Everything else you type in **Extra options** is forwarded to the engine as-is, so the normal [ZDoom command line](https://zdoom.org/wiki/Command_line_parameters) works.

## Touch controls

| Area | Action |
|---|---|
| Left side | Floating analog stick: move and strafe, runs when pushed all the way |
| Right side | Drag to look |
| Fire button | Hold to shoot; **keep dragging the same finger to aim while firing** |
| Buttons | Fire · Use · Prev/Next weapon · Menu · Map · Console |
| Heretic / Hexen | Inventory left/right, Use item, Fly up/down |
| Optional | **Jump** and **Crouch** (turn on *Extra buttons*; Jump is always on in Hexen) |
| Menus | Tap = click · vertical swipe moves the highlight · horizontal drag works as a held mouse button (sliders) |
| Text input | The soft keyboard opens automatically when the game asks for text |

**Layout editor.** Tap **Customize controls** in the launcher. Drag any button or the stick to move it, tap to select, then **Hide / Show**, **Reset** or **Done**. Buttons marked *Required* cannot be hidden. The layout is stored in `touch_layout.txt` inside the game folder and picked up by the running game when the file changes.

**Look sensitivity** is the `touch_sensitivity` CVAR (default `2.4`). Change it from the in-game console: `touch_sensitivity 3`.

## Demo recording & playback

Demos are fully supported through the standard ZDoom switches. Put them in **Extra options**:

| Goal | Extra options |
|---|---|
| Record a demo | `-record mydemo -warp 1 5 +skill 3` |
| Play it back | `-playdemo mydemo` |
| Benchmark a demo | `-timedemo mydemo` |

- `-record` creates `mydemo.lmp` (the `.lmp` extension is added automatically).
- Recording ends when you quit the game, or earlier when you type **`stop`** in the console.
- Demos use the **ZDoom demo format** (`FORM`/`ZDEM`). Vanilla Doom demos are rejected with *"Cannot play non-ZDoom demos."*
- A demo only plays correctly with the **same IWAD and mods** it was recorded with.
- You can also play demo lumps stored inside a loaded WAD or PK3 (for example `-playdemo DEMO1`).

### Where demos are stored

On Android the working directory is read-only, so the port redirects demos to a **shared folder**:

```
/sdcard/ZDEMO/
```

The folder is created automatically, so you can copy, share or delete demos with any file manager. The launcher asks for the storage permission the first time you use `-record`, `-playdemo` or `-timedemo` (a **Demos folder** dialog with *Allow* / *Skip*).

| Android version | Permission | Demo location |
|---|---|---|
| 11 and newer | *All files access* (the dialog opens the system settings page) | `/sdcard/ZDEMO/` |
| 9 and older | Standard storage permission (runtime prompt) | `/sdcard/ZDEMO/` |
| 10 | Not obtainable (scoped storage), no dialog is shown | app folder (below) |
| Any, if you tap *Skip* | none | app folder (below) |

**Fallback app folder:** `/storage/emulated/0/Android/data/com.canavar.zdoom/files/demos/`

**Playback lookup order** for `-playdemo <name>`:

1. a demo lump in the loaded resource files
2. the path exactly as you typed it (absolute paths such as `/sdcard/Download/run.lmp` are used as-is)
3. `/sdcard/ZDEMO/<name>.lmp`
4. `<app folder>/demos/<name>.lmp`

## Multiplayer

Co-op and deathmatch over Wi-Fi, mobile hotspot or any LAN, using ZDoom's own netcode (UDP, default port **5029**).

| Role | Extra options |
|---|---|
| Host (2 players) | `-host 2` |
| Host, deathmatch | `-host 2 -deathmatch` |
| Guest | `-join 192.168.1.23` |
| Custom port | add `-port 5030` on every device |

- While the host waits, a **Multiplayer** panel shows the `-join <ip>` lines for up to three local IPv4 addresses (Wi-Fi / hotspot first, VPN last) and a **Cancel** button.
- All players need the **same IWAD, mods and options**.

## Files and folders

| What | Where |
|---|---|
| Game folder (IWADs, mods) | `/storage/emulated/0/Android/data/com.canavar.zdoom/files/` |
| Config and savegames | `<game folder>/.config/zdoom/` |
| Touch layout | `<game folder>/touch_layout.txt` |
| Demos | `/sdcard/ZDEMO/` (fallback `<game folder>/demos/`) |
| `zdoom.pk3` (engine data) | bundled in the APK, auto-extracted to private storage when it changes |

Engine output is forwarded to **logcat** with the tag `ZDoom` (net status uses `ZDoomNet`), which makes bug reports easy:

```bash
adb logcat -s ZDoom ZDoomNet
```

## Building from source

**You need:** JDK 17, Android SDK (compileSdk 36), **NDK 29.0.14033849**, CMake **3.31.6**. Gradle 9.0.0 and AGP 8.13.0 come from the wrapper.

```bash
git clone <this repository>
cd ZDoom
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/
```

- SDL2 **2.30.9** and OpenAL Soft **1.23.1** are downloaded automatically into `app/.deps` by the `fetchDeps` Gradle task (needs internet on the first build).
- **Offline?** Unpack `SDL2-2.30.9` and `openal-soft-1.23.1` into `app/.deps/` yourself and the download is skipped.
- Only `arm64-v8a` is built (`abiFilters` in `app/build.gradle`).
- The parser and scanner sources (`generated/`) and `zdoom.pk3` are **pre-generated**, so no host tools (re2c, lemon, zipdir) are required.

<details>
<summary><b>Project layout</b></summary>

```
app/
├── build.gradle                   # fetchDeps task, NDK/CMake config
└── src/main/
    ├── AndroidManifest.xml
    ├── assets/zdoom.pk3           # engine data
    ├── java/com/canavar/zdoom/
    │   ├── MainActivity.java      # launcher: IWAD/mod picker, args, demo-storage dialog
    │   ├── GameActivity.java      # SDLActivity host, immersive mode, multiplayer panel
    │   ├── TouchEditorActivity.java
    │   └── ControlsEditorView.java# drag-and-drop layout editor
    ├── res/                       # layouts, EN + RU strings, light/dark themes
    └── cpp/
        ├── CMakeLists.txt
        ├── sources.cmake
        ├── generated/             # pre-generated parsers / headers
        └── zdoom/                 # engine sources + bundled libs
            ├── src/               # ZDoom (posix/sdl = platform layer, i_touch.cpp = touch input)
            └── bzip2 · dumb · game-music-emu · gdtoa · jpeg-6b · lzma
```

</details>

<details>
<summary><b>Notes for contributors</b></summary>

- The game runs in its **own process** (`:game`) as `libmain.so`, started through SDL's `SDL_main`.
- ZDoom registers classes, actions, fields and properties through **linker sections**. `__autostart.cpp` must be the **first** and `zzautozend.cpp` the **last** object in the link, and `--no-gc-sections` is required. Don't reorder them in `CMakeLists.txt`.
- Android-specific code in the engine is wrapped in `#ifdef __ANDROID__` (touch input, demo paths, config saving, net overlay, default video mode).
- The frame buffer is 8-bit, uploaded to an SDL streaming texture; the touch overlay is drawn on top with the SDL renderer.

</details>

## Credits & licenses

- **[ZDoom](https://zdoom.org/)** by Marisa "Randi" Heit and the ZDoom team, based on the Doom source code by **id Software**.
- **SDL2** (zlib license), **OpenAL Soft** (LGPL).
- Bundled libraries: Independent JPEG Group libjpeg, bzip2, LZMA SDK, gdtoa, DUMB, Game Music Emu, OPL emulators (MAME / Nuked), SFMT, RapidJSON.
- Parts of the renderer use code from the **BUILD engine** by Ken Silverman.

The engine is distributed under several licenses (mostly BSD-like, plus the **Doom Source Code License** and the BUILD license). Full texts are in [`app/src/main/cpp/zdoom/docs/licenses/`](app/src/main/cpp/zdoom/docs/licenses/).

> **Game data is not included and not distributed.** Doom, Heretic, Hexen, Strife and related names belong to their respective owners. Use your own legally obtained game files, or the free [Freedoom](https://freedoom.github.io/).
