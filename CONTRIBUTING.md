# Contributing

Thanks for your interest in Encore. Issues and pull requests are welcome in English or Japanese.

## Getting started

1. Install the latest Android Studio. Gradle needs JDK 25 (Android Studio's bundled JBR works).
2. Clone this repository and open it in Android Studio.
3. Run `./gradlew :app:installDebug`, or run the `app` configuration on a device or emulator with Android 12 or later.
4. To try it with real data, download your Extended Streaming History from Spotify and import it in Settings > Listening history.

A Spotify API key is optional. Do not commit your Client ID or Client Secret.

## Guidelines

- **Keep data on the device**: Encore has no server. If you add a network destination or send new data, explain why in the pull request and update the Privacy section of the README.
- **Both languages**: user-facing text goes through `tr("日本語", "English")` in `i18n/Lang.kt`. Add both.
- **Database changes**: bump the Room version, add a migration, and commit the exported schema in `app/schemas/`.
- **Performance**: histories can have hundreds of thousands of plays. Keep heavy queries off the main thread and check them with a large history.
- **Comments**: only where the reason is not obvious from the code.

## Pull requests

- Keep each pull request to one change.
- Attach a screenshot or video for UI changes, ideally in both English and Japanese.
- Make sure `./gradlew :app:assembleDebug` succeeds without new warnings.
