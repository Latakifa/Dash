package ke.dash.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import ke.dash.core.designsystem.component.DashLockup
import kotlinx.serialization.Serializable

@Serializable data object HomeDestination

fun NavGraphBuilder.homeScreen() {
    composable<HomeDestination> { HomeRoute() }
}

/** Placeholder until step 4 (map + "Where to?"). */
@Composable
internal fun HomeRoute(viewModel: HomeViewModel = hiltViewModel()) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            DashLockup()
            Text(stringResource(R.string.home_placeholder), style = MaterialTheme.typography.bodyLarge)
            OutlinedButton(onClick = viewModel::signOut) { Text(stringResource(R.string.home_sign_out)) }
        }
    }
}
