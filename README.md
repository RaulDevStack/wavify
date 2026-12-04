<p align="center">
  <img src="docs/icon.svg" width="120" alt="Wavify icon" />
</p>

<h1 align="center">Wavify</h1>

<p align="center">
  <b>Your music, on your phone. No accounts, no ads, no connection needed.</b><br/>
  An Android music player that downloads songs and playlists from other platforms
  and keeps them on your device, so you can listen whenever you want.
</p>

<p align="center">
  <a href="https://github.com/RaulDevStack/wavify/releases/latest"><b>⬇ Download the latest version (.apk)</b></a>
</p>

---

## What is Wavify?

Wavify is a music player for Android designed to be used with one hand: fast, minimal and with fluid animations. Paste or share a link to a song or a playlist, Wavify downloads it to your phone, and from then on it always plays, online or offline.

Its signature is the **real waveform of every song**, which works as the progress bar. You can see the bass, the quiet parts and the drops before they arrive, and tap or drag on the waveform to jump anywhere.

## Features

### Download
- **Songs and whole playlists from other platforms.** Share the link with Wavify from any app, paste it in the *Download* tab, or copy it and open Wavify: it will offer to download it.
- **Playlists your way.** When downloading a playlist you choose which songs you want and where to save them: in a new playlist with its original name, in one you already have, or loose in your library. The original order is kept.
- **No duplicates.** If you already have a song (even from a different link), it isn't downloaded twice.
- **Downloads that don't give up.** Automatic retries when the network drops, a download engine that updates itself when needed, and downloads keep going in the background even if you close the app.
- **Protected content.** If a song is protected and can't be downloaded, Wavify automatically looks for the same song on an available public source.
- **Wi-Fi only** (optional): on mobile data, downloads wait in the queue.

### Search and listen online
- Search for songs or playlists from inside the app and **play them instantly without downloading**.
- Like it? One tap and it's saved on your phone.
- The first results and the next song in the queue are prepared in advance so they start right away.

### Player
- **The waveform as the progress bar**, moving smoothly on every frame.
- **Swipe the cover** to change song, or **drag down** to close the player.
- Shuffle, repeat (all or one), play next and add to queue.
- Keeps playing with the screen off, with controls in the notification, on the lock screen, on headphones and over Bluetooth. Pauses when you unplug your headphones or a call comes in.
- Skip silence (optional).

### Library
- **Songs:** everything you have, with search and shuffle.
- **Playlists:** create, rename and play your playlists, each with its own mosaic cover.
- Long-press a song to add it to a playlist, play it next or delete it.

### Stats
Your listening stats, **always up to date**, by week, month, year or all time:
- Time listened and comparison with the previous period.
- A chart by day or month, with your best day.
- Your song of the week, your most played songs and your favourite artists.
- Fun facts: listening streak, new songs discovered, your favourite time of day and more.

A song you listened to online and then downloaded counts as one song, with all its plays added up.

### Your music survives the app
- Everything (songs, covers, playlists and stats) is stored in a regular folder on your phone, **Music/wavify** by default.
- If you uninstall Wavify, nothing is lost: reinstall it, choose the same folder and it remembers everything.
- You can move your music to another folder at any time from *Settings → Wavify folder*.
- Updating from an older version moves your music there automatically.

### Language
- Available in **English** and **Spanish**.
- By default Wavify follows your phone's language (Spanish if your phone is in Spanish, English otherwise). You can change it in *Settings → Language*.

### Privacy
- **No accounts, no ads and no tracking.**
- Your music, playlists and listening history never leave your phone.

## Installation

1. Download **`Wavify-1.1.0-arm64-v8a.apk`** from the [latest release](https://github.com/RaulDevStack/wavify/releases/latest).
2. Open it on your phone. If Android asks, allow *installing unknown apps* for your browser or file manager.
3. Open Wavify, choose where to keep your music (Music/wavify is recommended) and grant the **All files access** permission. Wavify needs it to save your music in a regular folder that survives uninstalling the app.
4. Allow notifications: they show download progress and the music controls.

**Requirements:** Android 8.0 or later. The `arm64-v8a` APK works on almost every modern phone; `x86_64` is for emulators on a PC.

> **Why is it around 70 MB?** Wavify ships with its own download and audio conversion engine, so it doesn't depend on external services or any account.

## FAQ

**Why isn't it on Google Play?**
Google Play doesn't allow apps of this kind. Wavify is installed directly from its APK.

**Where is my music stored?**
In the folder you chose the first time (Music/wavify by default). Songs are in `music/`, covers in `covers/`, and your library, playlists and history in small files next to them.

**I reinstalled Wavify. How do I get my music back?**
When the app asks where to keep your music, choose the same folder as before. Wavify will find your library and restore it.

**A download failed. What can I do?**
Tap the retry button in the *Download* tab. If the source platform changed something, Wavify updates its engine and tries again. You can also force it in *Settings → Update the downloader*.

## Building from source

Wavify is built with **Kotlin** and **Jetpack Compose**, with **Media3/ExoPlayer** for playback.

```powershell
git clone https://github.com/RaulDevStack/wavify.git
cd wavify
.\gradlew.bat assembleDebug     # APKs in app\build\outputs\apk\debug\
```

You need JDK 17 or 21 and the Android SDK (with its path in `local.properties`). To build a signed release, create a `keystore.properties` file (it's never committed) with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`; without it, the release build is signed with the debug key.

<details>
<summary>Project structure</summary>

```
app/src/main/java/app/wavify/
  WavifyApp.kt            Startup: library, history, downloads, search, player and work folder
  Lang.kt                 Interface language (English / Spanish)
  data/                   Songs, playlists, settings, work folder, waveform, history and stats
  download/               Download queue, playlists, online search and background service
  playback/               Playback service, UI connection and online playback
  ui/                     Screens (Home, Library, Search, Download, Stats, Settings, welcome…),
                          player, gestures, animations and theme
```
</details>

## Legal notice

Wavify is a tool for **personal use**. It only downloads what each user chooses, from publicly accessible sources, to the user's own device.

- **It does not circumvent any copy protection (DRM).** Protected content is left untouched: a publicly available version is searched for instead.
- **It does not host or distribute music.** This repository contains no audio or copyrighted material.
- Respect copyright and the terms of use of each platform. You are responsible for how you use the app.
- Wavify is not affiliated with, sponsored by or endorsed by any music or video platform.

## License

Wavify is free software released under the **[GPL-3.0](LICENSE)** license. You can use, study and modify it; if you distribute a modified version, it must remain GPL-3.0 and its source code must be published.

Wavify includes [youtubedl-android](https://github.com/JunkFood02/youtubedl-android) (GPL-3.0), [yt-dlp](https://github.com/yt-dlp/yt-dlp) (Unlicense), FFmpeg, AndroidX Media3, Jetpack Compose and Coil (Apache 2.0).

© 2026 RaulDevStack
