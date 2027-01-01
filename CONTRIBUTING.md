# Contributing to Modemade Reader

Clone with `--recurse-submodules`, or run `git submodule update --init`. You need JDK 21, the Android SDK 37.2 and a phone with Android 13 or newer to try the app.

| Variant | Application ID | Signing |
| --- | --- | --- |
| materialDebug | com.gregmking.modemade.reader.material.debug | Android debug key |
| nothingDebug | com.gregmking.modemade.reader.nothing.debug | Android debug key |
| oneuiDebug | com.gregmking.modemade.reader.oneui.debug | Android debug key |
| materialRelease, nothingRelease, oneuiRelease | com.gregmking.modemade.reader | signed for each release |

## Changes

The checks, and what must stay as it is, are in [AGENTS.md](AGENTS.md). CI runs the same ones on debug builds.

Work on a branch and open a pull request to `main`. Never commit keys or signing files. Releases need the owner's decision.

Startup profiles are recorded by the Baseline profile workflow and committed under `app/src/<skin>Release/generated`. Release builds are made only for a release, by the Release check workflow, which signs and publishes nothing.
