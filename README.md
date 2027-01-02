# Modemade Reader

**Follow the sites you read, and save articles for later.**

Modemade Reader lists what is new on the sites you choose and keeps articles to read offline. It is free and open source, and there is nothing between you and the sites.

[![Latest release](https://img.shields.io/github/v/release/gregmking/modemade-reader?style=flat-square&label=release&color=3DDC84)](https://github.com/gregmking/modemade-reader/releases/latest) [![Android 13+](https://img.shields.io/badge/Android-13%2B-3DDC84?style=flat-square)](#get-the-app) [![MIT license](https://img.shields.io/badge/license-MIT-222222?style=flat-square)](LICENSE) [![Build status](https://github.com/gregmking/modemade-reader/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/gregmking/modemade-reader/actions/workflows/ci.yml)

## Three looks

Every release comes in three versions with the same features. One follows Google's Material 3 Expressive design for Pixel phones, one is made for Nothing phones, and one follows Samsung's One UI. Each of them runs on any phone with Android 13 or newer.

### Pixel

<img src="docs/readme/pixel-new.png" width="240" alt="New articles in the Pixel look"> <img src="docs/readme/pixel-article.png" width="240" alt="An article in the Pixel look"> <img src="docs/readme/pixel-saved.png" width="240" alt="Saved articles in the Pixel look">

### Nothing

<img src="docs/readme/nothing-new.png" width="240" alt="New articles in the Nothing look"> <img src="docs/readme/nothing-article.png" width="240" alt="An article in the Nothing look"> <img src="docs/readme/nothing-saved.png" width="240" alt="Saved articles in the Nothing look">

### One UI

<img src="docs/readme/oneui-site.png" width="240" alt="A site and its articles in the One UI look"> <img src="docs/readme/oneui-article.png" width="240" alt="An article in the One UI look"> <img src="docs/readme/oneui-listening.png" width="240" alt="Listening to an article in the One UI look">

*The articles shown are examples.*

## Features

- Follow a site from any address on it, or import a list of sites as OPML
- Save a page from any app and read it offline, with your place kept
- Listen to an article with your phone's voice, also with the screen off
- Choose the font, size, spacing and page color
- Search your whole library, including the text of articles
- Get notifications for the sites you choose
- Four home screen widgets, and an article beside its list on wide screens
- Library backups to a file, and as part of Android's own backup

## Get the app

1. Open the [latest release](https://github.com/gregmking/modemade-reader/releases/latest).
2. Download the file ending in `Pixel.apk`, `Nothing.apk` or `OneUI.apk`.
3. Open it on your phone and allow the install if Android asks.

Modemade Reader needs Android 13 or newer.

You can switch looks at any time by installing another file over the one you have. Your library and settings stay.

## Privacy

There are no accounts, ads or analytics. Reader connects only to the sites you follow or add, and to where they keep their pictures. What you read and save stays on your phone, apart from backups. See the [privacy notes](PRIVACY.md).

## Build it yourself

```sh
git clone --recurse-submodules https://github.com/gregmking/modemade-reader.git
cd modemade-reader
./gradlew :app:installMaterialDebug :app:installNothingDebug :app:installOneuiDebug
```

This needs JDK 21 and Android SDK 37.2. `material` is the Pixel look. The [contributing guide](CONTRIBUTING.md) covers setup, tests and pull requests.

## More from Modemade

[Music](https://github.com/gregmking/modemade-music) · [Podcasts](https://github.com/gregmking/modemade-podcasts) · [Voice](https://github.com/gregmking/modemade-voice) · [Search](https://github.com/gregmking/modemade-search) · [Shared design system](https://github.com/gregmking/modemade-ui)

[MIT license](LICENSE) · [Third-party notices](NOTICE.md) · [Security](SECURITY.md) · Not affiliated with Google, Nothing or Samsung.
