package com.maykvel.dynamicisland.overlay

import android.app.Notification
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class IslandService : Service(), LifecycleOwner, SavedStateRegistryOwner {

    private lateinit var windowManager: WindowManager
    private lateinit var layoutParams: WindowManager.LayoutParams
    private var overlayView: ComposeView? = null
    private var mediaController: MediaController? = null
    private var dragging = false

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startAsForeground()
        showIsland()
    }

    private fun startAsForeground() {
        val channelId = "island_channel"
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(channelId, "Island", NotificationManager.IMPORTANCE_LOW)
        )
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Dynamic Island")
            .setContentText("Island is running")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notification)
        }
    }

    private fun prefs(): SharedPreferences =
        getSharedPreferences("island_prefs", Context.MODE_PRIVATE)

    private fun showIsland() {
        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = prefs().getInt("x", 0)
            y = prefs().getInt("y", 20)
        }

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@IslandService)
            setViewTreeSavedStateRegistryOwner(this@IslandService)
            setContent { Island() }
        }
        overlayView = view
        windowManager.addView(view, layoutParams)
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    private fun readBattery(): Int {
        val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }

    private fun pickController(): MediaController? {
        return try {
            val msm = getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager
            val sessions = msm.getActiveSessions(ComponentName(this, MediaListener::class.java))
            sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: sessions.firstOrNull()
        } catch (e: SecurityException) {
            null
        }
    }

    private fun applyPosition(x: Int, y: Int) {
        if (dragging) return
        if (layoutParams.x != x || layoutParams.y != y) {
            layoutParams.x = x
            layoutParams.y = y
            overlayView?.let { windowManager.updateViewLayout(it, layoutParams) }
        }
    }

    @Composable
    private fun Island() {
        var expanded by remember { mutableStateOf(false) }
        var time by remember { mutableStateOf("") }
        var battery by remember { mutableStateOf(0) }
        var showClock by remember { mutableStateOf(true) }
        var showBattery by remember { mutableStateOf(true) }
        var showMusic by remember { mutableStateOf(true) }
        var widthDp by remember { mutableStateOf(120) }
        var heightDp by remember { mutableStateOf(34) }
        var hasMusic by remember { mutableStateOf(false) }
        var playing by remember { mutableStateOf(false) }
        var title by remember { mutableStateOf("") }
        var artist by remember { mutableStateOf("") }

        LaunchedEffect(Unit) {
            val format = SimpleDateFormat("HH:mm", Locale.getDefault())
            while (true) {
                val p = prefs()
                time = format.format(Date())
                battery = readBattery()
                showClock = p.getBoolean("show_clock", true)
                showBattery = p.getBoolean("show_battery", true)
                showMusic = p.getBoolean("show_music", true)
                widthDp = p.getInt("w", 120)
                heightDp = p.getInt("h", 34)
                applyPosition(p.getInt("x", 0), p.getInt("y", 20))

                val c = if (showMusic) pickController() else null
                mediaController = c
                hasMusic = c != null
                title = c?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
                artist = c?.metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
                playing = c?.playbackState?.state == PlaybackState.STATE_PLAYING

                delay(1000)
            }
        }

        val musicVisible = showMusic && hasMusic

        val width by animateDpAsState(
            targetValue = if (expanded) 300.dp else widthDp.dp,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            ),
            label = "width"
        )
        val height by animateDpAsState(
            targetValue = if (expanded) (if (musicVisible) 140.dp else 90.dp) else heightDp.dp,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            ),
            label = "height"
        )

        Box(
            modifier = Modifier
                .width(width)
                .height(height)
                .background(Color.Black, RoundedCornerShape(24.dp))
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { expanded = !expanded })
                }
                .pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { dragging = true },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            layoutParams.x += dragAmount.x.toInt()
                            layoutParams.y += dragAmount.y.toInt()
                            overlayView?.let { windowManager.updateViewLayout(it, layoutParams) }
                        },
                        onDragEnd = {
                            prefs().edit()
                                .putInt("x", layoutParams.x)
                                .putInt("y", layoutParams.y)
                                .apply()
                            dragging = false
                        },
                        onDragCancel = { dragging = false }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            if (expanded) {
                Column(
                    modifier = Modifier.width(260.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.width(260.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showClock) {
                            BasicText(time, style = TextStyle(color = Color.White, fontSize = 28.sp))
                        }
                        if (showBattery) {
                            BasicText("$battery%", style = TextStyle(color = Color.White, fontSize = 22.sp))
                        }
                    }
                    if (musicVisible) {
                        BasicText(
                            text = "$title — $artist",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(color = Color.White, fontSize = 14.sp)
                        )
                        Row(
                            modifier = Modifier.width(200.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BasicText(
                                text = "⏮",
                                modifier = Modifier.clickable {
                                    mediaController?.transportControls?.skipToPrevious()
                                },
                                style = TextStyle(color = Color.White, fontSize = 26.sp)
                            )
                            BasicText(
                                text = if (playing) "⏸" else "▶",
                                modifier = Modifier.clickable {
                                    if (playing) mediaController?.transportControls?.pause()
                                    else mediaController?.transportControls?.play()
                                },
                                style = TextStyle(color = Color.White, fontSize = 26.sp)
                            )
                            BasicText(
                                text = "⏭",
                                modifier = Modifier.clickable {
                                    mediaController?.transportControls?.skipToNext()
                                },
                                style = TextStyle(color = Color.White, fontSize = 26.sp)
                            )
                        }
                    }
                }
            } else {
                Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
) {
    BasicText(
        if (showClock) time else "",
        style = TextStyle(color = Color.White, fontSize = 13.sp)
    )
    BasicText(
        if (showMusic && playing) "♪" else "",
        style = TextStyle(color = Color.White, fontSize = 13.sp)
    )
    BasicText(
        if (showBattery) "$battery%" else "",
        style = TextStyle(color = Color.White, fontSize = 13.sp)
    )
                }
            }
        }
    }

    override fun onDestroy() {
        overlayView?.let { windowManager.removeView(it) }
        overlayView = null
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        super.onDestroy()
    }
}
