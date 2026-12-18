package ru.digibi.media.live

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun Modal(title: String, close: () -> Unit, width: Dp = 640.dp, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.width(width).background(Panel, RoundedCornerShape(23.dp)).padding(23.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                TvButton("Закрыть", onClick = close)
            }
            content()
        }
    }
}

@Composable
internal fun CategoryDialog(model: LiveModel, close: () -> Unit) {
    val groups = model.channels.groupingBy(Channel::group).eachCount()
    val choices = listOf(ALL to model.channels.size, FAVORITES to model.favorites.size) +
        groups.map { (name, count) -> "group:$name" to count }
    val entry = remember { FocusRequester() }
    Modal("Категории", close) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3), modifier = Modifier.heightIn(max = 330.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(4.dp),
        ) {
            items(choices, key = { it.first }) { (key, count) ->
                val selected = key == model.category
                Surface(
                    onClick = { model.selectCategory(key); close() },
                    modifier = Modifier.height(58.dp).then(if (key == ALL) Modifier.focusRequester(entry) else Modifier),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (selected) PanelSelected else PanelRaised,
                        focusedContainerColor = PanelSelected, contentColor = Ink, focusedContentColor = Ink,
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(BorderStroke(1.dp, if (selected) AccentLight else CatalogOutline)),
                        focusedBorder = Border(BorderStroke(2.dp, AccentLight)),
                    ),
                ) {
                    Row(
                        Modifier.fillMaxSize().padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(categoryName(key), Modifier.weight(1f), fontSize = 14.sp, lineHeight = 17.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(count.toString(), color = Muted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { withFrameNanos { }; entry.requestFocus() }
}

@Composable
internal fun SourceDialog(current: String, close: () -> Unit, change: (String) -> Unit) {
    var url by rememberSaveable { mutableStateOf(if (current == DIGIBI_URL) "" else current) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val entry = remember { FocusRequester() }
    val submit = {
        val value = url.trim()
        if (isWebUrl(value)) {
            keyboard?.hide()
            change(value)
        } else {
            invalid = true
        }
    }
    Modal("Плейлист", close) {
        Text(if (current == DIGIBI_URL) "Сейчас выбран каталог Дигиби ТВ" else "Сейчас подключён свой плейлист",
            color = Muted, fontSize = 14.sp)
        Text("Ссылка на M3U или M3U8", color = Ink, fontSize = 14.sp)
        BasicTextField(
            value = url, onValueChange = { url = it; invalid = false }, singleLine = true,
            modifier = Modifier.fillMaxWidth().background(Background, RoundedCornerShape(10.dp))
                .padding(13.dp).semantics { contentDescription = "Ссылка на плейлист" },
            textStyle = TextStyle(color = Ink, fontSize = 15.sp), cursorBrush = SolidColor(Accent),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            decorationBox = { field ->
                Box {
                    if (url.isEmpty()) Text("https://…", color = Muted, fontSize = 15.sp)
                    field()
                }
            },
        )
        if (invalid) Text("Введите действительный HTTP- или HTTPS-адрес", color = Color(0xFFFFBEA8), fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvButton("Загрузить плейлист", Modifier.focusRequester(entry), highlighted = true, onClick = submit)
            TvButton("Использовать Дигиби ТВ") { change(DIGIBI_URL) }
        }
    }
    LaunchedEffect(Unit) { withFrameNanos { }; entry.requestFocus() }
}

@Composable
internal fun ScheduleDialog(channel: Channel, model: LiveModel) {
    val date = model.requestedDate
    val days = remember(model.today) { scheduleDays(model.today) }
    val selected = days.firstOrNull { it.date == date } ?: days.first()
    val dayFocus = remember(days) { days.associate { it.date to FocusRequester() } }
    val programmesEntry = remember { FocusRequester() }
    val programmes = model.schedule?.programmes.orEmpty()
    val canEnterProgrammes = programmes.isNotEmpty() || model.scheduleError
    val hasCurrentProgramme = date == model.today && programmes.any(Programme::current)
    var focusCurrentOnOpen by remember(channel.id) { mutableStateOf(true) }
    val daysState = rememberLazyListState(initialFirstVisibleItemIndex = (days.indexOf(selected) - 2).coerceAtLeast(0))

    Modal(channel.name, model::closeSchedule, width = 770.dp) {
        Row(Modifier.fillMaxWidth().height(358.dp), horizontalArrangement = Arrangement.spacedBy(19.dp)) {
            LazyColumn(
                Modifier.width(194.dp).fillMaxHeight().clip(RoundedCornerShape(13.dp)).background(Background),
                state = daysState, contentPadding = PaddingValues(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(days, key = ScheduleDay::date) { day ->
                    val active = day == selected
                    Surface(
                        onClick = {
                            model.selectScheduleDate(day.date)
                            if (active && canEnterProgrammes) programmesEntry.requestFocus()
                        },
                        modifier = Modifier.fillMaxWidth().height(42.dp)
                            .focusRequester(dayFocus.getValue(day.date))
                            .focusProperties { right = if (active && canEnterProgrammes) programmesEntry else FocusRequester.Cancel }
                            .onFocusChanged {
                                if (it.isFocused) {
                                    if (!active) focusCurrentOnOpen = false
                                    model.selectScheduleDate(day.date)
                                }
                            },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(9.dp)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (active) PanelSelected else Background, focusedContainerColor = AccentLight,
                            contentColor = if (active) AccentLight else Ink, focusedContentColor = OnAccent,
                        ),
                    ) {
                        Row(Modifier.fillMaxHeight().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(day.label, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(day.shortDate, fontSize = 13.sp)
                        }
                    }
                }
            }
            key(date) {
                ScheduleProgrammes(channel, selected, programmes, programmesEntry, dayFocus.getValue(selected.date), model)
            }
        }
        LaunchedEffect(Unit) {
            withFrameNanos { }
            if (!hasCurrentProgramme) dayFocus.getValue(selected.date).requestFocus()
        }
        LaunchedEffect(model.scheduleLoading, hasCurrentProgramme) {
            if (!focusCurrentOnOpen || model.scheduleLoading) return@LaunchedEffect
            if (hasCurrentProgramme) {
                withFrameNanos { }
                if (focusCurrentOnOpen) programmesEntry.requestFocus()
            }
            focusCurrentOnOpen = false
        }
    }
}

@Composable
private fun ScheduleProgrammes(
    channel: Channel, day: ScheduleDay, programmes: List<Programme>, entry: FocusRequester,
    selectedDay: FocusRequester, model: LiveModel,
) {
    var detail by remember { mutableStateOf<Programme?>(null) }
    val timeFormat = remember { epgTimeFormat("HH:mm") }
    Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${day.label} · ${day.shortDate}", Modifier.weight(1f), color = Ink,
                fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            if (channel.archiveHours > 0) Text("Архив ${channel.archiveHours} ч", color = Muted, fontSize = 12.sp)
        }
        when {
            model.scheduleLoading -> Text("Загружаем программу…", color = Muted)
            model.scheduleError -> {
                Text("Не удалось загрузить программу", color = Muted)
                TvButton("Повторить", Modifier.focusRequester(entry).focusProperties { left = selectedDay }) {
                    model.loadSchedule(day.date)
                    selectedDay.requestFocus()
                }
            }
            programmes.isEmpty() -> Text("На этот день нет программы", color = Muted)
            else -> {
                val currentIndex = if (day.date == model.today) programmes.indexOfLast(Programme::current) else -1
                val programmesState = rememberLazyListState(initialFirstVisibleItemIndex = currentIndex.coerceAtLeast(0))
                val entryIndex by remember(programmesState, currentIndex) {
                    derivedStateOf {
                        if (programmesState.layoutInfo.visibleItemsInfo.any { it.index == currentIndex }) currentIndex
                        else programmesState.firstVisibleItemIndex
                    }
                }
                LazyColumn(Modifier.fillMaxWidth().weight(1f), state = programmesState, verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(3.dp)) {
                    itemsIndexed(programmes, key = { _, programme -> programme.id }) { index, programme ->
                        Surface(
                            onClick = {
                                if (programme.archiveUrl.isNotBlank()) {
                                    model.closeSchedule()
                                    model.play(channel, programme)
                                } else detail = programme
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 41.dp)
                                .then(if (index == entryIndex) Modifier.focusRequester(entry) else Modifier)
                                .focusProperties { left = selectedDay },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(9.dp)),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                            border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.dp, AccentLight))),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = if (programme.current) PanelSelected else PanelRaised,
                                focusedContainerColor = PanelSelected, contentColor = Ink, focusedContentColor = Ink,
                                pressedContainerColor = PanelSelected, pressedContentColor = Ink,
                            ),
                        ) {
                            Row(Modifier.padding(horizontal = 11.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(timeFormat.format(Date(programme.startsAt * 1000)), Modifier.width(54.dp),
                                    fontSize = 13.sp, color = if (programme.current) AccentLight else Muted)
                                Text(programme.name, Modifier.weight(1f), fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.width(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (programme.current) Text("В эфире", color = AccentLight, fontSize = 12.sp)
                                    if (programme.archiveUrl.isNotBlank()) Text("▶  Запись", color = AccentLight, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
                detail?.description?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = Muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private data class ScheduleDay(val date: String, val label: String, val shortDate: String)

private fun scheduleDays(today: String): List<ScheduleDay> {
    val iso = wallClockFormat("yyyy-MM-dd")
    val short = wallClockFormat("dd.MM")
    val weekday = SimpleDateFormat("EEEE", Locale.forLanguageTag("ru-RU")).apply { timeZone = iso.timeZone }
    return (-7..7).map { offset ->
        val date = shiftDate(today, offset)
        val parsed = requireNotNull(iso.parse(date))
        val label = when (offset) {
            -1 -> "Вчера"
            0 -> "Сегодня"
            1 -> "Завтра"
            else -> weekday.format(parsed).replaceFirstChar(Char::titlecase)
        }
        ScheduleDay(date, label, short.format(parsed))
    }
}
