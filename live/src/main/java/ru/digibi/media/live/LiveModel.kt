package ru.digibi.media.live

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.Date

internal const val ALL = "all"
internal const val FAVORITES = "favorites"

internal data class Playing(val channel: Channel, val programme: Programme? = null)

internal class LiveModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("live_tv", Context.MODE_PRIVATE)
    private val launcherMutex = Mutex()
    private var loadJob: Job? = null
    private var scheduleJob: Job? = null
    private var pendingChannel: String? = null

    var source by mutableStateOf(prefs.getString("source", DIGIBI_URL) ?: DIGIBI_URL)
        private set
    var favorites by mutableStateOf(runCatching {
        JSONArray(prefs.getString("favorites", "[]")).objects().map(Channel::fromJson)
    }.getOrDefault(emptyList()))
        private set
    var channels by mutableStateOf<List<Channel>>(emptyList())
        private set
    var category by mutableStateOf(ALL)
        private set
    var selected by mutableStateOf<Channel?>(null)
        private set
    var playing by mutableStateOf<Playing?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf(false)
        private set
    var homeMessage by mutableStateOf("")
        private set
    var homeRowRequest by mutableStateOf<Long?>(null)
        private set

    var scheduleChannel by mutableStateOf<Channel?>(null)
        private set
    var schedule by mutableStateOf<Schedule?>(null)
        private set
    var scheduleLoading by mutableStateOf(false)
        private set
    var scheduleError by mutableStateOf(false)
        private set
    var today by mutableStateOf("")
        private set
    var requestedDate by mutableStateOf("")
        private set

    val visibleChannels: List<Channel> get() = when (category) {
        FAVORITES -> favorites
        ALL -> channels
        else -> channels.filter { "group:${it.group}" == category }
    }

    init {
        load()
        if (favorites.isNotEmpty()) publishFavorites()
    }

    fun changeSource(value: String) {
        if (source != value) {
            source = value
            prefs.edit().putString("source", value).apply()
            channels = emptyList()
            selectCategory(ALL)
        }
        load()
    }

    fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            loading = true
            error = false
            val url = source
            try {
                channels = withContext(Dispatchers.IO) { Catalog.load(url) }
                if (category.startsWith("group:") && visibleChannels.isEmpty()) category = ALL
                selected = visibleChannels.firstOrNull { it.id == selected?.id } ?: visibleChannels.firstOrNull()
                val latest = channels.associateBy(Channel::id)
                val refreshed = favorites.map { latest[it.id] ?: it }
                if (refreshed != favorites) saveFavorites(refreshed)
                pendingChannel?.let { id -> channels.firstOrNull { it.id == id }?.let(::play) }
                pendingChannel = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w("LiveCatalog", "Could not load catalog", failure)
                error = true
            }
            loading = false
        }
    }

    fun selectCategory(value: String) {
        category = value
        selected = visibleChannels.firstOrNull { it.id == selected?.id } ?: visibleChannels.firstOrNull()
    }

    fun select(channel: Channel) { selected = channel }

    fun openFromHome(id: String?) {
        if (id == null) return
        val channel = (favorites + channels).firstOrNull { it.id == id }
        if (channel != null) play(channel) else if (loading) pendingChannel = id
    }

    fun play(channel: Channel, programme: Programme? = null) {
        if (programme?.archiveUrl.isNullOrBlank() && channel.url.isBlank()) return
        selected = channel
        playing = Playing(channel, programme)
    }

    fun stop() { playing = null }

    fun stepChannel(delta: Int) {
        val current = playing?.channel ?: return
        val available = visibleChannels.filter { it.url.isNotBlank() }
        if (available.isEmpty()) return
        val index = available.indexOfFirst { it.id == current.id }
        val next = if (index < 0) 0 else (index + delta + available.size) % available.size
        play(available[next])
    }

    fun toggleFavorite(channel: Channel) {
        val updated = if (favorites.any { it.id == channel.id }) favorites.filterNot { it.id == channel.id }
            else favorites + channel
        saveFavorites(updated)
        if (category == FAVORITES && visibleChannels.none { it.id == selected?.id }) {
            selected = visibleChannels.firstOrNull()
        }
    }

    private fun saveFavorites(updated: List<Channel>) {
        favorites = updated
        prefs.edit().putString("favorites", JSONArray(updated.map(Channel::toJson)).toString()).apply()
        publishFavorites()
    }

    fun publishFavorites(explicit: Boolean = false) {
        if (explicit) prefs.edit().putBoolean("favorites_shortcut", true).apply()
        viewModelScope.launch {
            val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            val channelId = launcherMutex.withLock {
                val snapshot = favorites
                withContext(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    if (prefs.getBoolean("favorites_shortcut", false)) {
                        val component = ComponentName(app.packageName, "${app.packageName}.FavoritesLauncher")
                        val enabled = if (snapshot.isEmpty()) PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                            else PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        if (app.packageManager.getComponentEnabledSetting(component) != enabled) {
                            app.packageManager.setComponentEnabledSetting(component, enabled, PackageManager.DONT_KILL_APP)
                        }
                    }
                    if (!supported) null else runCatching {
                        HomeFavorites(app).sync(snapshot)
                    }.onFailure { Log.w("LiveFavorites", "Launcher did not accept the row", it) }.getOrNull()
                }
            }
            if (explicit) {
                homeMessage = "Ярлык «Избранное ТВ» добавлен"
                homeRowRequest = channelId
            }
        }
    }

    fun clearHomeMessage() { homeMessage = "" }
    fun consumeHomeRowRequest() { homeRowRequest = null }
    fun approveHomeRow() { homeMessage = "Ряд избранного добавлен" }

    fun openSchedule(channel: Channel) {
        today = epgTimeFormat("yyyy-MM-dd").format(Date())
        scheduleChannel = channel
        loadSchedule(today)
    }

    fun selectScheduleDate(date: String) {
        if (date != requestedDate) loadSchedule(date, followFocus = true)
    }

    fun loadSchedule(date: String, followFocus: Boolean = false) {
        val channel = scheduleChannel ?: return
        scheduleJob?.cancel()
        requestedDate = date
        schedule = null
        scheduleError = false
        scheduleLoading = true
        scheduleJob = viewModelScope.launch {
            try {
                if (followFocus) delay(150)
                val result = withContext(Dispatchers.IO) { Catalog.schedule(channel, date) }
                schedule = result
                requestedDate = result.date
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w("LiveCatalog", "Could not load EPG", failure)
                scheduleError = true
            }
            scheduleLoading = false
        }
    }

    fun closeSchedule() {
        scheduleJob?.cancel()
        scheduleChannel = null
    }
}
