package org.bookduet.screen.reader.page

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.net.Uri
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.textclassifier.TextClassifier
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import org.bookduet.file.BookFiles

/** The real page. */
val WebPages = Pages(::WebPage)

/** The oldest web view the engine works on. */
private const val OldestWebView = 120

/** Kept while nobody listens; then the oldest go, so that a page can't fill the memory. */
private const val Unheard = 256

private class WebPage(context: Context, fonts: OwnFonts) : Page {
    private val server = PageServer(context.assets, fonts)
    private val heard = Channel<FromPage>(Unheard, BufferOverflow.DROP_OLDEST)
    private var closed = false
    private val web = BookView(context)

    override val view: View get() = web
    override val says: Flow<FromPage> = heard.receiveAsFlow()

    init {
        web.shutIn()
        web.webViewClient = Client()
        if (isTooOld(context) || !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            heard.trySend(FromPage.Failed("unsupported_engine"))
        } else {
            WebViewCompat.addWebMessageListener(web, "lirelleHost", setOf(PageOrigin)) { _, message, from, main, _ ->
                hear(message, from, main)
            }
            web.loadUrl(PageAddress)
        }
    }

    /** The chapters of the book are frames of the same origin: only the page around them is listened to. */
    private fun hear(message: WebMessageCompat, from: Uri, main: Boolean) {
        if (!main || !isOurs(from) || message.type != WebMessageCompat.TYPE_STRING) return
        message.data?.let(::fromPage)?.let(heard::trySend)
    }

    override fun tell(message: ToPage) {
        if (!closed) web.evaluateJavascript(scriptOf(message), null)
    }

    override fun serve(book: BookFiles) = server.serve(book)

    override fun close() {
        if (closed) return
        closed = true
        server.stop()
        heard.close()
        (web.parent as? ViewGroup)?.removeView(web)
        web.destroy()
    }

    private inner class Client : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            server.answer(request.url, request.method)

        /** What a screen reader calls it. The page itself has the name of another app. */
        override fun onPageFinished(view: WebView, url: String) =
            view.evaluateJavascript("document.title='BookDuet'", null)

        /** The page never leaves; the one thing that opens in it is a chapter that the page itself has made. */
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
            request.isForMainFrame || !request.url.toString().startsWith("blob:$PageOrigin/")

        /** Android takes the page of an app in the background when it needs the memory. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail?): Boolean {
            heard.close(PageGone())
            return true
        }
    }

    private fun isTooOld(context: Context): Boolean {
        val version = WebViewCompat.getCurrentWebViewPackage(context)?.versionName
        return (version?.substringBefore('.')?.toIntOrNull() ?: 0) < OldestWebView
    }
}

/** Scripts of our page only, and no way out. */
@SuppressLint("SetJavaScriptEnabled")
private fun WebView.shutIn() {
    // With a height of its content's the page would have none to lay the book out in.
    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    settings.apply {
        javaScriptEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        blockNetworkLoads = true
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        domStorageEnabled = false
        setSupportMultipleWindows(false)
        javaScriptCanOpenWindowsAutomatically = false
        setGeolocationEnabled(false)
        mediaPlaybackRequiresUserGesture = true
        setSupportZoom(false)
        // The text has a size of its own, which the phone's must not multiply, and colours of its own.
        textZoom = NormalSize
        isAlgorithmicDarkeningAllowed = false
        disabledActionModeMenuItems =
            WebSettings.MENU_ITEM_SHARE or WebSettings.MENU_ITEM_WEB_SEARCH or WebSettings.MENU_ITEM_PROCESS_TEXT
    }
    // Selected words aren't handed to Android to guess about.
    setTextClassifier(TextClassifier.NO_OP)
    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    isVerticalScrollBarEnabled = false
    isHorizontalScrollBarEnabled = false
    overScrollMode = View.OVER_SCROLL_NEVER
}

private const val NormalSize = 100

/** Without Android's own bar over selected words: the app draws one. Refusing the bar would undo the selection. */
private class BookView(context: Context) : WebView(context) {
    override fun startActionMode(callback: ActionMode.Callback, type: Int): ActionMode? =
        super.startActionMode(if (type == ActionMode.TYPE_FLOATING) NoMenu(callback) else callback, type)
}

private class NoMenu(private val wrapped: ActionMode.Callback) : ActionMode.Callback2() {
    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
        wrapped.onCreateActionMode(mode, menu)
        menu.clear()
        return true
    }

    override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
        wrapped.onPrepareActionMode(mode, menu)
        menu.clear()
        return true
    }

    override fun onActionItemClicked(mode: ActionMode, item: MenuItem) = false

    override fun onDestroyActionMode(mode: ActionMode) = wrapped.onDestroyActionMode(mode)

    override fun onGetContentRect(mode: ActionMode, view: View, outRect: Rect) =
        (wrapped as? ActionMode.Callback2)?.onGetContentRect(mode, view, outRect)
            ?: super.onGetContentRect(mode, view, outRect)
}
