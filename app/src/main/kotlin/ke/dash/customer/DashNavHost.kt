package ke.dash.customer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import ke.dash.feature.auth.navigation.AuthGraph
import ke.dash.feature.auth.navigation.authGraph
import ke.dash.feature.home.HomeDestination
import ke.dash.feature.home.homeScreen

/**
 * [signedIn] picks the start destination. Sign-in navigates from the auth graph itself;
 * a later sign-out (from anywhere) sends the user back to auth with a cleared back stack.
 */
@Composable
fun DashNavHost(signedIn: Boolean, navController: NavHostController = rememberNavController()) {
    val startSignedIn = remember { mutableStateOf(signedIn) }
    NavHost(navController, startDestination = if (startSignedIn.value) HomeDestination else AuthGraph) {
        authGraph(navController, onSignedIn = { navController.navigateClearingBackStack(HomeDestination) })
        homeScreen(onWhereTo = { /* destination search arrives in step 5 */ })
    }
    LaunchedEffect(signedIn) {
        val inAuth = navController.currentDestination?.hierarchy?.any { it.hasRoute<AuthGraph>() } == true
        if (!signedIn && !inAuth) navController.navigateClearingBackStack(AuthGraph)
    }
}

private fun NavHostController.navigateClearingBackStack(route: Any) = navigate(route) {
    popUpTo(graph.id) { inclusive = true }
    launchSingleTop = true
}
