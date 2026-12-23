# Contributing to ShadeTube for Android

To improve a translation or add a language, see the [translation guide](docs/TRANSLATING.md).

## Report a bug

Search [existing issues](https://github.com/feguino/ShadeTubeAndroid/issues) first.
Include the app version, Android version, device model, steps to reproduce the issue,
and what you expected and observed. For playback problems, mention whether you
were streaming or playing a download. Remove tokens, cookies and personal information
from logs and screenshots.

## Set up a development build

Fork the repository, clone your fork and create a branch from `main`. Open the
project in Android Studio and install Android SDK Platform 37. Use the included
Gradle wrapper. The [daemon configuration](gradle/gradle-daemon-jvm.properties)
requests JDK 25, and the app targets Java 17.

Run these commands from the repository root in PowerShell.

```powershell
.\dev.ps1 install
.\dev.ps1 build
.\dev.ps1 test
```

The first command downloads dependencies. The second creates
`app/build/outputs/apk/debug/app-debug.apk`. The third runs the unit tests.
Run `.\dev.ps1` to see all commands.

On macOS or Linux, use the wrapper directly.

```sh
bash gradlew :app:downloadDependencies :app:assembleDebug :app:testDebugUnitTest
```

## Prepare a pull request

- Keep each change focused. The [architecture guide](docs/ARCHITECTURE.md) and
  [UI guide](docs/UI.md) describe how the app is organized.
- Add a regression test when fixing a bug. Run `.\dev.ps1 test` and
  `.\dev.ps1 lint` before submitting.
- For changes involving playback, downloads or the UI, try the affected flow
  on an Android 9 or newer device or emulator. Use `.\dev.ps1 deploy` to install
  the debug build and `.\dev.ps1 test-device` to run instrumented tests.
- Add a short entry under [Unreleased](CHANGELOG.md#unreleased) for user-visible changes.
- Keep signing keys, passwords and local SDK settings out of commits.

Open a pull request against `main`. Explain the problem, summarize the change,
and list what you tested. Include screenshots for visual changes. The
[Checks workflow](.github/workflows/checks.yml) runs unit tests and uploads
the HTML report as the `unit-tests` artifact.
