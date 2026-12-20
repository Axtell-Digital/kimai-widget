# Release checklist

Run through this before every push and every release tag. Anything that fails blocks the push.

## Before every push

1. **Hook is on** in this clone: `git config core.hooksPath` prints `.githooks`.
2. **Full private-data check**, with the private pattern list present:

   ```sh
   scripts/check-private.sh --all --require-private
   ```

   This runs gitleaks over the whole history and the working tree, the generic patterns
   (machine paths, IPv4 addresses, e-mail addresses, phone numbers, private keys, keystore and
   APK files, PNG metadata) and the private list kept outside the repo
   (`~/.config/kimai-widget/private-patterns.txt`, or `$KW_PRIVATE_PATTERNS`). It reports only
   file and line, never the matched text.
3. **gitleaks by hand** as a second opinion, if the script was changed:

   ```sh
   gitleaks git --redact --config .gitleaks.toml .
   gitleaks dir --redact --config .gitleaks.toml .
   ```

4. **Grep list**, case-insensitive, over history and tree. Each must return nothing, or only
   lines you have read and accept (the `dev.axtell.kimaiwidget` package and the public
   "Axtell.dev" brand are expected):

   ```sh
   revs=$(git rev-list --all)
   for p in '/srv/' '/home/' 'vault' 'secret' 'password\s*[:=]' 'token\s*[:=]\s*"' \
            'BEGIN .*PRIVATE' '\.axtell\.dev' 'axtell\.dev/' '@[a-z0-9.-]+\.[a-z]{2,}' \
            '([0-9]{1,3}\.){3}[0-9]{1,3}' ; do
     echo "== $p"; git grep -I -n -i -E -e "$p" $revs -- . ':!scripts/check-private.sh' | cut -d: -f1-3
   done
   ```

   Expected hits: `KW_KEYSTORE_PASSWORD`/`KW_KEY_PASSWORD` read through `System.getenv`,
   `example.com` / `example.invalid` addresses, `10.0.2.2` and `127.0.0.1` in tests.
5. **Commit identity**: `git log --all --format='%an <%ae> | %cn <%ce>' | sort -u` shows only
   the public project identity, never a personal name or address.
6. **Nothing new that is binary and unchecked**: for every added or changed PNG, open it and
   look. Screenshots must show only made-up projects, customers and entries, and no real
   server address. Regenerate them with `./gradlew test` (the screenshot test uses sample data).
7. **Default server stays empty**: `DEFAULT_SERVER_URL` in `app/build.gradle.kts` is `""`.
   Docs and hints use `kimai.example.com`.
8. **Ignored files really ignored**: `git status --ignored` shows `local.properties`, keystores,
   `build/` as ignored, and `git ls-files` lists no `*.jks`, `*.keystore`, `*.p12`, `*.apk`,
   `*.env` or `*.properties` other than `gradle.properties` and `gradle-wrapper.properties`.

## Before a release tag

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` (500 characters max).
3. Check `title.txt` (50 max), `short_description.txt` (80 max), `full_description.txt`
   (4000 max) still describe the app.
4. Dependencies: every new or bumped library is free software, from Google Maven or Maven
   Central, and pulls in nothing from `com.google.android.gms`, `com.google.firebase`,
   `com.google.android.play` or any analytics or crash-reporting SDK:

   ```sh
   ./gradlew :app:dependencies --configuration releaseRuntimeClasspath | grep -i -E 'gms|firebase|play|analytics|crashlytics|sentry|bugsnag'
   ```

   Then check the built APK for the same names:
   `unzip -l app/build/outputs/apk/release/*.apk | grep -i -E 'gms|firebase|play-services'`.
5. Tests and build pass in Docker: `docker/build.sh test assembleRelease`.
6. Reproducibility: build the tag twice from clean checkouts; the unsigned APKs match by
   `sha256sum`. If they differ, find the differing entry with `diffoscope` before tagging.
7. Signed builds: signing values come from the environment only. The keystore and its password
   never enter the repo, the CI, or an issue or log.
8. Run "Before every push" again, then tag (`git tag -a v<versionName>`) and push the tag.

## F-Droid notes

- Anti-features: none known. The app has no ads, tracking, non-free dependencies or non-free
  network services (Kimai is free software and the user picks the server).
- F-Droid builds from source with its own key unless the metadata asks for reproducible builds
  against our signed APK (`Binaries:` plus `AllowedAPKSigningKeys:` in the fdroiddata recipe).
- **Signing decision: F-Droid signs.** The recipe has no `Binaries:` or
  `AllowedAPKSigningKeys:`, so F-Droid builds and signs with its own key. GitHub releases carry
  source only: never attach a signed APK to a release, so only one signature for the app exists
  in the wild.
- Draft recipe for `fdroiddata/metadata/dev.axtell.kimaiwidget.yml` (check the tag's commit):

  ```yaml
  Categories:
    - Time
  License: Apache-2.0
  SourceCode: https://github.com/Axtell-Digital/kimai-widget
  IssueTracker: https://github.com/Axtell-Digital/kimai-widget/issues

  AutoName: Timesheet Widget for Kimai

  RepoType: git
  Repo: https://github.com/Axtell-Digital/kimai-widget.git

  Builds:
    - versionName: 0.1.0
      versionCode: 1
      commit: v0.1.0
      subdir: app
      sudo:
        - apt-get update
        - apt-get install -y openjdk-17-jdk-headless
        - update-alternatives --auto java
      gradle:
        - yes

  AutoUpdateMode: Version
  UpdateCheckMode: Tags
  CurrentVersion: 0.1.0
  CurrentVersionCode: 1
  ```
