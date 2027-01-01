# How Reader is put together

One activity, in Compose. `ReaderScreen` holds everything: the tabs, the pages over them and the search.

- **Where someone is** lives in `Navigation`: a tab, and a stack of `Place`s over it. It is saved with the screen, and knows nothing of Android. `AppPages` moves between pages in the skin's own way and shows the page behind under the back gesture.
- **Skins**: shared code builds everything from the `App…` components of modemade-ui. What a skin does in its own way is in `Platform.kt`, with the same functions in `app/src/material`, `app/src/nothing` and `app/src/oneui`.
- **Following**: `SiteFinder` finds a site's feed from any of its pages, and `FeedParser` reads RSS, RDF and Atom through `FeedXml` of modemade-ui, which sets the limits. `ReaderRepository` is the only one to change the library. It merges each answer inside one transaction with the articles as they are by then, so that what someone does during a check isn't undone.
- **Checks** run every four hours in `CheckWorker`, and when the app is opened after a while. On the first check of a site its latest 20 articles are new, and later at most 30 at once. The rest are kept as read, or they would seem new the next time.
- **The text of an article** comes from its feed if that has at least 400 words, and otherwise from its page. `WebViewExtractor` hands the HTML to a hidden browser view without network, where Readability finds the article and `assets/article/blocks.js` turns it into pieces. `pageIn` checks those, the library keeps them as JSON, and Compose draws them: no web page is ever shown. `ArticleLoader` decides what counts as only the start. `TextWorker` gets what is missing once there is a connection.
- **Saving** from other apps is `SaveActivity`, a sheet over the app that shared. An article is one row, whether it came from a site, was saved by its address, or both.
- **The place in an article** is the piece at the top of the screen and how far into it, kept a second after the last scroll and when the page closes. How much was read goes by the length of the pieces, so the same article gives the same number in any text size.
- **The library** is a Room database. An article that was saved outlives its site. Schemas are in `app/schemas`: every change after the first release needs a migration.
- **Settings** are in a DataStore, read through `ReaderSettings`. The launch screen waits for the theme, so the app never opens in the wrong one.
