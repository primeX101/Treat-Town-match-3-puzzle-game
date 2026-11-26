package com.adityamathur.treattown.feature.meta.town

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.adityamathur.treattown.core.data.Chapter
import com.adityamathur.treattown.core.data.ChapterReward
import com.adityamathur.treattown.core.data.LevelRepository
import com.adityamathur.treattown.core.data.LivesStatus
import com.adityamathur.treattown.core.data.PlayerProgress
import com.adityamathur.treattown.core.data.PlayerRepository
import com.adityamathur.treattown.core.data.TownCatalog
import com.adityamathur.treattown.core.data.TownTask
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TownUiState(
    val loading: Boolean = true,
    val chapter: Chapter = Chapter.BAKERY_STREET,
    val done: Set<String> = emptySet(),
    val chapterTasks: Int = 12,
    val chapterDone: Int = 0,
    val nextTask: TownTask? = null,
    val stars: Int = 0,
    val coins: Int = 0,
    val lives: LivesStatus? = null,
    val currentLevel: Int = 1,
    /** Story beat waiting to be shown (shown once). */
    val story: StoryBeat? = null,
    /** The chapter is finished and its chest is still closed. */
    val chestReady: Boolean = false,
    /** Everything currently in the game is restored. */
    val allRestored: Boolean = false,
)

@HiltViewModel
class TownViewModel @Inject constructor(
    levels: LevelRepository,
    private val player: PlayerRepository,
) : ViewModel() {

    private val tick = MutableStateFlow(0L)

    /** Task just restored (animates in) and the chest just opened (dialog). */
    val justRestored = MutableStateFlow<String?>(null)
    val openedChest = MutableStateFlow<ChapterReward?>(null)

    val state: StateFlow<TownUiState> = combine(
        flow { emit(levels.levelCount()) },
        player.progress,
        tick,
    ) { count, p, _ -> build(p, count) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TownUiState())

    init {
        viewModelScope.launch {
            while (true) {
                delay(1_000)
                tick.value++
            }
        }
    }

    fun restore(task: TownTask) {
        viewModelScope.launch {
            if (player.restoreTask(task.id)) justRestored.value = task.id
        }
    }

    fun storySeen(id: String) {
        viewModelScope.launch { player.markStorySeen(id) }
    }

    fun openChest() {
        viewModelScope.launch {
            openedChest.value = player.claimChapter(state.value.chapter)
        }
    }

    fun dismissChest() = openedChest.update { null }

    private fun build(p: PlayerProgress, levelCount: Int): TownUiState {
        val chapter = TownCatalog.currentChapter(p.completedTasks, p.claimedChapters)
        val tasks = TownCatalog.tasksOf(chapter)
        val doneInChapter = tasks.count { it.id in p.completedTasks }
        val complete = doneInChapter == tasks.size
        val claimed = chapter.name in p.claimedChapters
        val (intro, mid, outro) = TownContent.beats(chapter)
        val story = when {
            intro.id !in p.seenStory -> intro
            doneInChapter >= 6 && mid.id !in p.seenStory -> mid
            complete && outro.id !in p.seenStory -> outro
            else -> null
        }
        val next = TownCatalog.nextTask(p.completedTasks)?.takeIf { it.chapter == chapter }
        return TownUiState(
            loading = false,
            chapter = chapter,
            done = p.completedTasks.toSet(),
            chapterTasks = tasks.size,
            chapterDone = doneInChapter,
            nextTask = next,
            stars = p.townStars,
            coins = p.coins,
            lives = player.livesStatus(p),
            currentLevel = p.highestUnlocked.coerceAtMost(levelCount.coerceAtLeast(1)),
            story = story,
            chestReady = complete && !claimed,
            allRestored = complete && claimed && TownCatalog.nextTask(p.completedTasks) == null,
        )
    }
}
