# Modemade Reader agent guide

Android app for the Modemade family. It follows sites by their feeds and saves articles to read later. There is no backend and no account.

## Ownership

- `app/src/main`: all behavior, shared by every skin. `app/src/material`, `app/src/nothing` and `app/src/oneui`: only what a skin supplies, in `SelectedSkin.kt` and `Platform.kt`. Never fork behavior per skin.
- `modemade-ui/` is a submodule pinned to a reviewed commit. Don't edit it here or follow a branch. Shared components are changed in their own repository.
- The Nothing and One UI builds stay free of Material 3 (`checkSkinIsolation` checks it).
- Never copy OEM assets, fonts or artwork.

Read [PRIVACY.md](PRIVACY.md) before changing data handling, and [docs/architecture.md](docs/architecture.md) for how the parts fit together.

## Build and verify

JDK 21 and the Android SDK from `modemade-ui/build-logic`; `gradlew.bat` on Windows.

```sh
./gradlew :app:lintMaterialDebug :app:lintNothingDebug :app:lintOneuiDebug
./gradlew :app:testMaterialDebugUnitTest :app:testNothingDebugUnitTest :app:testOneuiDebugUnitTest
./gradlew :app:assembleMaterialDebug :app:assembleNothingDebug :app:assembleOneuiDebug
./gradlew :app:checkSkinIsolation --no-configuration-cache
```

A new checkout needs `git submodule update --init` and an SDK path in `ANDROID_HOME`, since `local.properties` doesn't reach the included build. For visual changes, look at the renders in `app/build/screens/`. Say which checks were not run, above all those that need a phone.

## Preserve these invariants

- Reader contacts only the sites someone follows, saves from or opens. No analytics, and nothing about the reader in a request.
- Everything a site sends is untrusted: read it within limits, and open only web addresses from it.
- Never show a web page inside Reader, or run its scripts except in `WebViewExtractor.loaded`, which only a tap on Try again leads to.
- A check never undoes what someone did meanwhile, and never removes a saved article.
- Keep user-visible strings in resources. They don't explain what is plain to see.

## Changes

No signing, tags, releases or publishing without the owner's direction. Keep `local.properties`, keys and builds out of commits.
