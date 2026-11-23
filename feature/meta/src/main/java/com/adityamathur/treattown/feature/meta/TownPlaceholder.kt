package com.adityamathur.treattown.feature.meta

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource

/** Stand-in until the Town view lands in Milestone 5. */
@Composable
fun TownPlaceholder(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.meta_welcome),
        style = MaterialTheme.typography.headlineMedium,
        modifier = modifier,
    )
}
