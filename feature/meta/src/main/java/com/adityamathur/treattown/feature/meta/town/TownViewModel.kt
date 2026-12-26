package com.adityamathur.treattown.feature.meta.town

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.adityamathur.treattown.core.data.Chapter
import com.adityamathur.treattown.core.data.AdPlacement
import com.adityamathur.treattown.core.data.Ads
import com.adityamathur.treattown.core.data.Catalog
import com.adityamathur.treattown.core.data.Purchases
import com.adityamathur.treattown.core.data.Store
import com.adityamathur.treattown.core.data.ActiveEvent
import com.adityamathur.treattown.core.data.DailyChallenge
import com.adityamathur.treattown.core.data.DailyGift
import com.adityamathur.treattown.core.data.TimeRush
import com.adityamathur.treattown.core.data.Trophies
import com.adityamathur.treattown.core.data.Trophy
import com.adityamathur.treattown.core.data.EventTheme
import com.adityamathur.treattown.core.data.Events
import com.adityamathur.treattown.core.data.QuestState
import com.adityamathur.treattown.core.data.Quests
import com.adityamathur.treattown.core.data.Reward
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
    // Daily gift.
    val giftClaimable: Boolean = false,
    val giftIndex: Int = 0,
    // Quests.
    val quests: List<QuestState> = emptyList(),
    val weeklyDone: Int = 0,
    val weeklyClaimed: Boolean = false,
    // Piggy bank.
    val piggyCoins: Int = 0,
    // Live event.
    val event: ActiveEvent? = null,
    val eventTokens: Int = 0,
    val eventClaimed: Set<Int> = emptySet(),
    // Settings and the notification prompt.
    val notificationsEnabled: Boolean = true,
    val askNotifications: Boolean = false,
    val debugEvent: EventTheme? = null,
    // Ads and the shop.
    val adReady: Boolean = false,
    /** Today's gift was claimed and can still be doubled by an ad. */
    val giftDoublable: Boolean = false,
    /** Price of breaking the piggy bank, from Google Play (null if the store is unavailable). */
    val piggyPrice: String? = null,
    /** The starter pack is on offer (dot on the Shop button). */
    val starterPackOffer: Boolean = false,
    // Extra modes.
    val dailyUnlocked: Boolean = false,
    val dailyDone: Boolean = false,
    val dailyStreak: Int = 0,
    /** Coins the next daily win pays. */
    val dailyCoins: Int = 0,
    val rushUnlocked: Boolean = false,
    val rushBest: Int = 0,
    val trophies: List<TrophyUi> = emptyList(),
) {
    val trophiesClaimable: Boolean get() = trophies.any { it.reached > it.claimed }
    val questsClaimable: Int get() = quests.count { it.done && !it.claimed } + if (weeklyDone >= Quests.WEEKLY_GOAL && !weeklyClaimed) 1 else 0
    val eventClaimable: Boolean get() = event != null && Events.tiers.withIndex().any { (i, t) -> eventTokens >= t.tokens && i !in eventClaimed }
}

data class TrophyUi(val trophy: Trophy, val value: Long, val reached: Int, val claimed: Int)

@HiltViewModel
class TownViewModel @Inject constructor(
    private val levels: LevelRepository,
    private val player: PlayerRepository,
    private val ads: Ads,
    private val store: Store,
) : ViewModel() {

    private val tick = MutableStateFlow(0L)

    /** Task just restored (animates in) and the chest just opened (dialog). */
    val justRestored = MutableStateFlow<String?>(null)
    val openedChest = MutableStateFlow<Reward?>(null)

    val state: StateFlow<TownUiState> = combine(
        flow { emit(levels.levelCount()) },
        player.progress,
        tick,
        ads.rewardedReady,
        store.state,
    ) { count, p, _, adReady, shop ->
        build(p, count).copy(
            adReady = adReady,
            piggyPrice = shop.prices[Catalog.PIGGY_BANK.id],
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TownUiState())

    /** Rewarded ad: today's gift once more. */
    fun doubleGift() {
        ads.showRewarded(AdPlacement.DOUBLE_GIFT) {
            viewModelScope.launch { player.doubleDailyGift()?.let { openedChest.value = it } }
        }
    }

    /** Finds today's challenge level, then opens it. */
    fun openDaily(onReady: (levelId: Int) -> Unit) {
        viewModelScope.launch { onReady(player.dailyLevel(levels.levelCount())) }
    }

    fun claimTrophy(t: Trophy) {
        viewModelScope.launch { player.claimTrophy(t)?.let { openedChest.value = Reward(coins = it) } }
    }

    /** The piggy bank is broken with a purchase; the coins arrive when Google Play confirms it. */
    fun breakPiggy() = store.buy(Catalog.PIGGY_BANK.id)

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
            openedChest.value = player.claimChapter(state.value.chapter)?.let { Reward(it.coins, it.boosters, it.unlimitedLivesMinutes) }
        }
    }

    fun claimGift() {
        viewModelScope.launch { player.claimDailyGift()?.let { openedChest.value = it } }
    }

    fun openQuests() {
        viewModelScope.launch { player.refreshQuests() }
    }

    fun claimQuest(index: Int) {
        viewModelScope.launch { player.claimQuest(index) }
    }

    fun claimWeekly() {
        viewModelScope.launch { player.claimWeeklyChest()?.let { openedChest.value = it } }
    }

    fun claimEventTier(index: Int) {
        viewModelScope.launch { player.claimEventTier(index)?.let { openedChest.value = it } }
    }

    fun setNotifications(enabled: Boolean) {
        viewModelScope.launch { player.setNotificationsEnabled(enabled) }
    }

    fun notificationPromptDone(enabled: Boolean) {
        viewModelScope.launch {
            player.markNotificationPromptShown()
            player.setNotificationsEnabled(enabled)
        }
    }

    fun setDebugEvent(theme: EventTheme?) {
        viewModelScope.launch { player.setDebugEvent(theme) }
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
        val today = player.today()
        val quests = Quests.rollover(p, today)
        val event = player.activeEvent(p)
        val synced = Events.sync(p, event)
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
            giftClaimable = DailyGift.canClaim(p, today),
            giftIndex = DailyGift.nextIndex(p),
            quests = quests.quests,
            weeklyDone = quests.weeklyDone,
            weeklyClaimed = quests.weeklyClaimed,
            piggyCoins = p.piggyCoins,
            event = event,
            eventTokens = synced.eventTokens,
            eventClaimed = synced.eventClaimed,
            notificationsEnabled = p.notificationsEnabled,
            // Asked at a natural moment: after the player has enjoyed a few levels.
            askNotifications = !p.notificationPromptShown && p.highestUnlocked >= 6,
            debugEvent = p.debugEvent,
            giftDoublable = DailyGift.canDouble(p, today),
            starterPackOffer = Purchases.canBuy(p, Catalog.STARTER_PACK),
            dailyUnlocked = DailyChallenge.unlocked(p),
            dailyDone = DailyChallenge.doneToday(p, today),
            dailyStreak = DailyChallenge.streak(p, today),
            dailyCoins = DailyChallenge.coinsFor(DailyChallenge.streak(p, today) + 1),
            rushUnlocked = TimeRush.unlocked(p),
            rushBest = p.stats.bestRush,
            trophies = Trophy.entries.map { TrophyUi(it, it.value(p), Trophies.reached(p, it), Trophies.claimed(p, it)) },
        )
    }
}
