# Encore

> [日本語](README.ja.md)

<p align="center">
  <img src="docs/images/hero.jpg" alt="Home, top songs, the share card, rankings and the history feed" width="880">
</p>

Encore is an Android app for looking back on your Spotify listening history. Load the Extended Streaming History you download from Spotify, and it turns every play into rankings, story-style recaps, a calendar and more. Everything stays on your device.

The screenshots use made-up demo data.

> Encore is not an official Spotify app. It is not affiliated with or endorsed by Spotify AB.

| Your top songs | Albums on repeat | Share card |
|:---:|:---:|:---:|
| <img src="docs/images/tracks.jpg" alt="Top songs slide in the yearly recap" width="260"> | <img src="docs/images/albums.jpg" alt="Top albums slide with a vinyl record" width="260"> | <img src="docs/images/share.jpg" alt="Summary card ready to share" width="260"> |

## Features

- **Recaps**: a story for each year and each month. Swipe up and down to move between slides, with a progress rail on the side. Backgrounds, colors, transitions and wording are shuffled every time you open one.
- **Artist card pack**: tear open a pack of your top 5 artists and flip the cards yourself. Each card's rarity (C, R, SR, UR) and frame depend on how much you listened.
- **Sharing**: share any slide, or pick a summary, highlights or persona card at the end, as an image.
- **Rankings**: tracks, artists, albums and podcasts by week, month, half year, year, all time or a custom range, with rank changes.
- **History**: an on-device AI (Gemini Nano where supported, templates elsewhere) turns your listening habits into cards you can pin and save.
- **Search and details**: first play, play counts, time of day, songs played together and more for every track, artist and album. Open them in Spotify with one tap.
- **Calendar and compare**: a heatmap of daily listening, and two periods side by side.
- **Backup and restore**: export everything to a ZIP and load it on another device. New history files are merged without duplicates.
- **English and Japanese**: follows the system language, or pick one per app in Android's settings.

| New discoveries | Your biggest day | Time of day | Milestones |
|:---:|:---:|:---:|:---:|
| <img src="docs/images/newartists.jpg" alt="Artists heard for the first time this year" width="200"> | <img src="docs/images/topday.jpg" alt="The day with the most listening" width="200"> | <img src="docs/images/daypart.jpg" alt="Listening by hour of day in the recap" width="200"> | <img src="docs/images/milestones.jpg" alt="Play milestones reached this year" width="200"> |

| Home | Rankings | History | Details |
|:---:|:---:|:---:|:---:|
| <img src="docs/images/home.jpg" alt="Home screen with recaps and On this day" width="200"> | <img src="docs/images/rankings.jpg" alt="Monthly track ranking" width="200"> | <img src="docs/images/history.jpg" alt="History feed of AI-written cards" width="200"> | <img src="docs/images/detail.jpg" alt="Track details with plays by month" width="200"> |

## Build and install

Encore is not distributed as an APK. Clone the repository and build it yourself.

Requirements: Android Studio (latest), JDK 25 for Gradle (Android Studio's bundled JBR works), and a phone with Android 12 (API 31) or later. Generating cards with Gemini Nano needs a supported device (such as Galaxy S24 or Pixel 9 and later); other devices use templates.

```bash
git clone https://github.com/Ryuto42/Encore.git
cd Encore
```

Connect your phone with USB debugging turned on, then run:

```bash
./gradlew :app:installRelease
```

Or open the folder in Android Studio and press Run. If Gradle cannot find the Android SDK, set `ANDROID_HOME` or add `sdk.dir` to `local.properties`.

The release build is optimized and signed with your local debug key. To pick up new changes later, run `git pull` and the same command again; your data is kept.

## Getting started

### 1. Download your history

1. Open Spotify's [privacy settings](https://www.spotify.com/account/privacy/).
2. Check "Extended streaming history" and request your data.
3. An email arrives within a few days to a few weeks. Download the ZIP file.

### 2. Load it into Encore

In Settings > Listening history, tap "Import from folder" or "Import from ZIP" and pick the ZIP or the extracted folder. When you download a newer history later, import it the same way; only plays that are not in the app yet are added.

### 3. Add a Spotify API key (optional)

Encore can use the Spotify Web API to fetch album art and artist photos. Everything else works without it. Each user creates their own key.

1. Create an app in the [Spotify for Developers dashboard](https://developer.spotify.com/dashboard).
2. Select "Web API". A Redirect URI is required but unused here, so something like `http://127.0.0.1:8888/callback` is fine.
3. Enter the Client ID and Client Secret in Encore's settings.

You do not sign in to your Spotify account. The Client Secret is encrypted with the Android Keystore.

The Spotify API is rate limited. While it is, images are filled in from these public sources:

| Images | Sources |
|---|---|
| Album art | Spotify oEmbed, iTunes Search API |
| Artist photos | Spotify embed pages and oEmbed, Deezer API |

Images are fetched automatically only on Wi-Fi. On mobile data, Encore asks every time.

## Privacy

- Your history, rankings and AI cards are stored only on your device. There is no Encore server and no analytics.
- The only data sent out is track IDs, artist names and track titles, to fetch images and metadata from Spotify, Apple (iTunes) and Deezer.
- AI cards are generated on the device. Your history is never sent to an external AI.
- The Client Secret and access tokens are excluded from both Android auto backup and the backup ZIP.

## Built with

Kotlin, Jetpack Compose, Room, WorkManager, DataStore, OkHttp, kotlinx.serialization, Coil, [Kyant Backdrop](https://github.com/Kyant0/AndroidLiquidGlass) (Liquid Glass) and the ML Kit GenAI Prompt API (Gemini Nano). See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Contributing

Issues and pull requests are welcome in English or Japanese. See [CONTRIBUTING.md](CONTRIBUTING.md), and report security issues as described in [SECURITY.md](SECURITY.md).

## License

[MIT](LICENSE) © 2026 Ryuto Kobayashi

Spotify is a trademark of Spotify AB.
