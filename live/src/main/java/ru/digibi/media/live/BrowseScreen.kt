package ru.digibi.media.live

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonColors
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.SubcomposeAsyncImage

@Composable
internal fun BrowseScreen(model: LiveModel, homeNavigation: Int, openCategories: () -> Unit, openSource: () -> Unit) {
    val visible = model.visibleChannels
    val category = model.category
    val current = model.selected?.takeIf { selected -> visible.any { it.id == selected.id } } ?: visible.firstOrNull()
    val favorites = remember(model.favorites) { model.favorites.mapTo(mutableSetOf(), Channel::id) }
    Column(
        Modifier.fillMaxSize().drawBehind {
            drawRect(Background)
            drawRect(Brush.radialGradient(
                0f to Accent.copy(alpha = .80f),
                .10f to Accent.copy(alpha = .46f),
                .32f to Color.Transparent,
                center = Offset.Zero, radius = size.maxDimension,
            ))
        }
            .padding(horizontal = 37.dp, vertical = 17.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Brand()
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                TvButton("Категории ▾", onClick = openCategories)
                TvButton("Избранное", highlighted = category == FAVORITES) {
                    model.selectCategory(if (category == FAVORITES) ALL else FAVORITES)
                }
                TvButton("Плейлист", onClick = openSource)
            }
        }
        Spacer(Modifier.height(17.dp))
        if (current != null) {
            Featured(
                current, current.id in favorites,
                { model.play(current) }, { model.toggleFavorite(current) }, { model.openSchedule(current) },
            )
        }
        Spacer(Modifier.height(15.dp))
        Row(Modifier.fillMaxWidth().height(38.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(categoryName(category), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
            if (visible.isNotEmpty()) {
                Text(visible.size.toString(), Modifier.padding(start = 12.dp), color = Muted, fontSize = 14.sp)
            }
            if (category == FAVORITES && visible.isNotEmpty()) {
                TvButton("На главный экран", Modifier.padding(start = 14.dp)) { model.publishFavorites(explicit = true) }
            }
        }
        if (model.homeMessage.isNotEmpty()) {
            Text(model.homeMessage, color = Accent, fontSize = 14.sp, modifier = Modifier.padding(vertical = 5.dp))
            LaunchedEffect(model.homeMessage) {
                kotlinx.coroutines.delay(3600)
                model.clearHomeMessage()
            }
        }
        if (visible.isEmpty()) {
            EmptyCatalog(model, openSource)
        } else {
            key(category, homeNavigation, model.source) {
                val target = visible.indexOfFirst { it.id == current?.id }.coerceAtLeast(0)
                val initial = remember { target }
                val gridState = rememberLazyGridState(initialFirstVisibleItemIndex = (initial / 4) * 4)
                val entry = remember { FocusRequester() }
                LaunchedEffect(Unit) {
                    withFrameNanos { }
                    entry.requestFocus()
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4), state = gridState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                ) {
                    itemsIndexed(visible, key = { _, item -> item.id }) { index, channel ->
                        ChannelTile(
                            channel, channel.id in favorites,
                            Modifier.then(if (index == initial) Modifier.focusRequester(entry) else Modifier)
                                .onFocusChanged { if (it.isFocused) model.select(channel) },
                            { if (channel.url.isNotBlank()) model.play(channel) else if (channel.epgId > 0) model.openSchedule(channel) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Brand() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Image(painterResource(R.drawable.ic_live), null, Modifier.size(43.dp))
        Text("Дигиби ТВ", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
    }
}

@Composable
internal fun TvButton(
    title: String, modifier: Modifier = Modifier, highlighted: Boolean = false, enabled: Boolean = true,
    colors: ButtonColors? = null,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick, modifier = modifier, enabled = enabled,
        shape = ButtonDefaults.shape(RoundedCornerShape(12.dp)),
        scale = ButtonDefaults.scale(focusedScale = 1.045f),
        colors = colors ?: ButtonDefaults.colors(
            containerColor = if (highlighted) Accent else PanelRaised,
            contentColor = if (highlighted) OnAccent else Ink,
            focusedContainerColor = AccentLight,
            focusedContentColor = OnAccent,
        ),
    ) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun Featured(channel: Channel, favorite: Boolean, play: () -> Unit, toggle: () -> Unit, epg: () -> Unit) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(23.dp))
            .background(Brush.horizontalGradient(
                0f to Panel, .55f to Color(0xFF102C48), 1f to Color(0xFF074B80),
            )),
    ) {
        val artWidth = maxWidth * .35f
        Canvas(Modifier.fillMaxHeight().size(artWidth, 180.dp).align(Alignment.CenterEnd)) {
            val center = Offset(size.width * .53f, size.height * .54f)
            for (factor in listOf(.36f, .56f, .77f, 1.02f, 1.28f)) {
                drawCircle(AccentLight.copy(alpha = .13f / factor), size.height * factor, center, style = Stroke(1.dp.toPx()))
            }
        }
        Box(Modifier.align(Alignment.CenterEnd).size(artWidth, 132.dp).padding(end = 12.dp), contentAlignment = Alignment.Center) {
            ChannelArt(channel, Modifier.size(152.dp, 90.dp), labelSize = 43)
        }
        Column(Modifier.align(Alignment.CenterStart).fillMaxWidth(.68f).padding(start = 24.dp, end = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                if (channel.url.isNotBlank()) {
                    Box(Modifier.size(7.dp).clip(RoundedCornerShape(8.dp)).background(Accent))
                    Text("В эфире", color = AccentLight, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(channel.group + if (channel.number > 0) "  ·  № ${channel.number}" else "", color = Muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
            }
            Text(channel.name, Modifier.padding(top = 5.dp, bottom = 12.dp), color = Ink,
                fontSize = 37.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvButton("▶  Смотреть", highlighted = true, enabled = channel.url.isNotBlank(), onClick = play)
                TvButton(if (favorite) "★  В избранном" else "☆  В избранное", onClick = toggle)
                if (channel.epgId > 0) TvButton("Программа", onClick = epg)
            }
        }
    }
}

@Composable
internal fun ChannelArt(channel: Channel, modifier: Modifier, labelSize: Int) {
    Box(modifier.clip(RoundedCornerShape(13.dp)).background(Background), contentAlignment = Alignment.Center) {
        val initials = channel.name.split(Regex("\\s+")).filter { it.isNotBlank() }.take(2)
            .joinToString("") { it.take(1).uppercase() }
        if (channel.logo.isNotBlank()) {
            SubcomposeAsyncImage(
                model = channel.logo, contentDescription = null, modifier = Modifier.fillMaxSize().padding(8.dp),
                contentScale = ContentScale.Fit,
                loading = { Text(initials, color = Ink, fontSize = labelSize.sp, fontWeight = FontWeight.Bold) },
                error = { Text(initials, color = Ink, fontSize = labelSize.sp, fontWeight = FontWeight.Bold) },
            )
        } else {
            Text(initials, color = Ink, fontSize = labelSize.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ChannelTile(channel: Channel, favorite: Boolean, modifier: Modifier, play: () -> Unit) {
    Surface(
        onClick = play, modifier = modifier.fillMaxWidth().height(82.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.025f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Panel, focusedContainerColor = PanelSelected, contentColor = Ink, focusedContentColor = Ink,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, CatalogOutline)),
            focusedBorder = Border(BorderStroke(2.dp, AccentLight)),
        ),
    ) {
        Row(Modifier.fillMaxSize().padding(10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ChannelArt(channel, Modifier.size(54.dp), labelSize = 20)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(channel.name, fontSize = 14.sp, lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (channel.number > 0 || favorite) {
                    Text(listOfNotNull(channel.number.takeIf { it > 0 }?.let { "№ $it" }, "★".takeIf { favorite }).joinToString("  "),
                        color = if (favorite) AccentLight else Muted, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun EmptyCatalog(model: LiveModel, openSource: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 38.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val message = when {
            model.category == FAVORITES -> "Избранных каналов пока нет"
            model.loading -> "Загружаем каналы…"
            model.error -> "Не удалось загрузить каналы"
            else -> "В плейлисте нет каналов"
        }
        Text(message, fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        if (model.category == FAVORITES) {
            TvButton("Все каналы", highlighted = true) { model.selectCategory(ALL) }
        } else if (!model.loading) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton("Повторить", highlighted = true, onClick = model::load)
                TvButton("Выбрать плейлист", onClick = openSource)
            }
        }
    }
}

internal fun categoryName(category: String) = when (category) {
    ALL -> "Все каналы"
    FAVORITES -> "Избранное"
    else -> category.removePrefix("group:")
}
