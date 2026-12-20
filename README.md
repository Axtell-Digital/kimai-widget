# Timesheet Widget for Kimai

An Android home-screen widget and small companion app for [Kimai](https://www.kimai.org/), the
open-source time tracker. It works with any Kimai 2 server that has API tokens, self-hosted or
cloud.

*Not an official Kimai app and not affiliated with the Kimai project.*

## What it does

**Widget** (resizable: small, wide, medium and large; light and dark)

- the running timer, ticking live, with a stop button
- this week's total and hours per project as bars
- one-tap start on a recent project and activity, or a picker for any project and activity
- refreshes every 30 minutes (only with a network) and right after a start or stop; tap the
  footer to refresh by hand

**App**

- start and stop, this week per project, recent entries
- settings: server address, API token, test connection, first day of the week
- offline it shows the last data and says how old it is; an expired token, a server error or a
  wrong address each get a plain message

## Install

The app is distributed through [F-Droid](https://f-droid.org/), which builds it from this
source and signs it with F-Droid's own key. GitHub releases carry source only, never an APK, so
only one signed build of the app exists. Until the F-Droid listing is live, build it yourself
(see [Building](#building)).

## Setup

1. In Kimai, open your profile (top right) > **API access** and create a token.
2. Open the app, enter your Kimai address (for example `https://kimai.example.com`), paste the
   token, tap **Test connection**, then **Save**.
3. Long-press the home screen > Widgets > "Timesheet for Kimai", and resize it as you like.

"This week" uses your Kimai user's timezone, as the Kimai website does, and the first day of
the week set in the app.

## Privacy

- The app talks only to the Kimai server you enter. No analytics, no crash reporting, no ads,
  no Google Play Services, no proprietary libraries.
- Your API token stays on the phone. It is encrypted with AES-256-GCM under a key that is
  generated inside the Android Keystore and cannot be exported. App backups are turned off.

## Building

The build runs in a pinned Docker image (JDK 17, Android SDK platform 35, build-tools 35.0.0,
Gradle 8.11.1 checked by SHA-256). Every dependency version is exact (see
`gradle/libs.versions.toml`).

```sh
docker build -t kimai-widget-build:1 docker/
docker/build.sh test assembleRelease
```

Without Docker you need JDK 17 and an Android SDK with platform 35 and build-tools 35.0.0:

```sh
./gradlew test assembleRelease
```

The release APK is at `app/build/outputs/apk/release/`. It is unsigned unless these
environment variables are set: `KW_KEYSTORE_FILE`, `KW_KEYSTORE_PASSWORD`, `KW_KEY_ALIAS`,
`KW_KEY_PASSWORD`. Signing never reads a file in the repository.

### Reproducible builds

- Same inputs, same APK: build from a tagged commit with the Docker image above, which pins
  the JDK image by digest and the SDK and Gradle by checksum. `docker/build.sh` sets
  `SOURCE_DATE_EPOCH` to the commit time.
- No dependency-metadata blob is added to the APK (`dependenciesInfo` is off), as F-Droid asks.
- To check: build the same tag twice in clean checkouts and compare the unsigned APKs with
  `sha256sum`, or compare a signed release against an unsigned build with `apksigcopier compare`.

### Tests

`./gradlew test` runs unit tests for date and week maths, parsing of real Kimai 2.75 API
responses, the widget data model, the HTTP client (auth, errors, offline), and screenshot
tests that render the real widget at every size into `app/screenshots/` (sample data only).

## Kimai API used

`GET /api/users/me`, `GET /api/version`, `GET /api/timesheets/active`,
`GET /api/timesheets/recent`, `GET /api/timesheets?full=true&begin=&end=`,
`GET /api/projects`, `GET /api/activities?project=`, `POST /api/timesheets`,
`PATCH /api/timesheets/{id}/stop`, all with `Authorization: Bearer <token>`.

## Contributing

Enable the pre-commit hook once per clone. It runs gitleaks and checks for private data:

```sh
git config core.hooksPath .githooks
```

## Licence

Apache License 2.0, see `LICENSE`. Copyright 2026 Axtell Digital LLC.
