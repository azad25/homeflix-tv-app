<h1 align="center">HomeFlix TV</h1>

<p align="center">
  The Android TV and Google TV app for your HomeFlix server.<br>
  Browse with the remote, resume a show or cast from your phone.
</p>

<p align="center">
  <a href="https://github.com/azad25/homeflix-tv-app/releases/latest"><strong>Download&nbsp;APK</strong></a> ·
  <a href="#install">Install</a> ·
  <a href="#screenshots">Screenshots</a> ·
  <a href="screenshots/v5/tv-tour.gif">Tour</a> ·
  <a href="https://github.com/azad25/homeflix-wifi#quick-start">Server</a> ·
  <a href="#development">Development</a>
</p>

![HomeFlix TV home screen with a featured movie and the Continue Watching row](screenshots/v5/home.jpg)

HomeFlix TV plays movies, episodes and live channels from your [HomeFlix server](https://github.com/azad25/homeflix-wifi). Your TV and browser share the same library, watch progress, ratings and My List.

## Install

You need **Android TV or Google TV running Android 6.0 or newer** and a [HomeFlix server on `release/v5.5`](https://github.com/azad25/homeflix-wifi/tree/release/v5.5#quick-start).

1. **Download the APK** from the [latest release](https://github.com/azad25/homeflix-tv-app/releases/latest). Under **Assets**, choose the file ending in `.apk`.
2. **Install it on the TV.** Transfer the APK by USB or over your network and open it with a file manager. If Android prompts you, allow that file manager to install the app.
3. **Open HomeFlix TV** on the same network as your server. The app looks for the server and saves its address.

If your library doesn't appear, open **Settings → Find server automatically** or enter the server's LAN address under **Settings → Server address**. For example, use `192.168.1.20:8252` for a server at `192.168.1.20`. Port `3008` serves the web app.

<details>
<summary><strong>Install with ADB</strong></summary>

With the TV connected to ADB, replace the example filename with the APK you downloaded.

```bash
adb devices
adb install -r HomeFlix-TV.apk
```

</details>

## Screenshots

### Find a movie and resume it

Search with the on-screen keyboard or browse rows of recommendations. Open a title to resume, start over, add it to My List or rate it.

<p align="center">
  <a href="screenshots/v5/search.jpg"><img src="screenshots/v5/search.jpg" width="49%" alt="On-screen keyboard beside a grid of matching movies"></a>
  <a href="screenshots/v5/movie.jpg"><img src="screenshots/v5/movie.jpg" width="49%" alt="Movie page with Resume, Play from beginning and My List"></a>
  <br>
  <sub>Search &nbsp; · &nbsp; Movie details</sub>
</p>

### Watch live TV

Press **OK** to browse channels over the current broadcast. Press **Left** to compare channel groups and preview another station before switching.

<p align="center">
  <a href="screenshots/v5/live-tv-mini-guide.jpg"><img src="screenshots/v5/live-tv-mini-guide.jpg" width="49%" alt="Channel list over the programme currently playing"></a>
  <a href="screenshots/v5/live-tv-guide.jpg"><img src="screenshots/v5/live-tv-guide.jpg" width="49%" alt="Channel groups and stations beside a live preview"></a>
  <br>
  <sub>Mini guide &nbsp; · &nbsp; Full guide</sub>
</p>

<details>
<summary><strong>More screenshots</strong> · Coming Soon, notifications and channel info</summary>

<p align="center">
  <a href="screenshots/v5/coming-soon.jpg"><img src="screenshots/v5/coming-soon.jpg" width="49%" alt="Upcoming release date with Notify Me and trailer controls"></a>
  <a href="screenshots/v5/notifications.jpg"><img src="screenshots/v5/notifications.jpg" width="49%" alt="Notifications grouped by day with artwork for the selected title"></a>
  <br>
  <sub>Coming Soon &nbsp; · &nbsp; Notifications</sub>
</p>

![Live channel banner showing the station number, favourite status and clock](screenshots/v5/live-tv.jpg)

</details>

<sub>These screens were rendered from the app's Compose UI with fictional titles, channels and artwork.</sub>

## Remote controls

| On screen | Remote | Action |
| --- | --- | --- |
| Playback timeline | **Left** / **Right** | Seek backward or forward. Hold to scrub faster. |
| Playback timeline | **OK** | Pause or resume. |
| Playback timeline | **Down** | Open audio, subtitles, speed or the next episode. |
| Live TV | **Up** / **Down** | Change channels. |
| Live TV | **0–9**, then **OK** | Tune to a channel by number. |
| Live TV | **Back** | Close the guide or return to the previous channel. |

- **Watching a series?** When the server has timing data, [Skip Intro and Next Episode](https://github.com/azad25/homeflix-wifi/blob/release/v5.5/docs/SKIP_INTRO.md) appear during the opening and closing credits.
- **Already watching on your phone?** Choose **Cast** in the web player and select your TV. Playback continues at the same position, and the browser becomes a [remote control](https://github.com/azad25/homeflix-wifi/blob/release/v5.5/docs/TV_CAST_PROTOCOL.md).
- **Leaving the app idle?** Under **Settings → Screen saver**, choose the delay, mute previews or turn them off.

## Updates and troubleshooting

The app checks your server for updates at launch, periodically while running and when it returns to the foreground. When a new build is ready, confirm the installation on the TV. See [publishing TV updates](https://github.com/azad25/homeflix-wifi/blob/release/v5.5/docs/TV_APP_UPDATES.md) to distribute a release from your server.

| Problem | What to check |
| --- | --- |
| Server not found | [Discovery](https://github.com/azad25/homeflix-wifi/blob/release/v5.5/docs/LAN_DISCOVERY.md) uses UDP `8253`. If broadcasts are blocked, enter the host address and TCP port `8252` manually. |
| Library is empty | Open `http://<server-ip>:3008` in a browser and check **Settings → Scanner** on the server. |
| TV missing from Cast | Open the TV app and confirm both devices are connected to the same HomeFlix server. |
| APK won't update | Android requires a matching signing key. Use the same source for the original install and its updates. |

## Development

The app uses **Kotlin**, **Jetpack Compose** and **Media3 ExoPlayer**. You'll need JDK 17, Android SDK Platform 36 and Build Tools 36.0.0. Set `ANDROID_HOME` or set `sdk.dir` in `local.properties`.

```bash
git clone https://github.com/azad25/homeflix-tv-app.git
cd homeflix-tv-app
./gradlew testDebugUnitTest
```

### Build a local APK

Both build types use the [sideload signing configuration](app/build.gradle.kts). The release keystore is private. For a local build, point Gradle at your own keystore using `HOMEFLIX_KEYSTORE_FILE` (absolute path), `HOMEFLIX_KEYSTORE_PASSWORD`, `HOMEFLIX_KEY_ALIAS` and `HOMEFLIX_KEY_PASSWORD`.

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Use a test device or emulator for a build signed with a different key. You can set the server address on the TV without rebuilding.

<details>
<summary><strong>Code guide</strong></summary>

ViewModels expose state to Compose screens. Hilt supplies repositories that call the HomeFlix API through Retrofit and OkHttp.

| Area | Start here |
| --- | --- |
| Navigation and focus | [App shell](app/src/main/java/com/homeflix/tv/presentation/shell/) · [Shared UI](app/src/main/java/com/homeflix/tv/presentation/ui/) · [Screens](app/src/main/java/com/homeflix/tv/presentation/screens/) |
| Library and API | [Repositories](app/src/main/java/com/homeflix/tv/data/repository/) · [API definitions](app/src/main/java/com/homeflix/tv/data/remote/api/HomeFlixApiService.kt) |
| Playback | [Player and memory-aware buffering](app/src/main/java/com/homeflix/tv/presentation/screens/player/) · [Preview player](app/src/main/java/com/homeflix/tv/core/PreviewPlayer.kt) |
| Connectivity | [Server selection and fallback](app/src/main/java/com/homeflix/tv/util/ServerConfig.kt) · [LAN discovery](app/src/main/java/com/homeflix/tv/util/ServerDiscovery.kt) |
| TV integrations | [Live TV](app/src/main/java/com/homeflix/tv/livetv/) · [Casting](app/src/main/java/com/homeflix/tv/cast/) · [Screen saver](app/src/main/java/com/homeflix/tv/screensaver/) · [Launcher](app/src/main/java/com/homeflix/tv/launcher/) |

</details>

<details>
<summary><strong>Test with a server and regenerate screenshots</strong></summary>

To exercise the app against a test server, replace the example address with yours. The filter limits the run to [app smoke tests](app/src/test/java/com/homeflix/tv/e2e/AppSmokeTest.kt). The separate [updater test](app/src/test/java/com/homeflix/tv/e2e/UpdaterE2ETest.kt) can publish an APK to the server.

```bash
./gradlew testDebugUnitTest --tests '*AppSmokeTest' -Phomeflix.e2e.server=192.168.1.20:8252
```

Generate [README screenshots](app/src/test/java/com/homeflix/tv/screenshots/ReadmeScreenshots.kt) in a temporary build folder.

```bash
./gradlew testDebugUnitTest --tests '*ReadmeScreenshots' -Phomeflix.screenshots="$PWD/build/screenshots"
```

</details>

<details>
<summary><strong>Publish a release</strong></summary>

Increase `versionCode` and update `versionName` in [app/build.gradle.kts](app/build.gradle.kts). The [APK workflow](.github/workflows/tv-apk.yml) signs builds and publishes releases from `v5`. To serve one on your network, copy the signed APK into `backend/app-updates/tv/` on the server.

</details>

## Contributing

[Open an issue](https://github.com/azad25/homeflix-tv-app/issues/new) with the TV model, Android version, app and server versions, and the remote buttons that reproduce the problem. For a UI pull request, include a screenshot and describe how you tested focus and Back navigation.

---

<sub>© 2025 Homeflix Studios. All Rights Reserved.</sub>
