# Armada Mining for Android

The website as a native Android app (Kotlin and Jetpack Compose): the same screens, wording, rules and
calculations, the same database, and people sign in as themselves. Android 8 or newer.

## Build and install

Needs a JDK (17 or newer), Node, and the Android SDK (platform 37.2, build tools 37.0.0). `local.properties` says where the SDK is.

```bash
cd android
```
```bash
./gradlew :app:assembleRelease
```

The app is then in `app/build/outputs/apk/release/app-release.apk`, signed with this computer's test key. That is for trying it out.
With a phone connected by cable:

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

## Give it to other people

In a terminal window, because it asks for the password of the signing key:

```bash
./scripts/release.sh
```

This builds the app and signs it with Armada Mining's own key. The file for people's phones is then in `release`, named after
its version, such as `ArmadaMining-1.0.0.apk`.

- The first time, it makes the key: `~/Armada Mining signing key/armada-mining.p12`. The key stays out of the project, because the project is public.
- Keep a copy of the key in a second safe place, and the password apart from it. Without both, phones that have the app can't get updates.
- `signing-key.sha256` is the key's fingerprint. The script checks it every time, so that a wrong key can't be used by mistake.
- For every new version, raise `versionCode` and `versionName` in `app/build.gradle.kts` first.
- Android doesn't install this version over the test version, or the other way round. Remove the app from the phone first. The records are in the database and stay there.

## Check it against the website

```bash
./gradlew :core:test
```

This runs the website's own calculations (cut out of `../src/App.jsx`) and the Android ones on the same figures
in six time zones, and compares the requests both send to the database. It fails when the two differ, so run it
after every change to the website's formulas. After a text changes on the website:

```bash
node scripts/generate-texts.mjs
```

## Where things are

| Folder | What |
| --- | --- |
| `core` | Calculations, texts, demo data, sign-in and database requests. No Android in it, so it is tested on the computer. |
| `app` | The screens (`screens`), their building blocks (`ui`), and what the app knows (`AppState`). |
| `scripts` | Run parts of the website's code for the tests, and copy its texts. |
| `mock-server` | A made-up database for testing sign-in, photos, Change History and Telegram. |

## Where it differs from the website

Everything else is meant to be the same, the website's oddities included.

- New Site and Clone also work in Demo Mode.
- Dates, lists, questions and the photo picker are Android's own. The Back button closes an open photo or question, otherwise it leaves the app.
- "Open in map" opens the phone's map app or browser.
- On a narrow phone, or with large text, headings and very long figures are shown smaller instead of cut off.
- Each tab opens at its top, and a long list of sites can be scrolled.
- After switching to another site it says "Loading inputs…" until that site's figures are there. The website briefly shows the previous site's.
- What it can show without signal (records read in the last hour, like the installed website) is kept apart for each person who signs in.
- If saving an edited sample fails, photos uploaded for it are removed again.
- Unsaved changes on the Inputs page stay when the app comes back to the front and nothing changed in the database.
- Leaving the Language page stops the automatic translation.

## Test without the live database

Demo Mode never contacts it. For everything that needs a sign-in there is a separate test version of the app, which only
knows the made-up database on this computer. Its accounts are in `mock-server/data.mjs`. It runs in the Android emulator:

```bash
node mock-server/server.mjs
```
```bash
./gradlew :app:installMockserver
```
