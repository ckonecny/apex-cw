package at.oe1cko.nextcwtrainer

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.input.InputManager
import android.util.DisplayMetrics
import android.view.InputDevice
import android.view.KeyEvent
import android.view.WindowManager
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {

    // Ignore Android's "Display size" setting: always render at the
    // device's stock density, so the fixed-geometry training screens keep
    // fitting (DECISIONS.md "System font size: capped at 1.3" — font size is
    // capped separately in Dart). FlutterView takes its devicePixelRatio
    // from these resources.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        applyOverrideConfiguration(Configuration().apply {
            densityDpi = DisplayMetrics.DENSITY_DEVICE_STABLE
        })
    }

    // Set from Dart ("setKeepScreenOn") only while an actual training screen
    // (Keyer/Generator/Koch/Echo) is open — not on Home or Settings.
    private fun setKeepScreenOn(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // Short knock for the on-screen keyboard. The system's
    // CLOCK_TICK constant became a barely perceptible tick on Android 17.
    private fun keyHaptic() {
        val v = if (Build.VERSION.SDK_INT >= 31)
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        else @Suppress("DEPRECATION") (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
        // A crisp knock rather than a buzz: CLICK primitive where the motor
        // has it, else the heavy-click effect, else a very short pulse.
        val effect =
            if (Build.VERSION.SDK_INT >= 30 &&
                v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK))
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f).compose()
            else if (Build.VERSION.SDK_INT >= 29)
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
            else VibrationEffect.createOneShot(12, 255)
        if (Build.VERSION.SDK_INT >= 33)
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        else v.vibrate(effect)
    }

    private lateinit var focusMode:   FocusMode
    private lateinit var tonePlugin:  CwTonePlugin
    private lateinit var keyer:       CwKeyer
    private lateinit var generator:   CwGenerator
    private lateinit var audioRouteManager: AudioRouteManager
    private lateinit var micInput:    MicInput
    private var micPermissionResult: MethodChannel.Result? = null
    private var notifPermissionResult: MethodChannel.Result? = null

    // Paddle configuration — loaded from SharedPreferences
    private var ditChar = 0xFC  // 'ü' (self-built vband default)
    private var dahChar = 0x2B  // '+'  (self-built vband default)

    // Learn mode: 0=off, 1=waiting for dit, 2=waiting for dah
    private var learnStep = 0
    private var settingsEventSink: EventChannel.EventSink? = null
    // Separate from settingsEventSink (which only the Settings screen listens on):
    // every Send-mode screen watches this one for the Bluetooth latency hint.
    private var routeEventSink: EventChannel.EventSink? = null
    // Key adapter (#95): a real (non-virtual) input device that has sent one of
    // the learned dit/dah keys. Detected by use, not by mere presence, so a
    // plain USB/Bluetooth keyboard never counts. Dropped when it is unplugged.
    private val keyAdapterDevices = mutableSetOf<Int>()
    private var keyAdapterEventSink: EventChannel.EventSink? = null
    // Device that "Learn dit/dah keys" was done on: recognised at plug-in, with
    // no keypress needed. Null until learned on a physical device.
    private var adapterDescriptor: String? = null
    // Name and USB ids of the learned adapter, for the settings page.
    private var adapterInfo: String? = null
    private var learnDescriptor: String? = null
    private val inputDeviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) {
            val dev = InputDevice.getDevice(deviceId) ?: return
            if (isLearnedAdapter(dev)) addKeyAdapter(deviceId)
        }
        override fun onInputDeviceChanged(deviceId: Int) {}
        override fun onInputDeviceRemoved(deviceId: Int) {
            if (keyAdapterDevices.remove(deviceId) && keyAdapterDevices.isEmpty()) {
                keyAdapterEventSink?.success(false)
            }
        }
    }
    // Hören-Block, nach dem Aufdecken: Paddle wählt Wiederholen (Dit) / Weiter (Dah).
    // Dart schaltet das ein; der Tastendruck geht dann als Event nach Dart, nicht in den Keyer.
    @Volatile private var paddleChoiceActive = false
    private var genEventSink: EventChannel.EventSink? = null
    @Volatile private var keyDiagMode = false

    companion object {
        private const val SYMBOL_CHANNEL   = "at.oe1cko.nextcwtrainer/cw_symbols"
        private const val KEYER_CHANNEL    = "at.oe1cko.nextcwtrainer/cw_keyer"
        private const val GEN_CHANNEL      = "at.oe1cko.nextcwtrainer/cw_generator"
        private const val STRAIGHT_WPM_CHANNEL = "at.oe1cko.nextcwtrainer/cw_straight_wpm"
        private const val STRAIGHT_EDGE_CHANNEL = "at.oe1cko.nextcwtrainer/cw_straight_edges"
        private const val GEN_EV_CHANNEL   = "at.oe1cko.nextcwtrainer/cw_gen_events"
        private const val SETTINGS_CHANNEL = "at.oe1cko.nextcwtrainer/settings"
        private const val SETTINGS_EV      = "at.oe1cko.nextcwtrainer/settings_events"
        private const val ROUTE_EV         = "at.oe1cko.nextcwtrainer/audio_route_events"
        private const val KEY_ADAPTER_EV   = "at.oe1cko.nextcwtrainer/key_adapter_events"
        private const val PREFS_NAME       = "next_cw_trainer_prefs"
        private const val PREF_DIT         = "paddle_dit"
        private const val PREF_DAH         = "paddle_dah"
        private const val PREF_ADAPTER     = "paddle_adapter_descriptor"
        private const val PREF_ADAPTER_INFO = "paddle_adapter_info"
        private const val MIC_CHANNEL      = "at.oe1cko.nextcwtrainer/cw_mic"
        private const val MIC_PCM_CHANNEL  = "at.oe1cko.nextcwtrainer/cw_mic_pcm"
        private const val REQ_MIC          = 4711
        private const val REQ_NOTIF        = 4712
        private const val OWN_PLAYBACK_CHANNEL = "at.oe1cko.nextcwtrainer/own_playback"
        private const val OWN_PLAYBACK_EV = "at.oe1cko.nextcwtrainer/own_playback_events"
        private const val REMINDER_CHANNEL = "at.oe1cko.nextcwtrainer/reminder"
        private const val SHARE_CHANNEL    = "at.oe1cko.nextcwtrainer/share"
        private const val SHORTCUT_CHANNEL = "at.oe1cko.nextcwtrainer/shortcuts"
    }

    // Text from another app's Share menu (issue #24), held until Dart takes it.
    private var pendingShared: String? = null
    private var shareChannel: MethodChannel? = null

    private fun captureShared(i: Intent?) {
        if (i?.action != Intent.ACTION_SEND || i.type?.startsWith("text/") != true) return
        // Re-opening from the recents list replays the old intent: ignore it.
        if (i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val t = i.getStringExtra(Intent.EXTRA_TEXT)
        if (!t.isNullOrBlank()) pendingShared = t
    }

    // Launcher shortcut (issue #151), held until Dart takes it.
    private var pendingShortcut: String? = null
    private var shortcutChannel: MethodChannel? = null

    private fun captureShortcut(i: Intent?) {
        val id = i?.getStringExtra(AppShortcuts.EXTRA) ?: return
        if (i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        pendingShortcut = id
        AppShortcuts.reportUsed(this, id)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        captureShared(intent)
        captureShortcut(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureShared(intent)
        if (pendingShared != null) shareChannel?.invokeMethod("shared", null)
        captureShortcut(intent)
        if (pendingShortcut != null) shortcutChannel?.invokeMethod("opened", null)
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)

        // Repairs a filter left engaged by a crash or kill (issue #55).
        focusMode = FocusMode(this).also { it.restore() }
        loadPaddlePrefs()

        // ── Audio & Keyer ──────────────────────────────────────────────────────
        tonePlugin = CwTonePlugin(
            this,
            MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CwTonePlugin.CHANNEL)
        )
        keyer     = CwKeyer(tonePlugin)
        generator = CwGenerator(tonePlugin) { path ->
            try {
                assets.open("flutter_assets/$path").bufferedReader().use { it.readText() }
            } catch (_: Exception) { null }
        }

        // Reopens the sidetone stream on whichever output device matches the
        // user's preference whenever USB/Bluetooth audio hardware is (un)plugged.
        audioRouteManager = AudioRouteManager(this) { activeLabel ->
            runOnUiThread {
                settingsEventSink?.success(mapOf("type" to "audioRoute", "value" to activeLabel))
                routeEventSink?.success(audioRouteManager.isBluetoothActive())
            }
        }
        audioRouteManager.start()

        // ── Keyer symbol stream → Dart ─────────────────────────────────────────
        EventChannel(flutterEngine.dartExecutor.binaryMessenger, SYMBOL_CHANNEL)
            .setStreamHandler(object : EventChannel.StreamHandler {
                override fun onListen(args: Any?, events: EventChannel.EventSink) {
                    keyer.onSymbol = { sym -> runOnUiThread { events.success(sym) } }
                }
                override fun onCancel(args: Any?) { keyer.onSymbol = null }
            })

        // ── Measured straight-key WPM → Dart (display only) ───────────────────
        EventChannel(flutterEngine.dartExecutor.binaryMessenger, STRAIGHT_WPM_CHANNEL)
            .setStreamHandler(object : EventChannel.StreamHandler {
                override fun onListen(args: Any?, events: EventChannel.EventSink) {
                    keyer.onMeasuredWpm = { w -> runOnUiThread { events.success(w) } }
                    keyer.resendMeasuredWpm()
                }
                override fun onCancel(args: Any?) { keyer.onMeasuredWpm = null }
            })

        // ── Straight-key edges with system timestamps → Dart (fist analyzer) ───
        EventChannel(flutterEngine.dartExecutor.binaryMessenger, STRAIGHT_EDGE_CHANNEL)
            .setStreamHandler(object : EventChannel.StreamHandler {
                override fun onListen(args: Any?, events: EventChannel.EventSink) {
                    keyer.onStraightEdge = { down, t -> runOnUiThread { events.success(listOf(if (down) 1 else 0, t)) } }
                }
                override fun onCancel(args: Any?) { keyer.onStraightEdge = null }
            })

        // ── Generator events → Dart ────────────────────────────────────────────
        EventChannel(flutterEngine.dartExecutor.binaryMessenger, GEN_EV_CHANNEL)
            .setStreamHandler(object : EventChannel.StreamHandler {
                override fun onListen(args: Any?, events: EventChannel.EventSink) {
                    genEventSink = events
                    generator.onChar    = { ch -> runOnUiThread { events.success(mapOf("type" to "char",    "value" to ch)) } }
                    generator.onWord    = { w  -> runOnUiThread { events.success(mapOf("type" to "word",    "value" to w))  } }
                    generator.onDone    = { maxWords -> runOnUiThread { events.success(mapOf("type" to "done", "value" to (if (maxWords) "maxWords" else ""))) } }
                    generator.onWaiting = {      runOnUiThread { events.success(mapOf("type" to "waiting", "value" to ""))  } }
                    generator.onElement = { idx, on -> runOnUiThread { events.success(mapOf("type" to (if (on) "elementOn" else "elementOff"), "value" to "$idx")) } }
                }
                override fun onCancel(args: Any?) {
                    genEventSink = null
                    generator.onChar = null; generator.onWord = null; generator.onDone = null; generator.onWaiting = null; generator.onElement = null
                }
            })

        // ── Settings events → Dart (learn mode feedback) ──────────────────────
        EventChannel(flutterEngine.dartExecutor.binaryMessenger, SETTINGS_EV)
            .setStreamHandler(object : EventChannel.StreamHandler {
                override fun onListen(args: Any?, events: EventChannel.EventSink) {
                    settingsEventSink = events
                }
                override fun onCancel(args: Any?) { settingsEventSink = null }
            })

        EventChannel(flutterEngine.dartExecutor.binaryMessenger, ROUTE_EV)
            .setStreamHandler(object : EventChannel.StreamHandler {
                override fun onListen(args: Any?, events: EventChannel.EventSink) {
                    routeEventSink = events
                }
                override fun onCancel(args: Any?) { routeEventSink = null }
            })

        (getSystemService(Context.INPUT_SERVICE) as InputManager)
            .registerInputDeviceListener(inputDeviceListener, null)
        // Adapter already plugged in at app start.
        for (id in InputDevice.getDeviceIds()) {
            val dev = InputDevice.getDevice(id) ?: continue
            if (isLearnedAdapter(dev)) keyAdapterDevices.add(id)
        }
        EventChannel(flutterEngine.dartExecutor.binaryMessenger, KEY_ADAPTER_EV)
            .setStreamHandler(object : EventChannel.StreamHandler {
                override fun onListen(args: Any?, events: EventChannel.EventSink) {
                    keyAdapterEventSink = events
                }
                override fun onCancel(args: Any?) { keyAdapterEventSink = null }
            })

        // ── Keyer config + touch paddles ──────────────────────────────────────
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, KEYER_CHANNEL)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "setWpm"    -> { keyer.wpm  = (call.arguments as? Number)?.toInt() ?: 20; result.success(null) }
                    "setMode"   -> {
                        keyer.mode = uiIndexToKeyerMode((call.arguments as? Number)?.toInt() ?: 0)
                        result.success(null)
                    }
                    "setCurtisBTiming" -> {
                        @Suppress("UNCHECKED_CAST")
                        val args = call.arguments as? Map<String, Any>
                        keyer.curtisBDitTiming = (args?.get("dit") as? Number)?.toInt() ?: 75
                        keyer.curtisBDahTiming = (args?.get("dah") as? Number)?.toInt() ?: 45
                        result.success(null)
                    }
                    "setInterWordSpace" -> {
                        keyer.wordGapDits = ((call.arguments as? Number)?.toInt() ?: 7).coerceAtLeast(2) - 1
                        keyer.straightWordGapDits = 0
                        result.success(null)
                    }
                    "setStraightWordGap" -> {
                        keyer.straightWordGapDits = ((call.arguments as? Number)?.toInt() ?: 0).coerceAtLeast(0)
                        result.success(null)
                    }
                    "setAcs" -> {
                        keyer.acsValue = (call.arguments as? Number)?.toInt() ?: 0
                        result.success(null)
                    }
                    "setStraightStartWpm" -> {
                        keyer.straightStartWpm = ((call.arguments as? Number)?.toInt() ?: 15).coerceIn(5, 40)
                        result.success(null)
                    }
                    "setInputs" -> {
                        @Suppress("UNCHECKED_CAST")
                        val args = call.arguments as? Map<String, Any>
                        keyer.setInputs(args?.get("dit") as? Boolean ?: false,
                                        args?.get("dah") as? Boolean ?: false)
                        result.success(null)
                    }
                    "start"     -> { keyer.start(); result.success(null) }
                    "stop"      -> { keyer.stop();  result.success(null) }
                    else        -> result.notImplemented()
                }
            }

        // ── Generator control ──────────────────────────────────────────────────
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, GEN_CHANNEL)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "start" -> {
                        keyer.stop()
                        @Suppress("UNCHECKED_CAST")
                        val args  = call.arguments as? Map<String, Any>
                        generator.wpm            = (args?.get("wpm")            as? Number)?.toInt() ?: 20
                        generator.kochLevel      = (args?.get("kochLevel")      as? Number)?.toInt() ?: 5
                        generator.mode           = CwGenerator.Mode.entries
                            .getOrElse((args?.get("mode") as? Number)?.toInt() ?: 0) { CwGenerator.Mode.RANDOM_CHARS }
                        generator.interCharSpace = (args?.get("interCharSpace") as? Number)?.toInt() ?: 3
                        generator.interWordSpace = (args?.get("interWordSpace") as? Number)?.toInt() ?: 7
                        generator.eachWordTwice  = args?.get("eachWordTwice")  as? Boolean ?: false
                        generator.groupLength    = (args?.get("groupLength")    as? Number)?.toInt() ?: 5
                        generator.groupLengthMax = (args?.get("groupLengthMax") as? Number)?.toInt() ?: 0
                        generator.wordLengthMin  = (args?.get("wordLengthMin")  as? Number)?.toInt() ?: 0
                        generator.abbrevLengthMin = (args?.get("abbrevLengthMin") as? Number)?.toInt() ?: 0
                        generator.randomOption   = (args?.get("randomOption")   as? Number)?.toInt() ?: 0
                        generator.wordLengthMax  = (args?.get("wordLengthMax")  as? Number)?.toInt() ?: 0
                        generator.wordLanguage   = (args?.get("wordLanguage")   as? Number)?.toInt() ?: 0
                        generator.stopAfterItem  = args?.get("stopAfterItem") as? Boolean ?: false
                        generator.abbrevLengthMax = (args?.get("abbrevLengthMax") as? Number)?.toInt() ?: 0
                        generator.maxWords        = (args?.get("maxWords")        as? Number)?.toInt() ?: 0
                        generator.callLengthOpt   = (args?.get("callLengthOpt")   as? Number)?.toInt() ?: 0
                        generator.callRegionOpt   = (args?.get("callRegionOpt")   as? Number)?.toInt() ?: 0
                        generator.callCommonOnly  = args?.get("callCommonOnly")  as? Boolean ?: false
                        generator.kochActive      = args?.get("kochActive")      as? Boolean ?: false
                        generator.start()
                        result.success(null)
                    }
                    "stop"    -> { generator.stop(); keyer.start(); result.success(null) }
                    // Abort a playOne() without touching the keyer (tap on the character playback tile).
                    "stopOne" -> { generator.stop(); result.success(null) }
                    "playOne" -> {
                        generator.playOne(call.arguments as? String ?: "")
                        result.success(null)
                    }
                    // Next group of a block: starts exactly one word gap after the last one.
                    "playOneAfterWordGap" -> {
                        generator.playOne(call.arguments as? String ?: "", afterWordGap = true)
                        result.success(null)
                    }
                    "playPatterns" -> {
                        @Suppress("UNCHECKED_CAST")
                        generator.playPatterns((call.arguments as? List<String>) ?: emptyList())
                        result.success(null)
                    }
                    "setWpm"  -> { generator.wpm = (call.arguments as? Number)?.toInt() ?: 20; result.success(null) }
                    "setInterCharSpace" -> {
                        generator.interCharSpace = (call.arguments as? Number)?.toInt() ?: 3
                        result.success(null)
                    }
                    "setInterWordSpace" -> {
                        generator.interWordSpace = (call.arguments as? Number)?.toInt() ?: 7
                        result.success(null)
                    }
                    "setPaddleChoice" -> {
                        paddleChoiceActive = call.arguments as? Boolean ?: false
                        result.success(null)
                    }
                    "setKochChars" -> {
                        @Suppress("UNCHECKED_CAST")
                        val chars = call.arguments as? List<String>
                        if (!chars.isNullOrEmpty()) generator.kochChars = chars.map {
                            if (it.length > 1 && !it.startsWith("<")) "<$it>" else it
                        }
                        result.success(null)
                    }
                    "setPracticeChars" -> {
                        @Suppress("UNCHECKED_CAST")
                        generator.practiceChars = ((call.arguments as? List<String>) ?: emptyList()).map {
                            if (it.length > 1 && !it.startsWith("<")) "<$it>" else it
                        }
                        result.success(null)
                    }
                    "setBoostLevel" -> {
                        generator.boostLevel = (call.arguments as? Number)?.toInt() ?: 0
                        result.success(null)
                    }
                    "getWordLists" -> result.success(generator.wordLists())
                    "randomCallInfo" -> {
                        // QSO Bot: a call plus the continent/CQ zone of its prefix
                        // (getRandomCall() + lastGeneratedCallContinent/-CqZone).
                        @Suppress("UNCHECKED_CAST")
                        val args = call.arguments as? Map<String, Any>
                        val info = CallsignData.randomCallInfo(
                            (args?.get("callLengthOpt") as? Number)?.toInt() ?: 0,
                            (args?.get("callRegionOpt") as? Number)?.toInt() ?: 0,
                            args?.get("callCommonOnly") as? Boolean ?: false)
                        result.success(mapOf("call" to info.call,
                            "continent" to info.continent, "zone" to info.cqZone))
                    }
                    "getNextContent" -> {
                        // Not running: safe to reuse the shared generator instance just for
                        // content generation (e.g. from Echo Trainer for Words/Calls/Mixed).
                        @Suppress("UNCHECKED_CAST")
                        val args = call.arguments as? Map<String, Any>
                        generator.mode = CwGenerator.Mode.entries
                            .getOrElse((args?.get("mode") as? Number)?.toInt() ?: 0) { CwGenerator.Mode.RANDOM_CHARS }
                        generator.kochLevel     = (args?.get("kochLevel")     as? Number)?.toInt() ?: 5
                        generator.wordLengthMax = (args?.get("wordLengthMax") as? Number)?.toInt() ?: 0
                        generator.wordLanguage = (args?.get("wordLanguage") as? Number)?.toInt() ?: 0
                        generator.groupLength   = (args?.get("groupLength")   as? Number)?.toInt() ?: 5
                        generator.groupLengthMax = (args?.get("groupLengthMax") as? Number)?.toInt() ?: 0
                        generator.wordLengthMin  = (args?.get("wordLengthMin")  as? Number)?.toInt() ?: 0
                        generator.abbrevLengthMin = (args?.get("abbrevLengthMin") as? Number)?.toInt() ?: 0
                        generator.randomOption  = (args?.get("randomOption")  as? Number)?.toInt() ?: 0
                        generator.abbrevLengthMax = (args?.get("abbrevLengthMax") as? Number)?.toInt() ?: 0
                        generator.callLengthOpt   = (args?.get("callLengthOpt")   as? Number)?.toInt() ?: 0
                        generator.callRegionOpt   = (args?.get("callRegionOpt")   as? Number)?.toInt() ?: 0
                        generator.callCommonOnly  = args?.get("callCommonOnly")  as? Boolean ?: false
                        generator.kochActive      = args?.get("kochActive")      as? Boolean ?: false
                        result.success(generator.nextContent())
                    }
                    else      -> result.notImplemented()
                }
            }

        // ── Settings ──────────────────────────────────────────────────────────
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, SETTINGS_CHANNEL)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "getPaddleChars" -> {
                        // Adapter id: the one in use right now, else the learned one.
                        val live = keyAdapterDevices.mapNotNull { InputDevice.getDevice(it) }
                            .joinToString("\n") { deviceInfo(it) }
                        result.success(mapOf(
                            "dit" to charDescription(ditChar),
                            "dah" to charDescription(dahChar),
                            "adapter" to live.ifEmpty { adapterInfo ?: "" },
                            "connected" to (if (live.isNotEmpty()) "1" else "0")
                        ))
                    }
                    "startLearnPaddle" -> {
                        learnStep = 1
                        sendLearnEvent("step", "1")  // "Press Dit paddle"
                        result.success(null)
                    }
                    "cancelLearnPaddle" -> {
                        learnStep = 0
                        result.success(null)
                    }
                    "setKeyerMode" -> {
                        keyer.mode = uiIndexToKeyerMode((call.arguments as? Number)?.toInt() ?: 0)
                        result.success(null)
                    }
                    "setCurtisBTiming" -> {
                        @Suppress("UNCHECKED_CAST")
                        val args = call.arguments as? Map<String, Any>
                        keyer.curtisBDitTiming = (args?.get("dit") as? Number)?.toInt() ?: 75
                        keyer.curtisBDahTiming = (args?.get("dah") as? Number)?.toInt() ?: 45
                        result.success(null)
                    }
                    "setAcs" -> {
                        keyer.acsValue = (call.arguments as? Number)?.toInt() ?: 0
                        result.success(null)
                    }
                    "setStraightStartWpm" -> {
                        keyer.straightStartWpm = ((call.arguments as? Number)?.toInt() ?: 15).coerceIn(5, 40)
                        result.success(null)
                    }
                    "startKeyDiag" -> { keyDiagMode = true;  result.success(null) }
                    "stopKeyDiag"  -> { keyDiagMode = false; result.success(null) }
                    "setKeepScreenOn" -> {
                        setKeepScreenOn(call.arguments as? Boolean ?: false)
                        result.success(null)
                    }
                    "keyHaptic" -> { keyHaptic(); result.success(null) }
                    "focusHasAccess"   -> result.success(focusMode.hasAccess())
                    "focusOpenAccess"  -> { focusMode.openAccessSettings(); result.success(null) }
                    "focusOpenDnd"     -> { focusMode.openDndSettings();    result.success(null) }
                    "focusEngage"      -> result.success(focusMode.engage())
                    "focusRestore"     -> { focusMode.restore();            result.success(null) }
                    "getAppVersion" -> result.success(mapOf(
                        "versionName" to BuildConfig.VERSION_NAME,
                        "versionCode" to BuildConfig.VERSION_CODE,
                        "gitSha"      to BuildConfig.GIT_SHA,
                        "gitDirty"    to BuildConfig.GIT_DIRTY,
                        "buildType"   to BuildConfig.BUILD_TYPE,
                        "buildTime"   to BuildConfig.BUILD_TIME
                    ))
                    "getOutputDeviceKinds" -> result.success(mapOf(
                        "preferred" to audioRouteManager.getPreferredKind(),
                        "available" to audioRouteManager.listAvailableKinds(),
                        "active" to audioRouteManager.activeLabel()
                    ))
                    "isBluetoothOutput" -> result.success(audioRouteManager.isBluetoothActive())
                    "isKeyAdapterDetected" -> result.success(keyAdapterDevices.isNotEmpty())
                    "setOutputDeviceKind" -> {
                        audioRouteManager.setPreferredKind(
                            (call.arguments as? Number)?.toInt() ?: AudioRouteManager.KIND_AUTO)
                        result.success(null)
                    }
                    else -> result.notImplemented()
                }
            }

        // ── Microphone (CW decoder) ──────────────────────────────────────────
        micInput = MicInput(this)
        EventChannel(flutterEngine.dartExecutor.binaryMessenger, MIC_PCM_CHANNEL)
            .setStreamHandler(object : EventChannel.StreamHandler {
                override fun onListen(args: Any?, events: EventChannel.EventSink) {
                    micInput.onPcm = { bytes -> runOnUiThread { events.success(bytes) } }
                }
                override fun onCancel(args: Any?) { micInput.onPcm = null }
            })
        // Own texts in the background (issues #21, #22): the Dart player pushes
        // its state to the foreground service; lock-screen, notification and
        // headset buttons come back as "play" / "pause" / "next" / "prev".
        EventChannel(flutterEngine.dartExecutor.binaryMessenger, OWN_PLAYBACK_EV)
            .setStreamHandler(object : EventChannel.StreamHandler {
                override fun onListen(args: Any?, events: EventChannel.EventSink) {
                    OwnTextPlayback.onCommand = { cmd -> runOnUiThread { events.success(cmd) } }
                }
                override fun onCancel(args: Any?) { OwnTextPlayback.onCommand = null }
            })
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, OWN_PLAYBACK_CHANNEL)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "update" -> {
                        val playing = call.argument<Boolean>("playing") ?: false
                        val i = Intent(this, OwnTextPlaybackService::class.java)
                            .setAction(OwnTextPlaybackService.ACTION_UPDATE)
                        for (k in listOf("title", "subtitle", "channelId", "channel", "play", "pause", "next", "prev",
                                "tempo_down", "tempo_up", "gap_down", "gap_up")) {
                            i.putExtra(k, call.argument<String>(k) ?: "")
                        }
                        i.putExtra("playing", playing)
                        i.putExtra("tune", call.argument<Boolean>("tune") ?: false)
                        if (playing) {
                            OwnTextPlayback.startPending = true
                            startForegroundService(i)
                        } else {
                            startService(i)
                        }
                        result.success(null)
                    }
                    "stop" -> {
                        if (OwnTextPlayback.startPending) {
                            // The earlier start has not reached the service yet:
                            // let the service end itself (see startPending).
                            startForegroundService(
                                Intent(this, OwnTextPlaybackService::class.java)
                                    .setAction(OwnTextPlaybackService.ACTION_STOP))
                        } else {
                            stopService(Intent(this, OwnTextPlaybackService::class.java))
                        }
                        result.success(null)
                    }
                    else -> result.notImplemented()
                }
            }
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, REMINDER_CHANNEL)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "hasPermission" -> result.success(hasNotifPermission())
                    "requestPermission" -> {
                        if (hasNotifPermission()) { result.success(true); return@setMethodCallHandler }
                        notifPermissionResult?.success(false)
                        notifPermissionResult = result
                        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
                    }
                    "schedule" -> {
                        val times = (call.argument<List<Number>>("times") ?: emptyList()).map { it.toLong() }
                        val p = getSharedPreferences("reminder", Context.MODE_PRIVATE)
                        p.edit().putString("channel", call.argument<String>("channel") ?: "Reminder").apply()
                        Reminder.schedule(this, times, call.argument<String>("title") ?: "",
                            call.argument<String>("body") ?: "")
                        result.success(null)
                    }
                    "cancel" -> { Reminder.cancel(this); result.success(null) }
                    else -> result.notImplemented()
                }
            }
        shareChannel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, SHARE_CHANNEL).also {
            it.setMethodCallHandler { call, result ->
                when (call.method) {
                    "take" -> { result.success(pendingShared); pendingShared = null }
                    else -> result.notImplemented()
                }
            }
        }
        shortcutChannel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, SHORTCUT_CHANNEL).also {
            it.setMethodCallHandler { call, result ->
                when (call.method) {
                    "take" -> { result.success(pendingShortcut); pendingShortcut = null }
                    "publish" -> {
                        @Suppress("UNCHECKED_CAST")
                        AppShortcuts.publish(this, call.arguments as? List<Map<String, Any?>> ?: emptyList())
                        result.success(null)
                    }
                    else -> result.notImplemented()
                }
            }
        }
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, MIC_CHANNEL)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "hasPermission" -> result.success(hasMicPermission())
                    "requestPermission" -> {
                        if (hasMicPermission()) { result.success(true); return@setMethodCallHandler }
                        micPermissionResult?.success(false)
                        micPermissionResult = result
                        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
                    }
                    "start" -> result.success(if (hasMicPermission()) micInput.start() else 0)
                    "stop"  -> { micInput.stop(); result.success(null) }
                    else    -> result.notImplemented()
                }
            }

        // Straight-key start WPM: a general setting stored by Flutter's
        // SharedPreferences (ints are stored as Long); read once at startup,
        // the settings screen pushes later changes.
        try {
            val fp = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
            keyer.straightStartWpm = fp.getLong("flutter.straightStartWpm", 15L).toInt().coerceIn(5, 40)
        } catch (_: Exception) {}
        keyer.start()
    }

    // Below Android 13 notifications need no runtime permission.
    private fun hasNotifPermission() = android.os.Build.VERSION.SDK_INT < 33 ||
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun hasMicPermission() =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>,
                                            grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC) {
            micPermissionResult?.success(
                grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED)
            micPermissionResult = null
        }
        if (requestCode == REQ_NOTIF) {
            notifPermissionResult?.success(
                grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED)
            notifPermissionResult = null
        }
    }

    // ── Key event interception ────────────────────────────────────────────────

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val chMeta = event.getUnicodeChar(event.metaState)
        val chRaw  = event.getUnicodeChar(0)

        // Key diagnostics: forward all down-events with full detail to Dart
        if (keyDiagMode && event.action == KeyEvent.ACTION_DOWN) {
            val desc = "keyCode=${event.keyCode} scanCode=${event.scanCode} " +
                "charMeta=0x${chMeta.toString(16)} charRaw=0x${chRaw.toString(16)} " +
                "meta=0x${event.metaState.toString(16)} " +
                "label=${KeyEvent.keyCodeToString(event.keyCode)}"
            sendLearnEvent("keyDiag", desc)
            // still fall through so paddles work during diag
        }

        // Learn mode: capture next two distinct key-down events
        // Accept any key that produces any code (raw or with meta)
        val anyChar = if (chMeta > 0) chMeta else chRaw
        if (learnStep > 0 && event.action == KeyEvent.ACTION_DOWN) {
            // Use keyCode as the identity if no unicode char available
            val id = if (anyChar > 0) anyChar else -(event.keyCode)
            return handleLearnKeyEvent(id, event)
        }

        val isDit = chMeta == ditChar || chRaw == ditChar || (ditChar < 0 && -event.keyCode == ditChar)
        val isDah = chMeta == dahChar || chRaw == dahChar || (dahChar < 0 && -event.keyCode == dahChar)
        if (isDit || isDah) {
            val down = event.action == KeyEvent.ACTION_DOWN
            if (down) noteKeyAdapter(event)
            // Generator paused after a word (Stop<Next>Rep): dit=repeat, dah=next — matches
            // the real device's paddle-driven autoStop, not the keyer.
            if (down && generator.awaitingChoice) {
                generator.choosePaddle(isDit)
                return true
            }
            if (paddleChoiceActive) {
                if (down && event.repeatCount == 0) {
                    runOnUiThread {
                        genEventSink?.success(mapOf("type" to "paddle", "value" to (if (isDit) "dit" else "dah")))
                    }
                }
                return true
            }
            keyer.setInputs(
                if (isDit) down else keyer.ditState,
                if (isDah) down else keyer.dahState,
                if (event.repeatCount == 0) event.eventTime else -1
            )
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    // The on-screen keyboard and injected events come from a virtual device
    // (or none); only a physical one counts as a key adapter.
    private fun noteKeyAdapter(event: KeyEvent) {
        val dev = event.device ?: return
        if (dev.isVirtual) return
        addKeyAdapter(event.deviceId)
    }

    private fun addKeyAdapter(deviceId: Int) {
        if (keyAdapterDevices.add(deviceId) && keyAdapterDevices.size == 1) {
            keyAdapterEventSink?.success(true)
        }
    }

    private fun isLearnedAdapter(dev: InputDevice): Boolean =
        !dev.isVirtual && adapterDescriptor != null && dev.descriptor == adapterDescriptor

    // Descriptor of the physical device behind a key event, null for the
    // on-screen keyboard or injected events.
    private fun physicalDescriptor(event: KeyEvent): String? =
        event.device?.takeIf { !it.isVirtual }?.descriptor

    private fun handleLearnKeyEvent(ch: Int, event: KeyEvent): Boolean {
        return when (learnStep) {
            1 -> {
                ditChar = ch
                learnDescriptor = physicalDescriptor(event)
                learnStep = 2
                sendLearnEvent("step", "2")  // "Press Dah paddle"
                true
            }
            2 -> {
                if (ch == ditChar) return true  // same key pressed twice — wait for different key
                // Remember the device only if both keys came from the same one.
                adapterDescriptor = physicalDescriptor(event).takeIf { it == learnDescriptor }
                adapterInfo = if (adapterDescriptor != null) event.device?.let { deviceInfo(it) } else null
                if (adapterDescriptor != null) addKeyAdapter(event.deviceId)
                dahChar = ch
                learnStep = 0
                savePaddlePrefs()
                sendLearnEvent("done", "${charDescription(ditChar)} / ${charDescription(dahChar)}")
                true
            }
            else -> false
        }
    }

    // "Name (VID:PID)" of an input device, e.g. "USB CW Adapter (1a86:7523)".
    private fun deviceInfo(dev: InputDevice): String =
        "%s (%04x:%04x)".format(dev.name, dev.vendorId, dev.productId)

    // ── Persistence ───────────────────────────────────────────────────────────

    private fun loadPaddlePrefs() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ditChar = prefs.getInt(PREF_DIT, 0xFC)
        dahChar = prefs.getInt(PREF_DAH, 0x2B)
        adapterDescriptor = prefs.getString(PREF_ADAPTER, null)
        adapterInfo = prefs.getString(PREF_ADAPTER_INFO, null)
    }

    private fun savePaddlePrefs() {
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(PREF_DIT, ditChar)
            .putInt(PREF_DAH, dahChar)
            .putString(PREF_ADAPTER, adapterDescriptor)
            .putString(PREF_ADAPTER_INFO, adapterInfo)
            .apply()
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    // UI order matches the real M32 "Keyer Mode" preference exactly:
    // Iambic A / Iambic B / Ultimatic / Non-Squeeze / Straight Key.
    private fun uiIndexToKeyerMode(idx: Int): CwKeyer.Mode = when (idx) {
        0 -> CwKeyer.Mode.IAMBIC_A
        1 -> CwKeyer.Mode.IAMBIC_B
        2 -> CwKeyer.Mode.ULTIMATIC
        3 -> CwKeyer.Mode.NON_SQUEEZE
        4 -> CwKeyer.Mode.STRAIGHT
        else -> CwKeyer.Mode.IAMBIC_A
    }

    private fun charDescription(code: Int): String {
        if (code < 0) return "keyCode=${-code} (${KeyEvent.keyCodeToString(-code)})"
        val ch = code.toChar()
        return when {
            ch.isLetterOrDigit() || ch in "[]{}()+-=_.,:;?!@#\$%^&*/<>" -> "'$ch' (U+${code.toString(16).uppercase().padStart(4,'0')})"
            code == 0xFC -> "'ü' (U+00FC)"
            else         -> "U+${code.toString(16).uppercase().padStart(4,'0')}"
        }
    }

    private fun sendLearnEvent(type: String, value: String) {
        runOnUiThread { settingsEventSink?.success(mapOf("type" to type, "value" to value)) }
    }

    override fun onDestroy() {
        OwnTextPlayback.onCommand = null
        stopService(Intent(this, OwnTextPlaybackService::class.java))
        focusMode.restore()
        keyer.stop()
        generator.stop()
        audioRouteManager.stop()
        (getSystemService(Context.INPUT_SERVICE) as InputManager)
            .unregisterInputDeviceListener(inputDeviceListener)
        micInput.stop()
        CwAudioNative.stopStream()
        super.onDestroy()
    }
}
