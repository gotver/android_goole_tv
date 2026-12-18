package ru.digibi.media.live

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import java.util.Locale

private const val SEEK_STEP_MS = 10_000L

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun PlaybackScreen(playing: Playing, model: LiveModel) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val player = remember { ExoPlayer.Builder(context).build().apply { setAudioAttributes(AudioAttributes.DEFAULT, true) } }
    val controlsFocus = remember { FocusRequester() }
    val seekFocus = remember { FocusRequester() }
    val videoFocus = remember { FocusRequester() }
    var showControls by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var playbackState by remember { mutableIntStateOf(Player.STATE_IDLE) }
    var playingNow by remember { mutableStateOf(false) }
    val archive = remember(playing) { playing.programme?.let { ArchiveTimeline(it, System.currentTimeMillis() / 1000) } }
    var elapsedMs by remember(archive) { mutableLongStateOf(0L) }
    val channel = playing.channel
    val favorite = model.favorites.any { it.id == channel.id }

    fun seekTo(ms: Long) {
        val timeline = archive ?: return
        if (failed || player.mediaItemCount != timeline.segments.size) return
        val target = timeline.locate(ms)
        player.seekTo(target.fileIndex, target.positionMs)
        elapsedMs = timeline.elapsed(target.fileIndex, target.positionMs)
        interaction++
    }

    fun seekBy(ms: Long) {
        val timeline = archive ?: return
        seekTo(timeline.elapsed(player.currentMediaItemIndex, player.currentPosition) + ms)
    }

    DisposableEffect(player, lifecycle) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { playbackState = state }
            override fun onIsPlayingChanged(isPlaying: Boolean) { playingNow = isPlaying }
            override fun onPlayerError(error: PlaybackException) {
                Log.w("LivePlayer", "Playback failed: ${error.errorCodeName}", error)
                failed = true
                showControls = true
            }
        }
        var resume = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                resume = player.playWhenReady
                player.pause()
            } else if (event == Lifecycle.Event.ON_RESUME && resume) {
                player.play()
                resume = false
            }
        }
        lifecycle.addObserver(observer)
        player.addListener(listener)
        onDispose {
            lifecycle.removeObserver(observer)
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(playing) {
        failed = false
        showControls = true
        player.setMediaItems(mediaItems(channel, archive))
        player.prepare()
        player.playWhenReady = true
    }
    LaunchedEffect(showControls, archive != null) {
        withFrameNanos { }
        when {
            !showControls -> videoFocus.requestFocus()
            archive != null -> seekFocus.requestFocus()
            else -> controlsFocus.requestFocus()
        }
    }
    LaunchedEffect(archive, showControls) {
        if (archive == null || !showControls) return@LaunchedEffect
        while (true) {
            elapsedMs = archive.elapsed(player.currentMediaItemIndex, player.currentPosition)
            delay(250)
        }
    }
    LaunchedEffect(showControls, playingNow, interaction, model.scheduleChannel) {
        if (showControls && playingNow && model.scheduleChannel == null) {
            delay(5_000)
            showControls = false
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (event.key == Key.MediaPlayPause) {
                    if (player.isPlaying) player.pause() else player.play()
                    showControls = true
                    return@onPreviewKeyEvent true
                }
                interaction++
                if (archive != null && (event.key == Key.MediaRewind || event.key == Key.MediaFastForward ||
                        (!showControls && (event.key == Key.DirectionLeft || event.key == Key.DirectionRight)))) {
                    val backward = event.key == Key.MediaRewind || event.key == Key.DirectionLeft
                    seekBy(if (backward) -SEEK_STEP_MS else SEEK_STEP_MS)
                    showControls = true
                    return@onPreviewKeyEvent true
                }
                if (!showControls && event.key in listOf(Key.DirectionCenter, Key.Enter, Key.DirectionUp,
                        Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)) {
                    showControls = true
                    true
                } else false
            },
    ) {
        AndroidView(
            factory = { ctx -> PlayerView(ctx).apply {
                useController = false
                isFocusable = false
                descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                setKeepContentOnPlayerReset(false)
                this.player = player
            } },
            update = { it.keepScreenOn = playingNow || playbackState == Player.STATE_BUFFERING },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )
        if (!showControls) Box(Modifier.fillMaxSize().focusRequester(videoFocus).focusable())
        if (showControls) {
            val archiveControls = if (archive != null) archiveButtonColors() else null
            val archivePrimary = if (archive != null) archiveButtonColors(primary = true) else null
            val scrim = if (archive != null) {
                Brush.verticalGradient(0f to Color.Transparent, .23f to Background.copy(alpha = .84f), 1f to Background)
            } else {
                Brush.verticalGradient(listOf(Color.Transparent, Background.copy(alpha = .91f), Background))
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(scrim)
                    .padding(start = 38.dp, end = 38.dp, top = 33.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(playing.programme?.name ?: channel.name, color = Ink, fontSize = 29.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (failed) Text("Не удалось воспроизвести поток", color = Color(0xFFFFBEA8), fontSize = 15.sp)
                else if (playbackState == Player.STATE_ENDED) Text("Запись завершилась", color = Muted, fontSize = 15.sp)
                if (archive != null) {
                    ArchiveProgress(elapsedMs, archive.durationMs, Modifier.focusRequester(seekFocus), ::seekBy, ::seekTo)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TvButton("‹  Каналы", colors = archiveControls, onClick = model::stop)
                    TvButton(
                        when {
                            failed -> "Повторить"
                            playbackState == Player.STATE_ENDED -> "Сначала"
                            playingNow -> "Пауза"
                            else -> "Смотреть"
                        }, Modifier.focusRequester(controlsFocus), highlighted = true, colors = archivePrimary,
                    ) {
                        interaction++
                        when {
                            failed -> { failed = false; player.prepare(); player.play() }
                            playbackState == Player.STATE_ENDED -> { player.seekToDefaultPosition(0); player.play() }
                            player.isPlaying -> player.pause()
                            else -> player.play()
                        }
                    }
                    TvButton(if (favorite) "★  В избранном" else "☆  В избранное", colors = archiveControls) {
                        model.toggleFavorite(channel)
                    }
                    if (channel.epgId != 0L) TvButton("Программа", colors = archiveControls) { model.openSchedule(channel) }
                    Spacer(Modifier.weight(1f))
                    if (archive == null) {
                        TvButton("Пред.") { interaction++; model.stepChannel(-1) }
                        TvButton("След.") { interaction++; model.stepChannel(1) }
                    } else {
                        TvButton("−10 сек", enabled = !failed, colors = archiveControls) { seekBy(-SEEK_STEP_MS) }
                        TvButton("+10 сек", enabled = !failed, colors = archiveControls) { seekBy(SEEK_STEP_MS) }
                    }
                }
            }
        }
    }
}

@Composable
private fun archiveButtonColors(primary: Boolean = false) = ButtonDefaults.colors(
    containerColor = if (primary) PanelSelected else PanelRaised,
    contentColor = Ink,
    focusedContainerColor = Color(0xFF155C85),
    focusedContentColor = Ink,
    pressedContainerColor = PanelSelected,
    pressedContentColor = Ink,
)

@Composable
private fun ArchiveProgress(
    elapsedMs: Long, durationMs: Long, modifier: Modifier, seekBy: (Long) -> Unit, seekTo: (Long) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> seekBy(-SEEK_STEP_MS)
                    Key.DirectionRight -> seekBy(SEEK_STEP_MS)
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
            .semantics {
                contentDescription = "Перемотка записи"
                progressBarRangeInfo = ProgressBarRangeInfo(elapsedMs.toFloat(), 0f..durationMs.toFloat())
                setProgress { seekTo(it.toLong()); true }
            }
            .focusable()
            .border(2.dp, if (focused) AccentLight else Color.Transparent, shape)
            .background(Panel.copy(alpha = .75f), shape).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(5.dp).background(Muted.copy(alpha = .30f), shape)) {
            Box(Modifier.fillMaxWidth(elapsedMs.toFloat() / durationMs).height(5.dp).background(AccentLight, shape))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(playbackTime(elapsedMs), color = Ink, fontSize = 12.sp)
            Text("← / →  10 сек", color = Muted, fontSize = 12.sp)
            Text(playbackTime(durationMs), color = Ink, fontSize = 12.sp)
        }
    }
}

private fun playbackTime(milliseconds: Long): String {
    val seconds = milliseconds / 1000
    return if (seconds >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    else String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)
}

private fun mediaItems(channel: Channel, archive: ArchiveTimeline?): List<MediaItem> {
    if (archive == null) {
        val item = MediaItem.Builder().setMediaId(channel.id).setUri(channel.url)
        if (channel.hls) item.setMimeType(MimeTypes.APPLICATION_M3U8)
        return listOf(item.build())
    }
    return archive.segments.map { segment ->
        MediaItem.Builder().setUri(segment.url)
            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(segment.fileOffsetMs)
                .setEndPositionMs(segment.fileOffsetMs + segment.durationMs).build())
            .build()
    }
}
