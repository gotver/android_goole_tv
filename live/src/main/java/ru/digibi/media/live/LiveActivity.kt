package ru.digibi.media.live

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import androidx.tvprovider.media.tv.TvContractCompat

internal val Background = Color(0xFF000000)
internal val Panel = Color(0xFF101820)
internal val PanelRaised = Color(0xFF1E2933)
internal val PanelSelected = Color(0xFF0F4A72)
internal val CatalogOutline = Color(0xFF47565E)
internal val Ink = Color(0xFFFAFAFA)
internal val Muted = Color(0xFFADBED1)
internal val Accent = Color(0xFF0095FF)
internal val AccentLight = Color(0xFF6CC9FF)
internal val OnAccent = Color(0xFF031320)

class LiveActivity : ComponentActivity() {
    private val model: LiveModel by viewModels()
    private var homeNavigation by mutableIntStateOf(0)
    private val approveHomeRow = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) model.approveHomeRow()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Accent, onPrimary = OnAccent, surface = Panel, onSurface = Ink, background = Background,
            )) {
                var showCategories by rememberSaveable { mutableStateOf(false) }
                var showSource by rememberSaveable { mutableStateOf(false) }
                val homeRow = model.homeRowRequest
                LaunchedEffect(homeRow) {
                    if (homeRow != null) {
                        model.consumeHomeRowRequest()
                        try {
                            approveHomeRow.launch(Intent(TvContractCompat.ACTION_REQUEST_CHANNEL_BROWSABLE)
                                .putExtra(TvContractCompat.EXTRA_CHANNEL_ID, homeRow))
                        } catch (_: ActivityNotFoundException) {
                            // The launcher can still use the separate Favorites shortcut.
                        } catch (_: SecurityException) {
                            // Some launchers limit access to preview rows.
                        }
                    }
                }
                val playing = model.playing
                BackHandler(playing != null) { model.stop() }
                Box(Modifier.fillMaxSize().background(Background)) {
                    if (playing != null) {
                        PlaybackScreen(playing, model)
                    } else {
                        BrowseScreen(model, homeNavigation, { showCategories = true }, { showSource = true })
                    }
                    if (showCategories) CategoryDialog(model, { showCategories = false })
                    if (showSource) SourceDialog(model.source, { showSource = false }) {
                        model.changeSource(it)
                        showSource = false
                    }
                    model.scheduleChannel?.let { ScheduleDialog(it, model) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.component?.className == "$packageName.FavoritesLauncher") {
            model.stop()
            model.selectCategory(FAVORITES)
            homeNavigation++
            return
        }
        val uri = intent?.data ?: return
        if (intent.action != Intent.ACTION_VIEW || uri.scheme != "digibitv") return
        when (uri.authority) {
            "play" -> model.openFromHome(uri.pathSegments.singleOrNull())
            "favorites" -> {
                model.stop()
                model.selectCategory(FAVORITES)
                homeNavigation++
            }
        }
    }
}
