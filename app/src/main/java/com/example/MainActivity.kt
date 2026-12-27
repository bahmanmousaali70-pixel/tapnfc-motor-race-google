package com.example.game

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.game.audio.EngineAudio
import com.example.game.gl.GameRenderer
import com.example.game.gl.MotoSurfaceView
import com.example.game.model.GameMode
import com.example.game.model.GamePhase
import com.example.game.model.GraphicsQuality
import com.example.game.model.HudState
import com.example.game.ui.GameHudOverlay
import com.example.game.ui.MainMenuOverlay
import com.example.game.ui.PauseOverlay
import com.example.game.ui.RaceFinishedOverlay
import com.example.game.ui.SettingsOverlay
import com.example.ui.theme.SunsetMotoTheme
import com.example.game.world.RoadNetwork

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hideSystemBars()

        val prefs = getSharedPreferences("sunset_moto_prefs", Context.MODE_PRIVATE)
        val savedQualityKey = prefs.getString("quality", GraphicsQuality.MEDIUM.storageKey)
        val initialQuality = GraphicsQuality.entries.firstOrNull { it.storageKey == savedQualityKey }
            ?: GraphicsQuality.MEDIUM
        val initialSound = prefs.getBoolean("sound_enabled", true)

        setContent {
            SunsetMotoTheme {
                val roadNetwork = remember { RoadNetwork() }
                val engineAudio = remember { EngineAudio() }
                var hudState by remember { mutableStateOf(HudState(quality = initialQuality, soundEnabled = initialSound)) }
                var showSettings by remember { mutableStateOf(false) }

                val renderer = remember {
                    GameRenderer(
                        assetManager = assets,
                        roadNetwork = roadNetwork,
                        engineAudio = engineAudio,
                        initialQuality = initialQuality,
                        initialSoundEnabled = initialSound,
                        onHudUpdate = { snapshot ->
                            runOnUiThread { hudState = snapshot }
                        },
                    )
                }

                val glView = remember { MotoSurfaceView(this@MainActivity, renderer) }

                // Manage OpenGL & procedural audio lifecycle cleanly
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    engineAudio.start()
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> {
                                hideSystemBars()
                                glView.onResume()
                            }
                            Lifecycle.Event.ON_PAUSE -> {
                                engineAudio.active = false
                                glView.onPause()
                            }
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                        engineAudio.release()
                        renderer.release()
                    }
                }

                // Back button navigation
                BackHandler(enabled = showSettings || hudState.phase != GamePhase.MAIN_MENU) {
                    when {
                        showSettings -> showSettings = false
                        hudState.phase == GamePhase.PLAYING || hudState.phase == GamePhase.COUNTDOWN ->
                            renderer.requestPause(true)
                        hudState.phase == GamePhase.PAUSED ->
                            renderer.requestPause(false)
                        hudState.phase == GamePhase.FINISHED ->
                            renderer.requestReturnToMenu()
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    // Fullscreen live 3D OpenGL ES 3.0 viewport (stays visible behind menu!)
                    AndroidView(
                        factory = { glView },
                        modifier = Modifier.fillMaxSize(),
                    )

                    when (hudState.phase) {
                        GamePhase.MAIN_MENU -> {
                            MainMenuOverlay(
                                hud = hudState,
                                onStartRace = { renderer.requestStartGame(GameMode.RACE) },
                                onStartFreeRoam = { renderer.requestStartGame(GameMode.FREE_ROAM) },
                                onOpenSettings = { showSettings = true },
                            )
                        }
                        GamePhase.COUNTDOWN, GamePhase.PLAYING -> {
                            GameHudOverlay(
                                roadNetwork = roadNetwork,
                                hud = hudState,
                                onInputChanged = { renderer.input = it },
                                onCycleCamera = { renderer.requestCycleCamera() },
                                onToggleMute = {
                                    val next = !hudState.soundEnabled
                                    prefs.edit().putBoolean("sound_enabled", next).apply()
                                    renderer.requestSetSound(next)
                                },
                                onPause = { renderer.requestPause(true) },
                            )
                        }
                        GamePhase.PAUSED -> {
                            GameHudOverlay(
                                roadNetwork = roadNetwork,
                                hud = hudState,
                                onInputChanged = { },
                                onCycleCamera = { renderer.requestCycleCamera() },
                                onToggleMute = { },
                                onPause = { },
                            )
                            PauseOverlay(
                                hud = hudState,
                                onResume = { renderer.requestPause(false) },
                                onRestart = { renderer.requestRestart() },
                                onOpenSettings = { showSettings = true },
                                onMainMenu = { renderer.requestReturnToMenu() },
                            )
                        }
                        GamePhase.FINISHED -> {
                            RaceFinishedOverlay(
                                hud = hudState,
                                onRestart = { renderer.requestRestart() },
                                onMainMenu = { renderer.requestReturnToMenu() },
                            )
                        }
                    }

                    if (showSettings) {
                        SettingsOverlay(
                            quality = hudState.quality,
                            soundEnabled = hudState.soundEnabled,
                            onSelectQuality = { q ->
                                prefs.edit().putString("quality", q.storageKey).apply()
                                renderer.requestSetQuality(q)
                            },
                            onToggleSound = { enabled ->
                                prefs.edit().putBoolean("sound_enabled", enabled).apply()
                                renderer.requestSetSound(enabled)
                            },
                            onClose = { showSettings = false },
                        )
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
