# Modemade Reader

Follow the sites you read, and save articles for later. For Android 13 and newer, in three looks: Pixel, Nothing and Samsung One UI. No account, and nothing in between you and the sites.

It is being built, and there is no release yet. So far it follows sites, lists what is new on them, saves pages from any app to read offline, and reads articles aloud with the voice of the phone, also with the screen off. Search covers the whole library, including the text, and each site can notify about new articles. It finds the feed of a site from any address on it, and can import and export lists of sites (OPML). On a wide screen an article stands beside its list, and there are four widgets for the home screen. The library is part of Android's backup, and can be saved to a file and restored from one.

## Build

```sh
git clone --recurse-submodules https://github.com/gregmking/modemade-reader
cd modemade-reader
./gradlew :app:installMaterialDebug   # or Nothing, or Oneui
```

You need JDK 21 and the Android SDK 37.2. More in [CONTRIBUTING.md](CONTRIBUTING.md).

Reader is part of Modemade, with [Music](https://github.com/gregmking/modemade-music), [Podcasts](https://github.com/gregmking/modemade-podcasts), [Voice](https://github.com/gregmking/modemade-voice) and [Search](https://github.com/gregmking/modemade-search). They share their design in [modemade-ui](https://github.com/gregmking/modemade-ui). It isn't affiliated with Google, Nothing or Samsung.

[Privacy](PRIVACY.md) · [Notices](NOTICE.md) · [Security](SECURITY.md) · [MIT license](LICENSE)
