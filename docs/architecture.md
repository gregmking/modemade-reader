# How Reader is put together

One activity, in Compose. `ReaderScreen` holds everything: the tabs, the pages over them and the search.

- **Where someone is** lives in `Navigation`: a tab, and a stack of `Place`s over it. It is saved with the screen, and knows nothing of Android. `AppPages` moves between pages in the skin's own way and shows the page behind under the back gesture.
- **Skins**: shared code builds everything from the `App…` components of modemade-ui. What a skin does in its own way is in `Platform.kt`, with the same functions in `app/src/material`, `app/src/nothing` and `app/src/oneui`.
- **Settings** are in a DataStore, read through `ReaderSettings`. The launch screen waits for the theme, so the app never opens in the wrong one.
