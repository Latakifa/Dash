package ke.dash.customer

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import ke.dash.core.data.settings.AppLanguage
import ke.dash.core.data.settings.AppTheme
import ke.dash.core.data.settings.ThemeMode
import ke.dash.core.designsystem.theme.DashTheme
import ke.dash.core.maps.DashMapRenderer
import ke.dash.core.maps.LocalDashMapRenderer
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    @Inject lateinit var mapRenderer: DashMapRenderer

    /** Applies the language chosen in Account › Language (Android 12 and older; newer phones do it themselves). */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Keep the splash up until we know whether a session exists (avoids a sign-in flash).
        installSplashScreen().setKeepOnScreenCondition { viewModel.session.value == SessionState.Loading }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val themeMode by AppTheme.mode(this).collectAsStateWithLifecycle()
            val dark = when (themeMode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            // Status and navigation bar icons follow the app's theme, not only the phone's.
            LaunchedEffect(dark) {
                val bars = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            DashTheme(darkTheme = dark) {
                // The app's background and default text colour, so every screen follows light/dark.
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    CompositionLocalProvider(LocalDashMapRenderer provides mapRenderer) {
                        val session by viewModel.session.collectAsStateWithLifecycle()
                        val needsProfile by viewModel.needsProfile.collectAsStateWithLifecycle()
                        if (session != SessionState.Loading) {
                            DashNavHost(signedIn = session == SessionState.SignedIn, needsProfile = needsProfile)
                        }
                    }
                }
            }
        }
    }
}
