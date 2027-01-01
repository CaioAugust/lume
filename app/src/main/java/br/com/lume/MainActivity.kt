package br.com.lume

import android.net.Uri
import android.content.Intent
import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.media.*
import android.os.*
import android.text.*
import android.util.TypedValue
import android.view.*
import android.view.inputmethod.*
import android.widget.*

enum class Page { HOME, CHAT, MENU, APPS, LINK, MASCOTS, TRAIN, TOUR, VOICES, ALERT_SOUNDS, MIC, CLOCKS, AMBIENT, MUSIC, PLAYER, CLOCK, WEATHER, LISTS, CHECKLISTS, TIMERS, WATCH, EDIT, SETTINGS, STYLE, LISTEN, RING, NEWS, AGENTS, ROUTINES, SMART_HOME, SMART_HOME_EDITOR, SMART_HOME_PICK, SMART_HOME_ACCOUNT }

class MainActivity : Activity(), MascotStage {
    companion object {
        private var resumed = java.lang.ref.WeakReference<MainActivity>(null)
        val current get() = resumed.get()
        val visible get() = current != null
        private var created = java.lang.ref.WeakReference<MainActivity>(null)
        /** The Lume that exists, even behind another app: it holds the player. */
        val alive get() = created.get()?.takeIf { !it.isDestroyed }
    }
    lateinit var root: FrameLayout
    /** Over every screen and kept when it changes: short notices outside the home screen. */
    lateinit var above: FrameLayout
        private set
    /** The home screen with its pill, while it is the one showing. */
    var desk: Desk? = null
        private set
    lateinit var agenda: Agenda
    val prefs get() = agenda.prefs
    val vault get() = Vault(prefs)
    var page = Page.HOME
    private val playerDelegate = lazy { PlayerPanel(this) }
    val player by playerDelegate
    var song = ""
    var listeningForMusic = false
    var mascotStyle: MascotStyle? = null
    var kind = Kind.TASK
    var edit: Entry? = null
    var tuning = false
    var voice: Voice? = null
        set(value) { field = value; TalkOver.hold("microfone", value != null) }
    override val avatar = AvatarEngine(this)
    override val dimmed get() = page == Page.AMBIENT
    override val playful get() = page == Page.HOME || page == Page.STYLE
    override val holds get() = page == Page.STYLE
    override val idles get() = page == Page.HOME || page == Page.AMBIENT
    val link by lazy { PhoneLink(this) }
    val training = Training(this)
    val tour = Tour(this)
    private val micCheck = MicCheck(this)
    lateinit var speech: SpeechOutput
    var busy = false
        set(value) { field = value; TalkOver.hold("pensando", value) }
    var pendingQuestion: String? = null
    var pendingLocalRequest: Request? = null
    var checklistId: String? = null
    val reactions = Reactions()
    val mood get() = reactions.mood
    val cloudHistory = mutableListOf<Turn>()
    val lightSensor by lazy { LightSensor(this) }
    var consult: ((Vault, List<Turn>, String, Boolean) -> String)? = null
    val history = mutableListOf<Turn>()
    val briefings by lazy { BriefingPanel(this) }
    /** Lume Agents, the page [Page.AGENTS], and the screen its back button goes to. */
    val agentScreen by lazy { br.com.lume.agent.AgentScreen(this, agentHost()).also { agentsUsed = true } }
    private var agentsUsed = false
    var agentsReturn = Page.HOME
    /** The request Lume is hearing for its agents. */
    var dictation: Dictation? = null
    internal val routines by lazy { RoutinePanel(this) }
    internal val tuya by lazy { TuyaPanel(this) }
    var weather: Forecast? = null
    var weatherError = ""
    var requestedAt = 0L
    var weatherLoading = false
    var weatherVersion = 0
    var weatherScene = false
    var notice: Notice? = null
    var noticeUntil = 0L
    /** How long the open window stays after the last touch. */
    var noticeHold = 0L
    /** What the Lume understood of the request on screen, and of the one being answered. */
    var noticeHeard: String? = null
    var spokenRequest: String? = null
    var weatherAwaited = false
    var listenFrom = Page.HOME
    /** Listening inside Conversa: the conversation stays on screen while the next request is heard. */
    var chatListening = false
    // Conversa: automatic turns since the user last said "Lume" or touched the microphone,
    // misunderstandings in a row, and the last moment something was going on.
    var followUps = 0
    var confused = 0
    /** Tests shorten the wait of an idle Conversa. */
    var chatRest: (Int) -> Long = ::chatRest
    /** The open topic of Ajustes (null is its first page) and how far it was scrolled. */
    var settingsTopic: Topic? = null
    var settingsScroll = 0
    private var picked: ((Uri) -> Unit)? = null
    /** Where Aparência and the mascots go back to: the screen that opened them. */
    var styleReturn = Page.HOME
        private set
    var mascotsReturn = Page.STYLE
        private set
    /** Whether the always-on screen was opened by hand to see how it looks, which shows the day at any hour. */
    var ambientPreview = false
    internal var overlay: FrameLayout? = null
        private set
    val formOpen get() = overlay != null
    val alertPlayback by lazy { AlertPlayback(this) }
    var alertSoundKind = AlertSoundKind.ALARM
    var alarm: Entry? = null
        private set
    private val handler = Handler(Looper.getMainLooper())
    private val pulses = mutableListOf<() -> Unit>()
    private var lastTouch = SystemClock.elapsedRealtime()
    private var lastMascotActivity = lastTouch
    private var returnPage = Page.HOME
    override fun onUserInteraction() {
        super.onUserInteraction()
        lastTouch = SystemClock.elapsedRealtime()
        lastMascotActivity = lastTouch
        if (page == Page.HOME || page == Page.AMBIENT) showMascotSleep(false)
        if (notice != null) noticeUntil = maxOf(noticeUntil, lastTouch + noticeHold)
    }
    private var themeColor = 0
    private var lastMinute = -1L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setDecorFitsSystemWindows(false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val stage = Stage(this)
        setContentView(stage)
        root = stage.screen
        above = stage.above
        stage.setOnApplyWindowInsetsListener { _, insets ->
            holdBars(insets)
            if (!insets.isVisible(WindowInsets.Type.ime()) &&
                (insets.isVisible(WindowInsets.Type.navigationBars()) || insets.isVisible(WindowInsets.Type.statusBars()))) {
                handler.removeCallbacks(hideBars)
                handler.postDelayed(hideBars, 450)
            }
            insets
        }
        agenda = Agenda(this)
        if (prefs.contains("mood")) prefs.edit().remove("mood").apply()
        if (prefs.contains("avatarMaterial")) prefs.edit().remove("avatarMaterial").apply()
        if (StartupGuard.begin(this)) {
            wakeSuspended = true
            avatar.useStill()
            toast("Recuperação do Lume. Animação 3D e escuta automática pausadas nesta sessão.")
        }
        speech = SpeechOutput(this, reactions, ::toast)
        created = java.lang.ref.WeakReference(this)
        bars.quiet()
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, ::navigateBack)
        }
        // The first use: the call, the Companion, then Lume arrives and shows around. "welcome" is on until its end.
        val fresh = !prefs.getBoolean("trainingShown", false)
        if (fresh && !prefs.getBoolean("tourShown", false)) prefs.edit().putBoolean("welcome", true).apply()
        val onboard = (fresh || prefs.getBoolean("welcome", false)) && agenda.ringing() == null
        show(if (!onboard) Page.HOME else if (fresh) Page.TRAIN else Page.TOUR)
        if (!onboard) asked(intent)
        handler.postDelayed({ if (current === this) loadWeather() }, 3500)
        // The call is on by default, so the microphone is asked for at the start of the first use.
        val ask = mutableListOf<String>()
        if (onboard && !hasMic()) ask += Manifest.permission.RECORD_AUDIO
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            ask += Manifest.permission.POST_NOTIFICATIONS
        // In the first use, the place is asked for only when the tour ends.
        if (!onboard && shouldAskPlace()) { prefs.edit().putBoolean("placeAsked", true).apply(); ask += placePermissions }
        if (ask.isNotEmpty()) requestPermissions(ask.toTypedArray(), if (Manifest.permission.RECORD_AUDIO in ask) 8 else 9)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(android.content.Intent.CATEGORY_HOME) && page != Page.RING) {
            // The first use ends where it was going to, one part at a time.
            when { page == Page.TRAIN -> training.leave(); page == Page.TOUR || tour.linking -> tour.finish(); else -> show(Page.HOME) }
        } else if (page != Page.TRAIN && page != Page.TOUR && !tour.linking) asked(intent)
    }
    /** The notification of the agents at work opens their page. */
    private fun asked(intent: android.content.Intent) {
        if (!intent.getBooleanExtra(Door.OPEN, false)) return
        intent.removeExtra(Door.OPEN)
        openAgents(intent.getStringExtra(Door.JOB))
    }

    var wakeSuspended = false
    private var wakeGesture = false
    private val bars by lazy { SystemBars(window) }
    /** Between onResume and onPause only: insets still arrive after leaving, and must not lock another app's bars. */
    private var inFront = false
    private fun holdBars(insets: WindowInsets?) {
        if (inFront) bars.lock(insets?.isVisible(WindowInsets.Type.ime()) == true)
    }
    private val hideBars = Runnable {
        if (current === this && hasWindowFocus() && !formOpen) immersive()
    }

    // Catch the first touch anywhere in the window, including the margins on scaled displays.
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            wakeGesture = page == Page.AMBIENT
            if (wakeGesture) show(returnPage)
        }
        if (wakeGesture) {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                wakeGesture = false
                handler.removeCallbacks(hideBars)
                handler.postDelayed(hideBars, 250)
            }
            return true
        }
        return super.dispatchTouchEvent(event)
    }

    private fun immersive() {
        window.insetsController?.apply {
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsets.Type.systemBars())
        }
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            immersive()
            if (page == Page.AMBIENT) applyAmbientLight(true)
        }
    }
    override fun onResume() {
        super.onResume()
        inFront = true
        holdBars(root.rootWindowInsets)
        avatar.resume()
        resumed = java.lang.ref.WeakReference(this)
        lastTouch = SystemClock.elapsedRealtime()
        lastMascotActivity = lastTouch
        if (page == Page.AMBIENT) { updateMascotSleep(); applyAmbientLight(true) }
        if (wakeEnabled) enableWake()
        immersive()
        if (page in listOf(Page.HOME, Page.SETTINGS, Page.LISTS, Page.TIMERS, Page.WATCH, Page.MUSIC, Page.APPS) && !formOpen) show(page)
        link.resume()
        player.refresh()
        if (page == Page.PLAYER) player.resume()
        if (page == Page.AGENTS) agentScreen.show(false)
        if (page == Page.TRAIN) training.render()
        if (page == Page.MIC) show(Page.MIC)
        lastMinute = -1
        handler.post(pulse)
    }
    override fun onPause() {
        inFront = false
        bars.release()
        lightSensor.follow(false)
        if (page == Page.ALERT_SOUNDS) alertPlayback.stopPreview()
        if (current === this) resumed.clear()
        link.pause()
        if (page == Page.PLAYER) player.pause()
        if (agentsUsed) agentScreen.hide()
        handler.removeCallbacks(pulse)
        handler.removeCallbacks(hideBars)
        if (page == Page.LISTEN) show(Page.HOME)
        if (chatListening) {
            chatListening = false
            WakeService.instance?.cancel()
            show(Page.CHAT)
        }
        if (page == Page.TRAIN) training.cancel(false)
        if (page == Page.MIC) micCheck.close()
        speech.stop()
        avatar.pause()
        super.onPause()
    }
    override fun onDestroy() {
        if (page == Page.SMART_HOME_ACCOUNT) tuya.clearAccountCredentials()
        voice?.cancel()
        alertPlayback.release()
        reactions.clear()
        if (playerDelegate.isInitialized()) player.dispose()
        TalkOver.hold("pensando", false)
        training.cancel()
        speech.close()
        avatar.close()
        link.close()
        super.onDestroy()
    }

    fun live(refresh: () -> Unit) {
        pulses.add(refresh)
        refresh()
    }

    fun updateMascotSleep() {
        if (page != Page.HOME && page != Page.AMBIENT) return
        val time = now()
        val elapsed = SystemClock.elapsedRealtime()
        val active = busy || formOpen || notice != null || speech.active || alarm != null ||
            (playerDelegate.isInitialized() && player.playback?.playing == true) ||
            prefs.getLong("started", 0L) > 0L || agenda.entries().any {
                !it.done && (it.kind == Kind.TIMER && it.paused == 0L && it.due > time ||
                    it.kind in listOf(Kind.ALARM, Kind.REMINDER) && it.due - time in 1L..10_000L)
            }
        if (active) lastMascotActivity = elapsed
        showMascotSleep(shouldMascotSleep(page, ambientSeconds > 0, mascotSleepSeconds, elapsed - lastMascotActivity, active))
    }
    private val pulse = object : Runnable {
        override fun run() {
            val time = now()
            if (alarm == null) agenda.ringing()?.let { ring(it) }
            updateMascotSleep()
            if (micCheck.active || page == Page.CHAT && (busy || chatListening || speech.active || formOpen)) lastTouch = SystemClock.elapsedRealtime()
            // A result of the agents takes a while to read, and their work can be watched until it ends.
            if (page == Page.AGENTS && agentScreen.atWork) lastTouch = SystemClock.elapsedRealtime()
            val idle = SystemClock.elapsedRealtime() - lastTouch
            if (notice != null) {
                val clock = SystemClock.elapsedRealtime()
                if (speech.active || formOpen) noticeUntil = maxOf(noticeUntil, clock + 5000)
                else if (clock >= noticeUntil && page == Page.HOME) dismissNotice(alone = true)
            }
            if (page == Page.CHAT && idle >= chatRest(history.lastOrNull()?.message?.length ?: 0)) {
                pendingQuestion = null
                show(Page.HOME)
            }
            if (idle >= 5000 && page != Page.AMBIENT && ambientSeconds > 0 && notice == null &&
                idle >= (if (page == Page.AGENTS) maxOf(ambientSeconds, 120) else ambientSeconds) * 1000L && !busy && !formOpen && hasWindowFocus() &&
                page !in listOf(Page.CHAT, Page.RING, Page.LISTEN, Page.EDIT, Page.TRAIN, Page.TOUR, Page.LINK, Page.SMART_HOME_ACCOUNT) && !speech.active) {
                show(Page.AMBIENT)
            }
            if (lastMinute != time / 60000L || page == Page.WATCH || page == Page.TIMERS) {
                lastMinute = time / 60000L
                pulses.toList().forEach { it() }
            }
            handler.postDelayed(this, if (page == Page.WATCH && prefs.getLong("started", 0) > 0) 90 else 1000 - time % 1000)
        }
    }

    fun show(next: Page) {
        if (!SMART_HOME_ENABLED && next in setOf(Page.SMART_HOME, Page.SMART_HOME_EDITOR, Page.SMART_HOME_PICK, Page.SMART_HOME_ACCOUNT)) return
        if (alarm != null && next != Page.RING) return
        lastTouch = SystemClock.elapsedRealtime()
        if (next != Page.AMBIENT) lastMascotActivity = lastTouch
        // By day it keeps the clock company for a while before falling asleep.
        else if (page != Page.AMBIENT && !ambientNight) lastMascotActivity = SystemClock.elapsedRealtime()
        val previous = page
        if (next !in setOf(Page.CHAT, Page.LISTEN) && next != previous) pendingLocalRequest = null
        if (next == Page.WEATHER && previous != next) { weatherScene = true; weatherTab = 0 }
        if (next == Page.HOME) appsReturn = Page.HOME
        // Not when it only returns there from the clock or from the mascots.
        if (next == Page.STYLE && page in listOf(Page.HOME, Page.MENU, Page.SETTINGS, Page.CHAT)) styleReturn = if (page == Page.CHAT) Page.HOME else page
        if (next == Page.MASCOTS && page in listOf(Page.STYLE, Page.SETTINGS)) mascotsReturn = page
        if (next == Page.AMBIENT && page != Page.AMBIENT) returnPage = page
        if (page == Page.AMBIENT && next != Page.AMBIENT) {
            ambientPreview = false
            applyAmbientLight(false)
        }
        if (page == Page.PLAYER) player.pause()
        if (page == Page.AGENTS && next != Page.AGENTS) agentScreen.hide()
        if (page == Page.LINK && next != Page.LINK) link.leave()
        if (page == Page.TRAIN && next != Page.TRAIN) training.cancel()
        if (page == Page.TOUR && next != Page.TOUR) tour.clear()
        if (page == Page.ALERT_SOUNDS && next != Page.ALERT_SOUNDS) alertPlayback.stopPreview()
        if (page == Page.MIC && next != Page.MIC) micCheck.close()
        if (page == Page.SMART_HOME_ACCOUNT && next != Page.SMART_HOME_ACCOUNT) tuya.clearAccountCredentials()
        if (next != Page.STYLE) tuning = false
        if (next != Page.HOME) notice = null
        if (next == Page.LISTEN && page != Page.LISTEN) listenFrom = page
        // Leaving the capture without words leaves the request of the agents too.
        if (page == Page.LISTEN && next != Page.LISTEN) dictation = null
        if (page == Page.VOICES) speech.onChange = null
        if (page == Page.CHAT || page == Page.VOICES) speech.stop()
        // Redrawing Conversa while it listens keeps the capture; leaving it ends the capture.
        val keepListening = chatListening && page == Page.CHAT && next == Page.CHAT
        if (next != Page.LISTEN && !keepListening) {
            voice?.cancel()
            voice = null
            if (page == Page.LISTEN || chatListening) WakeService.instance?.cancel()
            chatListening = false
        }
        reactions.clear()
        if (next != Page.HOME) spokenRequest = null
        val color = look().color
        if (color != accent) palette = Palette(color)
        if (themeColor != color) {
            themeColor = color
            val overlays = intArrayOf(R.style.Eye0, R.style.Eye1, R.style.Eye2, R.style.Eye3, R.style.Eye4, R.style.Eye5,
                R.style.Eye6, R.style.Eye7, R.style.Eye8, R.style.Eye9, R.style.Eye10, R.style.Eye11, R.style.Eye12)
            theme.applyStyle(overlays[nearestPreset(color)], true)
        }
        (root.parent as Stage).setBackgroundColor(bg)
        closeForm(redraw = false)
        listeningForMusic = next == Page.LISTEN && page == Page.PLAYER
        // Listening, answers and alarms are states of the home screen: it stays and the pill changes.
        val same = desk?.takeIf { page in Desk.pages && it.serves(next) }
        if (same != null) {
            page = next
            reactions.face = same.face
            immersive()
            return same.sync()
        }
        desk = null
        pulses.clear()
        root.removeAllViews()
        // A mascot taken away in the middle of a jump leaves this open, and the next page would scroll over its title.
        root.clipChildren = true
        page = next
        when (next) {
            Page.HOME, Page.LISTEN, Page.RING -> desk = Desk(this).also { reactions.face = it.face; it.begin() }
            Page.CHAT -> chat()
            Page.MENU -> menu()
            Page.ALERT_SOUNDS -> alertSoundSettings()
            Page.CLOCKS -> clockGallery()
            Page.TRAIN -> training.render()
            Page.TOUR -> tour.render()
            Page.LINK -> { linkScreen(); link.resume() }
            Page.MASCOTS -> mascots()
            Page.VOICES -> voiceSettings()
            Page.MIC -> micCheck.render()
            Page.AMBIENT -> AlwaysOn(this) { show(returnPage) }
            Page.APPS -> appDrawer()
            Page.MUSIC -> music()
            Page.PLAYER -> if (current === this) player.resume()
            Page.STYLE -> appearance()
            Page.CLOCK -> clock()
            Page.WEATHER -> climate()
            Page.NEWS -> briefings.render()
            Page.AGENTS -> agentScreen.show(previous != next)
            Page.ROUTINES -> routines.render()
            Page.SMART_HOME -> tuya.render()
            Page.SMART_HOME_EDITOR -> tuya.editor()
            Page.SMART_HOME_PICK -> tuya.picker()
            Page.SMART_HOME_ACCOUNT -> tuya.account()
            Page.LISTS -> lists()
            Page.CHECKLISTS -> checklists()
            Page.TIMERS -> timers()
            Page.WATCH -> watch()
            Page.EDIT -> editor()
            Page.SETTINGS -> settings()
        }
        if (previous != next) {
            if (previous == Page.AMBIENT || next == Page.AMBIENT) {
                immersive()
                handler.postDelayed(hideBars, 200)
            }
            root.turn(if (next == Page.AMBIENT) 0f else .35f)
        }
    }

    /** Lets the person pick a file of the device. */
    @Suppress("DEPRECATION")
    fun pickFile(done: (Uri) -> Unit) {
        picked = done
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        if (runCatching { startActivityForResult(intent, 12) }.isFailure) toast("Não há um app para escolher arquivos.")
    }
    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 12) return
        val done = picked
        picked = null
        data?.data?.takeIf { resultCode == RESULT_OK }?.let { done?.invoke(it) }
    }
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    @android.annotation.SuppressLint("GestureBackNavigation") // Only used on API 30–32.
    override fun onBackPressed() = navigateBack()

    private fun navigateBack() {
        when {
            overlay != null -> closeForm()
            page == Page.RING -> Unit
            page == Page.EDIT -> show(Page.TIMERS)
            page == Page.AMBIENT -> show(returnPage)
            page == Page.MASCOTS -> if (mascotStyle != null) openMascotStyle(null) else show(mascotsReturn)
            page == Page.LINK -> leaveLink()
            page == Page.TOUR -> tour.back()
            page == Page.TRAIN -> training.leave()
            page == Page.MIC -> micCheck.back()
            page in listOf(Page.CLOCKS, Page.VOICES, Page.ALERT_SOUNDS) -> show(Page.SETTINGS)
            page == Page.SETTINGS -> leaveSettings()
            page == Page.STYLE -> show(styleReturn)
            page == Page.PLAYER -> player.back()
            page == Page.AGENTS -> agentScreen.back()
            page == Page.LISTEN && dictation != null -> stopHearing()
            page == Page.APPS -> show(Page.MENU)
            page == Page.ROUTINES -> routines.back()
            page == Page.SMART_HOME_EDITOR -> tuya.cancel()
            page == Page.SMART_HOME_PICK -> show(Page.SMART_HOME)
            page == Page.SMART_HOME_ACCOUNT -> show(Page.SMART_HOME)
            page == Page.SMART_HOME -> show(appsReturn)
            page == Page.CHECKLISTS -> if (checklistId == null) show(appsReturn) else openChecklists()
            page in listOf(Page.CLOCK, Page.TIMERS, Page.WATCH, Page.LISTS, Page.WEATHER, Page.NEWS) -> show(appsReturn)
            page == Page.HOME && notice != null -> dismissNotice()
            page == Page.HOME -> if (!isHomeApp()) moveTaskToBack(true)
            else -> show(Page.HOME)
        }
    }
    fun closeForm() = closeForm(redraw = true)
    private fun closeForm(redraw: Boolean) {
        overlay?.let {
            getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0)
            root.removeView(it)
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            overlay = null
            if (page == Page.HOME) desk?.shortcuts(true)
            // Their tasks may have moved on under the dialog.
            if (redraw && page == Page.AGENTS) agentScreen.draw()
            immersive()
        }
    }
    /** Shows [view], already added to the screen, over it until [closeForm]. */
    fun openForm(view: FrameLayout) {
        overlay?.let { root.removeView(it) }
        overlay = view
    }

    /** Asks for one line of text. [action] says what the button inside the field does. */
    fun input(title: String, hint: String, initial: String = "", action: String = "Salvar", secure: Boolean = false, limit: Int = 100,
              submit: (String) -> Unit) {
        if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        // The keyboard covers the lower half, so the field sits right under the title.
        val modal = root.box(0, 0, 960, 480, bg, 0)
        openForm(modal)
        modal.isClickable = true
        modal.action(R.drawable.ic_arrow_back, "Fechar", 24, 12) { closeForm() }
        modal.label(title, Type.HEADLINE, 96, 12, 840, 56)
        val line = modal.box(24, 80, 912, 72, panel, 36)
        val send = line.fit(action, SMALL) - 8
        val field = line.place(EditText(this).apply {
            type(Type.STRONG)
            background = null
            setPadding(24, 0, 12, 0)
            setTextColor(white)
            setHintTextColor(muted)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or if (secure) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            // A password field picks its own font; the app's comes back after it.
            type(Type.STRONG)
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            filters = arrayOf(InputFilter.LengthFilter(limit))
            this.hint = hint
            setText(initial)
            setSelection(initial.length)
        }, 0, 0, 888 - send, 72)
        val problem = modal.label("", Type.SUPPORT, 48, 160, 700, tint = DANGER)
        fun submitText() {
            val text = field.text.toString().trim()
            if (text.isNotEmpty()) {
                closeForm()
                submit(text)
            } else problem.text = "Digite algo."
        }
        line.button(action, 900 - send, 12, send, SMALL) { submitText() }
        field.setOnFocusChangeListener { _, focused ->
            line.foreground = if (focused) android.graphics.drawable.GradientDrawable().apply { setColor(0); setStroke(3, accent); cornerRadius = 36f } else null
        }
        field.setOnEditorActionListener { _, action, event ->
            if (action == EditorInfo.IME_ACTION_DONE || event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN) {
                // A real key is still to be let go: over the next field, it would take the focus away.
                if (event == null) submitText() else field.postDelayed({ if (overlay === modal) submitText() }, 150)
                true
            } else false
        }
        // Right after another field closed, the keyboard may still be going away.
        fun keyboard(tries: Int) {
            if (overlay !== modal || field.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true) return
            field.requestFocus()
            getSystemService(InputMethodManager::class.java).showSoftInput(field, 0)
            if (tries > 0) field.postDelayed({ keyboard(tries - 1) }, 300)
        }
        field.requestFocus()
        field.post { keyboard(3) }
    }

    private fun ring(item: Entry) {
        alarm = item
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        agenda.silence(item)
        speech.stop()
        show(Page.RING)
        val kind = AlertSoundKind.forEntry(item.kind)
        alertPlayback.ring(kind, kind.profile(prefs))
    }

    fun dismiss(item: Entry, snooze: Boolean) {
        alertPlayback.stop()
        if (item.daily) agenda.put(item.nextDay()) else agenda.remove(item)
        if (snooze) agenda.put(Entry(item.kind, item.title, now() + 9 * 60000))
        alarm = null
        setTurnScreenOn(false)
        setShowWhenLocked(false)
        show(Page.HOME)
        reactions.react(if (snooze) Mood.CALM else Mood.WINK, 1600)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        permitAnswered(permissions)
        if (permissions.any { it in placePermissions }) {
            if (canPlace) findPlace(asked = true)
            else if (requestCode == PLACE_ACCESS && page == Page.SETTINGS && settingsTopic != Topic.PERMITS) toast("Permita a localização nas configurações do Android.")
            if (page == Page.SETTINGS) show(page)
        }
        if (requestCode == 10) training.permission()
        if (requestCode == MUSIC_ACCESS) player.allowed()
        if (requestCode == 11 && page == Page.MIC) micCheck.record()
        if (requestCode == 12 && page == Page.MIC) micCheck.rangeCheck()
        if (requestCode == 8) {
            if (hasMic()) enableWake() else toast("Permita o microfone para ativar por voz.")
        }
        if (requestCode == 7) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) listen()
            else toast("Microfone desativado. Use o teclado ou permita o acesso em Ajustes do Android.")
        }
    }
}
