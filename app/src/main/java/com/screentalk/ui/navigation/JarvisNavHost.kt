package com.screentalk.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.screentalk.ui.automation.AutomationScreen
import com.screentalk.ui.chat.ChatScreen
import com.screentalk.ui.chat.ChatViewModel
import com.screentalk.ui.home.HomeScreen
import com.screentalk.ui.settings.SettingsScreen

@Composable
fun JarvisNavHost(nav: NavHostController) {
    NavHost(navController = nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                onOpenChat = { nav.navigate(Routes.chat(it)) },
                onNewChat = { nav.navigate(Routes.chat(null)) },
                onSettings = { nav.navigate(Routes.SETTINGS) }
            )
        }
        composable(
            Routes.CHAT_PATTERN,
            arguments = listOf(
                navArgument(ChatViewModel.ARG_CHAT_ID) {
                    type = NavType.StringType
                    nullable = true
                }
            )
        ) { ChatScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = { nav.popBackStack() }, onAutomation = { nav.navigate(Routes.AUTOMATION) })
        }
        composable(Routes.AUTOMATION) { AutomationScreen(onBack = { nav.popBackStack() }) }
    }
}
