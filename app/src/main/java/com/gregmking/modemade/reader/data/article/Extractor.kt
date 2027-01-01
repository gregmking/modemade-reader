package com.gregmking.modemade.reader.data.article

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import com.gregmking.modemade.reader.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayInputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/** Finds the article in a page. Each answer is null if that couldn't be done, and has no blocks if there is no article. */
interface Extractor {
    suspend fun page(html: String, url: String): Page?
    suspend fun feed(html: String, url: String): Page?
    /** The page at [url] after it has loaded like in a browser, for the ones that don't give their text otherwise. */
    suspend fun loaded(url: String): Page?
}

/**
 * Runs Mozilla's Readability and `blocks.js` in a browser view that nobody sees. The page is only text to it: scripts in
 * it don't run, and the view has no network. Only [loaded] opens a page for real, in a view of its own.
 */
@Singleton
class WebViewExtractor @Inject constructor(@ApplicationContext private val context: Context, @ApplicationScope private val scope: CoroutineScope) : Extractor {
    private val one = Mutex()
    private var open: Sandbox? = null
    private var close: Job? = null

    override suspend fun page(html: String, url: String) = ask("readHtml", html, url)
    override suspend fun feed(html: String, url: String) = ask("readFeed", html, url)

    override suspend fun loaded(url: String): Page? {
        val html = one.withLock { withContext(Dispatchers.Main) { withTimeoutOrNull(LOAD_MS) { browse(url) } } } ?: return null
        return page(html, url)
    }

    private suspend fun ask(call: String, html: String, url: String): Page? {
        val script = withContext(Dispatchers.Default) { "$call(${JsonPrimitive(html)}, ${JsonPrimitive(url)})" }
        val answer = one.withLock {
            withContext(Dispatchers.Main) {
                close?.cancel()
                try {
                    val answer = withTimeoutOrNull(ASK_MS) { (open ?: sandbox()?.also { open = it })?.ask(script) }
                    // One that hangs or died isn't asked again.
                    if (answer == null) drop()
                    answer
                } finally {
                    // Several often follow each other, and after that it would only take up memory.
                    close = scope.launch(Dispatchers.Main) { delay(KEEP_MS); one.withLock { drop() } }
                }
            }
        } ?: return null
        return withContext(Dispatchers.Default) { text(answer)?.let(::pageIn) }
    }

    private fun drop() { open?.view?.destroy(); open = null }

    /** What a script returned: a text, written as JSON. */
    private fun text(answer: String): String? = try { ArticleJson.parseToJsonElement(answer).jsonPrimitive.takeIf { it.isString }?.content } catch (_: IllegalArgumentException) { null }

    private suspend fun sandbox(): Sandbox? {
        val scripts = withContext(Dispatchers.IO) { listOf("readability.js", "blocks.js").map { name -> context.assets.open("article/$name").use { it.readBytes().decodeToString() } } }
        val view = view() ?: return null
        val made = Sandbox(view)
        try {
            view.settings.blockNetworkLoads = true
            view.webViewClient = object : Client(made) {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) = WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            }
            view.loadDataWithBaseURL(null, EMPTY_PAGE, "text/html", "utf-8", null)
            made.ready.await()
            scripts.forEach { if (made.ask("$it\n;1") == null) return null.also { view.destroy() } }
            return made
        } catch (e: Throwable) {
            view.destroy()
            throw e
        }
    }

    /** The whole of a page once its own scripts have built it. Nothing it leaves behind is kept. */
    private suspend fun browse(url: String): String? {
        val view = view() ?: return null
        val made = Sandbox(view)
        try {
            view.settings.run { domStorageEnabled = true; blockNetworkImage = true }
            CookieManager.getInstance().setAcceptThirdPartyCookies(view, false)
            view.webViewClient = object : Client(made) {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.url.scheme?.lowercase() !in setOf("http", "https")
            }
            // As wide as a phone, or pages that build themselves to fit would stay empty.
            view.layout(0, 0, 1080, 2400)
            view.loadUrl(url)
            made.ready.await()
            delay(SETTLE_MS)
            return made.ask("document.documentElement.outerHTML.length > $MOST_HTML ? null : document.documentElement.outerHTML")?.let(::text)
        } finally {
            withContext(NonCancellable) {
                view.stopLoading()
                view.destroy()
                CookieManager.getInstance().removeAllCookies(null)
                WebStorage.getInstance().deleteAllData()
            }
        }
    }

    /** Null on a phone whose browser component is missing or being updated. */
    @SuppressLint("SetJavaScriptEnabled") // For the scripts above, and for pages that someone asked to load.
    private fun view(): WebView? = try {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.allowContentAccess = false
            settings.allowFileAccess = false
            settings.setGeolocationEnabled(false)
        }
    } catch (_: RuntimeException) { null }

    private class Sandbox(val view: WebView) {
        val ready = CompletableDeferred<Unit>()
        private var waiting: CompletableDeferred<String?>? = null
        private var isGone = false

        suspend fun ask(script: String): String? {
            if (isGone) return null
            val answer = CompletableDeferred<String?>().also { waiting = it }
            view.evaluateJavascript(script) { answer.complete(it) }
            return answer.await()
        }
        fun gone() { isGone = true; waiting?.complete(null); ready.complete(Unit) }
    }

    private abstract class Client(private val sandbox: Sandbox) : WebViewClient() {
        override fun onPageFinished(view: WebView, url: String?) { sandbox.ready.complete(Unit) }
        /** A page that is too much for its process ends only that. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean { Handler(Looper.getMainLooper()).post(sandbox::gone); return true }
    }

    private companion object {
        const val EMPTY_PAGE = "<!doctype html><meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'\"><title></title>"
        const val ASK_MS = 20_000L
        const val LOAD_MS = 30_000L
        const val SETTLE_MS = 2_000L
        const val KEEP_MS = 30_000L
        const val MOST_HTML = 4_000_000
    }
}
