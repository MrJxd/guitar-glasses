package com.guitarglasses

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.FrameLayout
import java.net.Inet4Address
import java.net.NetworkInterface
import kotlin.math.abs

class MainActivity : Activity() {
    private enum class Screen { SPLASH, LIST, SONG, SYNC }

    private lateinit var fonts: Fonts
    private lateinit var repo: SongRepository
    private lateinit var menu: MenuView
    private lateinit var songView: SongView
    private lateinit var syncView: SyncView
    private lateinit var root: FrameLayout
    private val handler = Handler(Looper.getMainLooper())

    private var screen = Screen.LIST
    private var songs: List<SongFile> = emptyList()
    private var server: WebServer? = null
    private var lastKey = ""

    private val scales = listOf(0.6f, 0.7f, 0.8f, 0.9f, 1f, 1.2f, 1.4f)
    private var scaleIndex = 4

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val crash = App.crashFile(this)
        if (crash.exists()) {
            val text = crash.readText()
            crash.delete()
            showError("แอปปิดไปเพราะเกิดข้อผิดพลาดครั้งก่อน:", text)
            return
        }
        try {
            start()
        } catch (e: Throwable) {
            showError("เปิดแอปไม่สำเร็จ:", App.describe(e))
        }
    }

    private var errorMode = false

    /** Plain Android views only, so this still works if our own drawing code is what failed. */
    private fun showError(title: String, detail: String) {
        errorMode = true
        val tv = android.widget.TextView(this).apply {
            setTextColor(android.graphics.Color.WHITE)
            setBackgroundColor(android.graphics.Color.BLACK)
            textSize = 12f
            setPadding(16, 16, 16, 16)
            text = "Guitar Glasses ${BuildInfo.VERSION}\n$title\n\n${detail.take(3000)}\n\n(แตะหรือกดกลับเพื่อปิด แล้วเปิดใหม่)"
        }
        setContentView(android.widget.ScrollView(this).apply { addView(tv) })
    }

    private fun start() {
        fonts = Fonts(this)
        repo = SongRepository(this)
        scaleIndex = getSharedPreferences("app", Context.MODE_PRIVATE).getInt("scale_v2", 4).coerceIn(0, scales.size - 1)

        menu = MenuView(this, fonts)
        songView = SongView(this, fonts).apply { scale = scales[scaleIndex] }
        menu.scale = scales[scaleIndex]
        syncView = SyncView(this, fonts)
        root = FrameLayout(this)
        setContentView(root)
        showSplash()
    }

    // ---------- screens ----------

    private fun showList(selectId: String? = null) {
        stopServer()
        songView.stopAuto()
        screen = Screen.LIST
        songs = repo.list()
        val items = songs.map { MenuView.Item(it.title, it.artist) }.toMutableList()
        items += MenuView.Item("รับเพลงจาก iPhone", "เปิดเว็บให้เพิ่ม/แก้เพลงผ่าน Wi-Fi")
        items += MenuView.Item("ขนาดตัวอักษร ${(scales[scaleIndex] * 100).toInt()}%", "แตะเพื่อเปลี่ยน")
        menu.heading = "Guitar Glasses · ${songs.size} เพลง"
        menu.items = items
        selectId?.let { id -> songs.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let { menu.selected = it } }
        updateFooter()
        setScreenView(menu)
    }

    private val endSplash = Runnable { if (screen == Screen.SPLASH) showList() }

    private fun showSplash() {
        screen = Screen.SPLASH
        setScreenView(SplashView(this, fonts))
        handler.postDelayed(endSplash, 1500)
    }

    private fun updateFooter() {
        menu.footer = "${BuildInfo.CREDIT} · v${BuildInfo.VERSION}"
        menu.invalidate()
    }

    private fun openSelected() {
        val i = menu.selected
        when {
            i < songs.size -> {
                val song = repo.load(songs[i].id) ?: return
                screen = Screen.SONG
                songView.songKey = songs[i].id
                songView.song = song
                setScreenView(songView)
            }
            i == songs.size -> showSync()
            else -> {
                scaleIndex = (scaleIndex + 1) % scales.size
                getSharedPreferences("app", Context.MODE_PRIVATE).edit().putInt("scale_v2", scaleIndex).apply()
                songView.scale = scales[scaleIndex]
                menu.scale = scales[scaleIndex]
                val keep = menu.selected
                showList()
                menu.selected = keep
            }
        }
    }

    private fun showSync() {
        screen = Screen.SYNC
        setScreenView(syncView)
        val prefs = getSharedPreferences("app", Context.MODE_PRIVATE)
        val pin = prefs.getString("pin", null) ?: WebServer.newPin().also { prefs.edit().putString("pin", it).apply() }
        val s = server ?: WebServer(this, repo, pin) { handler.post { songs = repo.list() } }.also { server = it }
        try {
            s.start()
        } catch (e: Exception) {
            syncView.address = null
            syncView.message = "เปิดเว็บไม่สำเร็จ: ${e.message}"
            return
        }
        refreshSyncAddress()
    }

    private val syncPoll = object : Runnable {
        override fun run() { if (screen == Screen.SYNC) refreshSyncAddress() }
    }

    private fun refreshSyncAddress() {
        val s = server ?: return
        val ip = wifiAddress()
        if (ip == null) {
            syncView.address = null
            syncView.pin = null
            syncView.message = "ยังไม่ได้ต่อ Wi-Fi\n\n1. เปิด Personal Hotspot บน iPhone\n2. ที่แว่น: ตั้งค่า > Wi-Fi > เลือกฮอตสปอตของ iPhone\n\nแตะเพื่อกลับ"
        } else {
            val address = "$ip:${s.port}"
            if (syncView.address != address) syncView.address = address
            syncView.pin = s.pin
            syncView.message = "iPhone ต้องอยู่ Wi-Fi เดียวกับแว่น · แตะเพื่อกลับ"
        }
        handler.removeCallbacks(syncPoll)
        handler.postDelayed(syncPoll, 2000)
    }

    private fun wifiAddress(): String? = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
    } catch (e: Exception) { null }

    private fun stopServer() {
        handler.removeCallbacks(syncPoll)
        server?.stop()
        server = null
    }

    private fun setScreenView(v: android.view.View) {
        if (v.parent === root && root.childCount == 1) return
        root.removeAllViews()
        root.addView(v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    // ---------- input ----------
    // The exact key codes of the Rokid temple touchpad are not documented, so common ones are all mapped,
    // and the last key code is shown at the bottom of the song list to help map new devices.

    private enum class Cmd { FORWARD, BACK, SELECT, EXIT }

    private var lastCmd: Cmd? = null
    private var lastCmdKey = 0
    private var lastCmdTime = 0L

    private fun keyToCmd(code: Int): Cmd? = when (code) {
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_PAGE_DOWN,
        KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_VOLUME_DOWN,
        KeyEvent.KEYCODE_NAVIGATE_NEXT, KeyEvent.KEYCODE_SYSTEM_NAVIGATION_DOWN,
        KeyEvent.KEYCODE_SYSTEM_NAVIGATION_RIGHT -> Cmd.FORWARD
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_PAGE_UP,
        KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_NAVIGATE_PREVIOUS,
        KeyEvent.KEYCODE_SYSTEM_NAVIGATION_UP, KeyEvent.KEYCODE_SYSTEM_NAVIGATION_LEFT -> Cmd.BACK
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_BUTTON_A -> Cmd.SELECT
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_BUTTON_B -> Cmd.EXIT
        else -> null
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (errorMode) {
            if (event.action == KeyEvent.ACTION_UP && keyToCmd(event.keyCode) != null) finish()
            return true
        }
        val cmd = keyToCmd(event.keyCode)
        if (event.action == KeyEvent.ACTION_DOWN) {
            lastKey = KeyEvent.keyCodeToString(event.keyCode).removePrefix("KEYCODE_") + " (${event.keyCode})"
            if (screen == Screen.LIST) updateFooter()
        }
        // the touchpad also sends KEYCODE_NOTIFICATION while swiping; don't let it leave the app
        if (event.keyCode == KeyEvent.KEYCODE_NOTIFICATION) return true
        if (cmd == null) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) {
            // volume keys only page inside a song, elsewhere they keep changing the volume
            val isVolume = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
            if (isVolume && screen != Screen.SONG) return super.dispatchKeyEvent(event)
            // The Rokid temple touchpad sends two keys for one swipe (DPAD_RIGHT then DPAD_DOWN),
            // so the same command from a different key within a short time counts once.
            val now = event.eventTime
            val duplicate = cmd == lastCmd && event.keyCode != lastCmdKey && now - lastCmdTime < 250
            lastCmd = cmd; lastCmdKey = event.keyCode; lastCmdTime = now
            if (!duplicate && (event.repeatCount == 0 || cmd == Cmd.FORWARD || cmd == Cmd.BACK)) handle(cmd)
        }
        return true
    }

    private fun handle(cmd: Cmd) {
        when (screen) {
            Screen.SPLASH -> { handler.removeCallbacks(endSplash); showList() }
            Screen.LIST -> when (cmd) {
                Cmd.FORWARD -> menu.move(+1)
                Cmd.BACK -> menu.move(-1)
                Cmd.SELECT -> openSelected()
                Cmd.EXIT -> finish()
            }
            Screen.SONG -> when (cmd) {
                Cmd.FORWARD -> songView.pageForward()
                Cmd.BACK -> songView.pageBack()
                Cmd.SELECT -> songView.toggleAuto()
                Cmd.EXIT -> showList(songs.getOrNull(menu.selected)?.id)
            }
            Screen.SYNC -> if (cmd == Cmd.SELECT || cmd == Cmd.EXIT) showList()
        }
    }

    // Touch (phone testing) and touchpad motion events: swipe = forward/back, tap = select, long press = exit.
    private val gestures by lazy { GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent): Boolean { handle(Cmd.SELECT); return true }
        override fun onLongPress(e: MotionEvent) = handle(Cmd.EXIT)
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            val (v, forward) = if (abs(vx) > abs(vy)) vx to (vx < 0) else vy to (vy < 0)
            if (abs(v) < 300) return false
            handle(if (forward) Cmd.FORWARD else Cmd.BACK)
            return true
        }
    }) }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (errorMode) { if (ev.action == MotionEvent.ACTION_UP) finish(); return true }
        gestures.onTouchEvent(ev)
        return true
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (errorMode) return true
        if (ev.isFromSource(InputDevice.SOURCE_TOUCHPAD) || ev.isFromSource(InputDevice.SOURCE_TOUCH_NAVIGATION)) {
            gestures.onTouchEvent(ev)
            return true
        }
        if (ev.action == MotionEvent.ACTION_SCROLL) {
            val v = ev.getAxisValue(MotionEvent.AXIS_VSCROLL) + ev.getAxisValue(MotionEvent.AXIS_HSCROLL)
            if (v != 0f) { handle(if (v < 0) Cmd.FORWARD else Cmd.BACK); return true }
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun onPause() {
        super.onPause()
        if (::songView.isInitialized) songView.stopAuto()
    }

    override fun onDestroy() {
        stopServer()
        super.onDestroy()
    }
}
