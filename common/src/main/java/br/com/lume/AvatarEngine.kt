package br.com.lume

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.*
import android.webkit.*
import android.widget.FrameLayout

// One offline avatar mount for the current screen. No JS bridge, external
// scripts, network, file access or access to the device's stored credentials.
class AvatarEngine(private val host: MascotStage) {
    private val context = host as Context
    private var browser: WebView? = null
    private var loaded = false
    private var owner: Eyes? = null
    private var request = ""
    private var failed = false
    private var botMount = 0L
    private var shown = 0L
    private val rebuilds = ArrayDeque<Long>()
    // After a run of failures the mascot rests, and its picture stands in, before it tries again.
    private var restUntil = 0L
    private var rests = 0
    private var waiting: Eyes? = null
    // Chromium blocks WebGL for good on a page's host once that page has lost a context to a GPU
    // reset, which this device's low memory brings about. Each new WebView gets a host of its own.
    private var origin = 0
    private val wake = Runnable { waiting?.let { waiting = null; if (it.isAttachedToWindow) attach(it) } }
    private val main = Handler(Looper.getMainLooper())
    private val pauseDetached = Runnable { if (owner == null) browser?.onPause() }
    private val rebuildLater = Runnable { rebuild() }
    var ready = false
        private set

    @SuppressLint("SetJavaScriptEnabled")
    private fun create() = WebView(context).apply {
        setBackgroundColor(Color.TRANSPARENT)
        isFocusable = false
        isFocusableInTouchMode = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        isHorizontalScrollBarEnabled = false
        isVerticalScrollBarEnabled = false
        settings.apply {
            allowContentAccess = false
            allowFileAccess = false
            blockNetworkLoads = true
            javaScriptEnabled = true
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            override fun onPageFinished(view: WebView, url: String) {
                if (browser !== view) return
                loaded = true
                render()
            }
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (browser === view) main.post {
                    if (browser !== view) return@post
                    rebuildIn(0)
                }
                return true
            }
        }
        val doc = context.assets.open("avatar.html").bufferedReader().use { it.readText() }
        loadDataWithBaseURL(if (origin == 0) "https://avatar.invalid/" else "https://avatar-$origin.invalid/",doc,"text/html","UTF-8",null)
    }
    fun useStill() { failed = true }
    fun attach(view: Eyes) {
        if (failed) return
        if (SystemClock.elapsedRealtime() < restUntil) { waiting = view; return }
        main.removeCallbacks(pauseDetached)
        val web = browser ?: runCatching { create() }
            .getOrElse { failed = true; return }.also { browser = it }
        (web.parent as? ViewGroup)?.removeView(web)
        owner = view
        botMount++
        ready = false
        // The picture under the WebView shows until the WebView has drawn in its new place.
        view.liveBot = false
        request = ""
        web.alpha = 0f
        view.addView(web,FrameLayout.LayoutParams(-1,-1))
        web.onResume()
        view.updateBot()
    }
    fun update(view: Eyes, args: String) {
        if (view !== owner || request == args) return
        request = args
        render()
    }
    private fun render() {
        val view = owner ?: return
        val web = browser ?: return
        if (!loaded || request.isEmpty()) return
        web.evaluateJavascript("window.showBot($request,$botMount)") { result ->
            if (view !== owner || web !== browser || result != "6" || ready) return@evaluateJavascript
            reveal(view, web)
        }
    }
    /** Shows the WebView, and lets the picture under it go once the WebView has drawn. */
    private fun reveal(view: Eyes, web: WebView) {
        web.alpha = 1f
        val id = ++shown
        val live = Runnable {
            if (id != shown || view !== owner || web !== browser) return@Runnable
            shown++
            ready = true
            rests = 0
            view.liveBot = true
            view.invalidate()
        }
        web.postVisualStateCallback(id, object : WebView.VisualStateCallback() {
            override fun onComplete(requestId: Long) { main.post(live) }
        })
        main.postDelayed(live, 900)
    }
    /** One rebuild, however many reasons ask for it. */
    private fun rebuildIn(delay: Long) {
        main.removeCallbacks(rebuildLater)
        main.postDelayed(rebuildLater, delay)
    }
    private fun rebuild() {
        val view = owner
        close()
        val now = SystemClock.elapsedRealtime()
        while (rebuilds.isNotEmpty() && now - rebuilds.first() > 600_000) rebuilds.removeFirst()
        // A page that keeps failing gets the picture for a while, longer each time, then tries again.
        if (rebuilds.size >= 3) {
            rebuilds.clear()
            val rest = minOf(180_000L shl minOf(rests, 4), 1_800_000L)
            rests++
            restUntil = now + rest
            waiting = view
            main.postDelayed(wake, rest)
            view?.invalidate()
            return
        }
        rebuilds.addLast(now)
        origin++
        if (view != null && view.isAttachedToWindow) attach(view)
    }

    /** From -1 to 1 each way. */
    fun turn(x: Float, y: Float, release: Boolean) {
        if (ready) browser?.evaluateJavascript("window.turnBot($x,$y,$release)",null)
    }
    fun gesture(view: Eyes, score: String) {
        if (ready && view === owner) browser?.evaluateJavascript("window.actBot($score)", null)
    }
    fun detach(view: Eyes) {
        if (waiting === view) waiting = null
        if (view !== owner) return
        owner = null
        ready = false
        shown++
        if (loaded) browser?.evaluateJavascript("window.stopBot()",null)
        browser?.onPause()
    }
    fun pause() {
        browser?.onPause()
    }
    fun resume() {
        if (owner == null) return
        browser?.onResume()
    }
    fun close() {
        main.removeCallbacks(wake)
        main.removeCallbacks(pauseDetached)
        main.removeCallbacks(rebuildLater)
        owner?.let { it.liveBot = false; it.invalidate() }
        owner = null
        ready = false
        loaded = false
        shown++
        val web = browser ?: return
        browser = null
        (web.parent as? ViewGroup)?.removeView(web)
        web.destroy()
    }
}
