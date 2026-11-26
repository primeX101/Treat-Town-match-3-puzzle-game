package com.adityamathur.treattown.feature.meta.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.adityamathur.treattown.core.data.LevelRepository
import com.adityamathur.treattown.core.data.LevelSummary
import com.adityamathur.treattown.core.data.LivesStatus
import com.adityamathur.treattown.core.data.PlayerProgress
import com.adityamathur.treattown.core.data.PlayerRepository
import com.adityamathur.treattown.core.match3.Difficulty
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class NodeState { LOCKED, CURRENT, DONE }

data class MapNode(val id: Int, val difficulty: Difficulty, val stars: Int, val state: NodeState)

/** The four districts of the story, 30 levels each. */
enum class District(val firstLevel: Int) {
    BAKERY_STREET(1), CHOCOLATE_HARBOR(31), ICE_CREAM_PIER(61), FESTIVAL_SQUARE(91);

    companion object {
        fun of(level: Int): District = entries.last { level >= it.firstLevel }
    }
}

data class MapUiState(
    val loading: Boolean = true,
    val nodes: List<MapNode> = emptyList(),
    val currentLevel: Int = 1,
    val lives: LivesStatus? = null,
    val coins: Int = 0,
    val totalStars: Int = 0,
)

@HiltViewModel
class MapViewModel @Inject constructor(
    levels: LevelRepository,
    private val player: PlayerRepository,
) : ViewModel() {

    /** Ticks once a second so the lives countdown stays current. */
    private val clockTick = MutableStateFlow(0L)

    val state: StateFlow<MapUiState> = combine(
        // Nodes appear at once; difficulty tags fill in when every level file is parsed.
        flow {
            emit((1..levels.levelCount()).map { LevelSummary(it, Difficulty.NORMAL, emptySet()) })
            emit(levels.summaries())
        },
        player.progress,
        clockTick,
    ) { summaries, progress, _ -> build(summaries, progress) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MapUiState())

    init {
        viewModelScope.launch {
            while (true) {
                delay(1_000)
                clockTick.value++
            }
        }
    }

    private fun build(summaries: List<LevelSummary>, p: PlayerProgress): MapUiState {
        val current = p.highestUnlocked.coerceAtMost(summaries.size).coerceAtLeast(1)
        val nodes = summaries.map { s ->
            val state = when {
                s.id < current || (s.id == current && (p.stars[s.id] ?: 0) > 0 && current == summaries.size) -> NodeState.DONE
                s.id == current -> NodeState.CURRENT
                else -> NodeState.LOCKED
            }
            MapNode(s.id, s.difficulty, p.stars[s.id] ?: 0, state)
        }
        return MapUiState(
            loading = false,
            nodes = nodes,
            currentLevel = current,
            lives = player.livesStatus(p),
            coins = p.coins,
            totalStars = p.townStars, // spendable stars, the same number the town shows
        )
    }
}
