package com.adityamathur.treattown.feature.game

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource

/** Stand-in until the Canvas board renderer lands in Milestone 2. */
@Composable
fun GamePlaceholder(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.game_placeholder),
        style = MaterialTheme.typography.bodyLarge,
        modifier = modifier,
    )
}
