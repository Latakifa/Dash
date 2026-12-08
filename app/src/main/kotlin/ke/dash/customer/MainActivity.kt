package ke.dash.customer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import ke.dash.core.designsystem.theme.DashTheme
import ke.dash.core.maps.DashMapRenderer
import ke.dash.core.maps.LocalDashMapRenderer
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    @Inject lateinit var mapRenderer: DashMapRenderer

    override fun onCreate(savedInstanceState: Bundle?) {
        // Keep the splash up until we know whether a session exists (avoids a sign-in flash).
        installSplashScreen().setKeepOnScreenCondition { viewModel.session.value == SessionState.Loading }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DashTheme {
                CompositionLocalProvider(LocalDashMapRenderer provides mapRenderer) {
                    val session by viewModel.session.collectAsStateWithLifecycle()
                    if (session != SessionState.Loading) {
                        DashNavHost(signedIn = session == SessionState.SignedIn)
                    }
                }
            }
        }
    }
}
