package com.soundtrack.music

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soundtrack.music.ui.AppSheet
import com.soundtrack.music.ui.DownloadsSheet
import com.soundtrack.music.ui.HistorySheet
import com.soundtrack.music.ui.HomeScreen
import com.soundtrack.music.ui.MainViewModel
import com.soundtrack.music.ui.MiniPlayer
import com.soundtrack.music.ui.NowPlayingSheet
import com.soundtrack.music.ui.QueueSheet
import com.soundtrack.music.ui.SettingsSheet
import com.soundtrack.music.ui.theme.Bg
import com.soundtrack.music.ui.theme.Cream
import com.soundtrack.music.ui.theme.GoldLight
import com.soundtrack.music.ui.theme.PanelElevated
import com.soundtrack.music.ui.theme.SoundtrackTheme

class MainActivity : ComponentActivity() {
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { /* Denied notifications simply mean silent background updates. */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Fresh light theme: dark system-bar icons over the mist background.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        requestRuntimePermissions()
        setContent {
            SoundtrackTheme {
                AppRoot()
            }
        }
    }

    private fun requestRuntimePermissions() {
        val needed = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
        if (needed.isNotEmpty()) runCatching { permissionLauncher.launch(needed.toTypedArray()) }
    }
}

@Composable
fun AppRoot(vm: MainViewModel = viewModel()) {
    var sheet by rememberSaveable { mutableStateOf(AppSheet.NONE) }
    val player by vm.playerState.collectAsStateWithLifecycle()
    val snackbarHost = remember { SnackbarHostState() }

    // Surface player errors without blocking the sheet.
    LaunchedEffect(player.error) {
        val err = player.error
        if (err != null) {
            snackbarHost.showSnackbar(err)
            vm.playback.clearError()
        }
    }

    Box(Modifier.fillMaxSize().background(Bg)) {
        HomeScreen(
            vm = vm,
            onOpenSheet = { sheet = it },
            modifier = Modifier.fillMaxSize(),
        )

        val current = player.current
        if (current != null) {
            MiniPlayer(
                state = player,
                progress = vm.progress,
                onExpand = { sheet = AppSheet.NOW_PLAYING },
                onToggle = { vm.playback.toggle() },
                onNext = { vm.playback.next() },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                    .widthIn(max = 560.dp),
            )
        }

        SnackbarHost(
            hostState = snackbarHost,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (current != null) 92.dp else 16.dp, start = 16.dp, end = 16.dp),
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = PanelElevated,
                contentColor = Cream,
                actionColor = GoldLight,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
            )
        }
    }

    when (sheet) {
        AppSheet.NONE -> Unit
        AppSheet.NOW_PLAYING -> NowPlayingSheet(vm = vm, onDismiss = { sheet = AppSheet.NONE })
        AppSheet.QUEUE -> QueueSheet(vm = vm, onDismiss = { sheet = AppSheet.NONE })
        AppSheet.HISTORY -> HistorySheet(vm = vm, onDismiss = { sheet = AppSheet.NONE })
        AppSheet.DOWNLOADS -> DownloadsSheet(vm = vm, onDismiss = { sheet = AppSheet.NONE })
        AppSheet.SETTINGS -> SettingsSheet(vm = vm, onDismiss = { sheet = AppSheet.NONE })
    }
}
