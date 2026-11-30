package com.screentalk.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.screentalk.appContainer
import com.screentalk.core.SystemStatus
import com.screentalk.data.chat.Chat
import com.screentalk.data.chat.ChatRepository
import com.screentalk.data.chat.ChatSummary
import com.screentalk.data.settings.SettingsRepository
import java.util.Calendar
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Headings the chat list is grouped under. */
enum class DayGroup { TODAY, YESTERDAY, EARLIER, RESULTS }

/** Steps still needed before Jarvis works. */
enum class SetupStep { API_KEY, MICROPHONE, SCREEN_ACCESS }

data class HomeUiState(
    val groups: List<Pair<DayGroup, List<ChatSummary>>> = emptyList(),
    /** The newest chats, for the side menu. */
    val recent: List<ChatSummary> = emptyList(),
    /** The user's name, for the profile avatar. */
    val profileName: String = "",
    val hasChats: Boolean = false,
    val noResults: Boolean = false,
    val setupMissing: List<SetupStep> = emptyList(),
    val wakeLabel: String? = null
)

/** The chat list: grouping by day, search across all messages, delete with undo, setup checklist. */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val chats: ChatRepository,
    private val settings: SettingsRepository,
    private val status: SystemStatus,
    io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis
) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val setup = MutableStateFlow(HomeUiState())

    private val results = combine(chats.chats, _query.debounce { if (it.isBlank()) 0 else SEARCH_DEBOUNCE_MS }) { all, q ->
        all to (if (q.isBlank()) null else chats.search(q))
    }.flowOn(io)

    val uiState: StateFlow<HomeUiState> = combine(results, setup) { (all, found), s ->
        s.copy(
            hasChats = all.isNotEmpty(),
            recent = all.take(RECENT_COUNT),
            groups = if (found ==
                null
            ) {
                groupByDay(all, now())
            } else {
                listOfNotNull(found.takeIf { it.isNotEmpty() }?.let { DayGroup.RESULTS to it })
            },
            noResults = found != null && found.isEmpty()
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), HomeUiState())

    fun onQueryChange(q: String) {
        _query.value = q
    }

    /** Re-check permissions and settings (call when the screen resumes). */
    fun refresh() {
        setup.value = HomeUiState(
            setupMissing = buildList {
                if (settings.activeKey().isBlank()) add(SetupStep.API_KEY)
                if (!status.micGranted()) add(SetupStep.MICROPHONE)
                if (!status.screenAccessOn()) add(SetupStep.SCREEN_ACCESS)
            },
            wakeLabel = settings.wakeLabel.takeIf { settings.wakeEnabled },
            profileName = settings.userName
        )
    }

    /** Deletes a chat; returns it so the deletion can be undone with [restore]. */
    fun delete(id: String): Chat? = chats.load(id).also { chats.delete(id) }

    fun restore(chat: Chat) = chats.save(chat)

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 250L
        const val RECENT_COUNT = 8
        private const val STOP_TIMEOUT_MS = 5_000L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val c = this[APPLICATION_KEY]!!.appContainer
                HomeViewModel(c.chats, c.settings, c.systemStatus)
            }
        }

        /** Groups chats (newest first) under Today / Yesterday / Earlier. */
        fun groupByDay(chats: List<ChatSummary>, now: Long): List<Pair<DayGroup, List<ChatSummary>>> =
            chats.groupBy { dayGroup(it.updated, now) }.toList()

        fun dayGroup(time: Long, now: Long): DayGroup {
            val day = Calendar.getInstance().apply { timeInMillis = time }
            val today = Calendar.getInstance().apply { timeInMillis = now }
            if (sameDay(day, today)) return DayGroup.TODAY
            today.add(Calendar.DAY_OF_YEAR, -1)
            return if (sameDay(day, today)) DayGroup.YESTERDAY else DayGroup.EARLIER
        }

        private fun sameDay(a: Calendar, b: Calendar) =
            a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    }
}
