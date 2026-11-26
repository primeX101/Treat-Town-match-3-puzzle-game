package com.adityamathur.treattown.feature.meta.shop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.adityamathur.treattown.core.data.BoosterType
import com.adityamathur.treattown.core.data.Catalog
import com.adityamathur.treattown.core.data.PlayerProgress
import com.adityamathur.treattown.core.data.PlayerRepository
import com.adityamathur.treattown.core.data.Product
import com.adityamathur.treattown.core.data.Purchases
import com.adityamathur.treattown.core.data.Store
import com.adityamathur.treattown.core.data.StoreError
import com.adityamathur.treattown.core.data.StoreState
import com.adityamathur.treattown.feature.meta.R
import com.adityamathur.treattown.feature.meta.town.RewardText
import com.adityamathur.treattown.feature.meta.town.ShopIcon
import com.adityamathur.treattown.feature.meta.town.boosterLabelFor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable
data object ShopRoute

fun NavGraphBuilder.shopScreen(onBack: () -> Unit, debugTools: Boolean = false) {
    composable<ShopRoute> { ShopScreen(onBack, debugTools) }
}

data class ShopUiState(val progress: PlayerProgress = PlayerProgress(), val store: StoreState = StoreState(), val loading: Boolean = true)

@HiltViewModel
class ShopViewModel @Inject constructor(private val player: PlayerRepository, private val store: Store) : ViewModel() {
    val state: StateFlow<ShopUiState> = combine(player.progress, store.state) { p, s -> ShopUiState(p, s, loading = false) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShopUiState())

    init {
        store.refresh()
    }

    fun buy(product: Product) = store.buy(product.id)
    fun debugGrant(product: Product) = store.debugGrant(product.id)
    fun thanksSeen() = store.clearLastGranted()

    fun buyBooster(type: BoosterType) {
        viewModelScope.launch { player.buyBoosterWithCoins(type) }
    }
}

private val Cocoa = Color(0xFF4A2E22)
private val Strawberry = Color(0xFFE85D8F)
private val Cream = Color(0xFFFFF6EC)
private val Gold = Color(0xFFB8860B)

/** Real-money products (prices from Google Play) and boosters for coins. No random rewards. */
@Composable
fun ShopScreen(onBack: () -> Unit, debugTools: Boolean, viewModel: ShopViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val p = state.progress
    val s = state.store

    Box(Modifier.fillMaxSize().background(Cream)) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val back = stringResource(R.string.settings_back)
                TextButton(onClick = onBack, modifier = Modifier.size(48.dp).semantics { contentDescription = back }) {
                    Text("‹", fontSize = 30.sp, color = Cocoa)
                }
                Text(stringResource(R.string.feature_shop), color = Cocoa, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f).semantics { heading() })
                Text(stringResource(R.string.map_coins, p.coins), color = Gold, fontWeight = FontWeight.Bold)
            }
            if (s.error == StoreError.UNAVAILABLE || (!s.ready && !state.loading && s.prices.isEmpty())) {
                Notice(stringResource(R.string.shop_unavailable_long))
            }
            if (s.pending.isNotEmpty()) Notice(stringResource(R.string.shop_pending))
            if (s.error == StoreError.FAILED) Notice(stringResource(R.string.shop_failed))

            if (Purchases.canBuy(p, Catalog.STARTER_PACK)) {
                Section(stringResource(R.string.shop_starter_title))
                ProductRow(Catalog.STARTER_PACK, stringResource(R.string.shop_starter_desc), s, debugTools, viewModel, highlight = true)
            }
            if (Purchases.canBuy(p, Catalog.REMOVE_ADS)) {
                Section(stringResource(R.string.shop_remove_ads_title))
                ProductRow(Catalog.REMOVE_ADS, stringResource(R.string.shop_remove_ads_desc), s, debugTools, viewModel)
            }
            Section(stringResource(R.string.shop_coins_title))
            Catalog.coinPacks.forEach { ProductRow(it, null, s, debugTools, viewModel) }
            Section(stringResource(R.string.shop_lives_title))
            Catalog.livesPacks.forEach { ProductRow(it, null, s, debugTools, viewModel) }
            Section(stringResource(R.string.shop_boosters_title))
            Catalog.boosterPacks.forEach { ProductRow(it, null, s, debugTools, viewModel) }
            Section(stringResource(R.string.shop_coin_boosters_title))
            Catalog.boosterCoinPrices.forEach { (type, price) ->
                ShopRow(
                    title = boosterLabelFor(type),
                    detail = stringResource(R.string.shop_owned, p.boosters[type] ?: 0),
                    button = stringResource(R.string.map_coins, price),
                    enabled = p.coins >= price,
                    onBuy = { viewModel.buyBooster(type) },
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.shop_note), color = Cocoa.copy(alpha = 0.6f), fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(16.dp))
        }

        s.lastGranted?.let { id ->
            ThanksCard(Catalog.byId(id), onClose = viewModel::thanksSeen, modifier = Modifier.align(Alignment.Center))
        }
    }
}

@Composable
private fun Notice(text: String) {
    Surface(shape = RoundedCornerShape(14.dp), color = Color(0xFFFFF0C2), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(text, color = Cocoa, textAlign = TextAlign.Center, modifier = Modifier.padding(12.dp))
    }
}

@Composable
private fun Section(title: String) {
    Text(title, color = Strawberry, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 4.dp).semantics { heading() })
}

@Composable
private fun productTitle(product: Product): String = when (product) {
    Catalog.REMOVE_ADS -> stringResource(R.string.shop_remove_ads_title)
    Catalog.STARTER_PACK -> stringResource(R.string.shop_starter_title)
    Catalog.LIVES_1H, Catalog.LIVES_3H -> stringResource(R.string.reward_lives_short, product.reward.unlimitedLivesMinutes)
    Catalog.BOOSTERS_SMALL -> stringResource(R.string.shop_boosters_small)
    Catalog.BOOSTERS_LARGE -> stringResource(R.string.shop_boosters_large)
    Catalog.PIGGY_BANK -> stringResource(R.string.feature_piggy)
    else -> stringResource(R.string.map_coins, product.reward.coins)
}

@Composable
private fun ProductRow(product: Product, description: String?, s: StoreState, debugTools: Boolean, vm: ShopViewModel, highlight: Boolean = false) {
    val price = s.prices[product.id]
    val pending = product.id in s.pending
    ShopRow(
        title = productTitle(product),
        detail = description,
        reward = product.reward.takeIf { description == null && (it.boosters.isNotEmpty() || (it.coins > 0 && product.reward.boosters.isNotEmpty())) },
        button = when {
            pending -> stringResource(R.string.shop_pending_short)
            price != null -> price
            else -> "—"
        },
        enabled = price != null && !pending,
        highlight = highlight,
        onBuy = { vm.buy(product) },
        debug = if (debugTools && price == null) ({ vm.debugGrant(product) }) else null,
    )
}

@Composable
private fun ShopRow(
    title: String,
    detail: String?,
    button: String,
    enabled: Boolean,
    onBuy: () -> Unit,
    reward: com.adityamathur.treattown.core.data.Reward? = null,
    highlight: Boolean = false,
    debug: (() -> Unit)? = null,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (highlight) Color(0xFFFFE08A) else Color.White,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Text(title, color = Cocoa, fontWeight = FontWeight.Bold)
                detail?.let { Text(it, color = Cocoa.copy(alpha = 0.75f), fontSize = 13.sp) }
                reward?.let { RewardText(it) }
            }
            Column(horizontalAlignment = Alignment.End) {
                Button(
                    onClick = onBuy,
                    enabled = enabled,
                    colors = ButtonDefaults.buttonColors(containerColor = Strawberry),
                    modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 96.dp),
                ) { Text(button, textAlign = TextAlign.Center) }
                debug?.let { OutlinedButton(onClick = it, modifier = Modifier.heightIn(min = 48.dp)) { Text("DEV grant", fontSize = 11.sp) } }
            }
        }
    }
}

@Composable
private fun ThanksCard(product: Product?, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)))
    Surface(shape = RoundedCornerShape(28.dp), color = Color(0xFFFFFBF6), modifier = modifier.padding(24.dp).widthIn(max = 400.dp)) {
        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ShopIcon(64.dp)
            Text(stringResource(R.string.shop_thanks), color = Cocoa, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, textAlign = TextAlign.Center)
            product?.let { Text(productTitle(it), color = Cocoa, textAlign = TextAlign.Center) }
            Button(onClick = onClose, colors = ButtonDefaults.buttonColors(containerColor = Strawberry), modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(stringResource(R.string.town_collect))
            }
        }
    }
}
