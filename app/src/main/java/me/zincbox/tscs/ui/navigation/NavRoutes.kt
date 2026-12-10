package me.zincbox.tscs.ui.navigation

import kotlinx.serialization.Serializable

/** Top-level navigation destinations for the single-Activity NavHost. */
sealed interface NavRoute {

    @Serializable
    data object SplashChecklist : NavRoute

    @Serializable
    data object Main : NavRoute
}
