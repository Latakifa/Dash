package ke.dash.feature.auth.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import ke.dash.feature.auth.otp.OtpRoute
import ke.dash.feature.auth.phone.PhoneRoute
import kotlinx.serialization.Serializable

@Serializable data object AuthGraph
@Serializable data object PhoneDestination
@Serializable data class OtpDestination(val phone: String, val resendAfterSeconds: Int, val devHint: String? = null)

/** Phone entry → OTP. Calls [onSignedIn] once the code is accepted. */
fun NavGraphBuilder.authGraph(navController: NavController, onSignedIn: () -> Unit) {
    navigation<AuthGraph>(startDestination = PhoneDestination) {
        composable<PhoneDestination> {
            PhoneRoute(onOtpSent = { navController.navigate(it) })
        }
        composable<OtpDestination> {
            OtpRoute(onVerified = onSignedIn, onChangeNumber = { navController.popBackStack() })
        }
    }
}
