package com.adityamathur.treattown.debugtools

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder

/** Release build: no developer tools are compiled in. */
object DebugTools {
    const val ENABLED = false
    val entryRoute: Any = Unit

    @Suppress("UnusedReceiverParameter", "UNUSED_PARAMETER")
    fun NavGraphBuilder.debugDestinations(nav: NavController) = Unit
}
