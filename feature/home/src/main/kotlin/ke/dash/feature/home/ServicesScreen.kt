package ke.dash.feature.home

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ke.dash.core.designsystem.icon.DashIcons
import ke.dash.core.designsystem.theme.DashBrand
import ke.dash.core.designsystem.theme.brandPanel

/** Services tab: every way to get around, with the ones not built yet marked "Soon". */
@Composable
internal fun ServicesScreen(onBoda: () -> Unit, onSavedPlaces: () -> Unit, onSafety: () -> Unit, onComingSoon: () -> Unit, contentPadding: PaddingValues) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        TabTitle(stringResource(R.string.tab_services))

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeader(stringResource(R.string.services_go_anywhere))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigServiceCard(DashIcons.Boda, R.string.service_boda, R.string.service_boda_caption, onBoda, Modifier.weight(1f), highlighted = true)
                BigServiceCard(DashIcons.Parcel, R.string.service_parcel_full, R.string.service_parcel_caption, onComingSoon, Modifier.weight(1f), soon = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigServiceCard(DashIcons.Cab, R.string.service_cab, R.string.service_cab_caption, onComingSoon, Modifier.weight(1f), soon = true)
                BigServiceCard(DashIcons.CabXl, R.string.service_cab_xl, R.string.service_cab_xl_caption, onComingSoon, Modifier.weight(1f), soon = true)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeader(stringResource(R.string.services_plan_ahead))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ServiceTile(DashIcons.Calendar, stringResource(R.string.service_schedule), onComingSoon, Modifier.weight(1f))
                ServiceTile(DashIcons.Pin, stringResource(R.string.services_saved_places), onSavedPlaces, Modifier.weight(1f))
                ServiceTile(DashIcons.Shield, stringResource(R.string.services_safety), onSafety, Modifier.weight(1f))
            }
        }

        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.brandPanel, modifier = Modifier.size(44.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(DashIcons.Wallet, contentDescription = null, tint = DashBrand.Mint, modifier = Modifier.size(22.dp))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.services_pay_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(R.string.services_pay_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun BigServiceCard(
    icon: ImageVector,
    @StringRes title: Int,
    @StringRes caption: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    soon: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (highlighted) colors.secondaryContainer else colors.surfaceContainerLow,
        modifier = modifier
            .height(112.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(Modifier.padding(14.dp)) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (highlighted) colors.primary else colors.onSurface,
                modifier = Modifier.align(Alignment.TopStart).size(40.dp),
            )
            if (soon) SoonBadge(Modifier.align(Alignment.TopEnd))
            Column(Modifier.align(Alignment.BottomStart)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(stringResource(caption), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}
