package ke.dash.feature.booking

import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ke.dash.core.data.trip.BodaFare
import ke.dash.core.designsystem.icon.DashIcons
import ke.dash.core.designsystem.theme.DashBrand
import ke.dash.core.designsystem.theme.brandPanel
import ke.dash.core.designsystem.theme.raisedSurface
import ke.dash.core.maps.DashMap
import ke.dash.core.model.EmergencyContact
import ke.dash.core.model.PaymentMethod
import ke.dash.core.model.Rider
import ke.dash.core.model.Trip
import ke.dash.core.model.TripStatus
import java.util.Date

private val SosRed = Color(0xFFB3261E)
private val PlateYellow = Color(0xFFFFF6C9)
private val StarGold = Color(0xFFF5B400)

@Composable
internal fun TripRoute(onClose: () -> Unit, onManageContacts: () -> Unit, viewModel: TripViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.ended) { if (state.ended) onClose() }
    val trip = state.trip ?: return
    TripScreen(
        trip = trip,
        map = { DashMap(state = state.map, modifier = Modifier.fillMaxSize()) },
        onBack = onClose,
        onCancel = viewModel::cancel,
        onFinish = viewModel::finish,
        contacts = state.contacts,
        onManageContacts = onManageContacts,
    )
}

@Composable
internal fun TripScreen(
    trip: Trip,
    map: @Composable () -> Unit,
    onBack: () -> Unit,
    onCancel: () -> Unit,
    onFinish: (PaymentMethod, Int?, Set<String>, String) -> Unit,
    contacts: List<EmergencyContact> = emptyList(),
    onManageContacts: () -> Unit = {},
) {
    if (trip.status == TripStatus.Completed) {
        TripDone(trip = trip, onFinish = onFinish)
        return
    }
    val context = LocalContext.current
    var confirmCancel by rememberSaveable { mutableStateOf(false) }
    var showSafety by rememberSaveable { mutableStateOf(false) }
    val notYet = stringResource(R.string.trip_contact_not_yet)

    Box(Modifier.fillMaxSize()) {
        map()

        Row(
            Modifier.statusBarsPadding().padding(16.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(shape = CircleShape, shadowElevation = 4.dp, color = MaterialTheme.colorScheme.raisedSurface) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.trip_back_home))
                }
            }
            if (trip.status == TripStatus.RiderOnTheWay || trip.status == TripStatus.RiderArrived) {
                MeetBanner(trip, Modifier.weight(1f))
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (trip.status == TripStatus.OnTrip) {
                Button(
                    onClick = { context.dialEmergency() },
                    colors = ButtonDefaults.buttonColors(containerColor = SosRed, contentColor = Color.White),
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(DashIcons.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.trip_sos), fontWeight = FontWeight.ExtraBold)
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            shadowElevation = 8.dp,
            color = MaterialTheme.colorScheme.raisedSurface,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        ) {
            Column(
                Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (trip.status) {
                    TripStatus.Searching -> Searching(trip)
                    TripStatus.RiderOnTheWay, TripStatus.RiderArrived -> RiderComing(
                        trip = trip,
                        onCall = { trip.rider?.phone?.let { context.dial(it) } ?: context.toast(notYet) },
                        onMessage = { trip.rider?.phone?.let { context.sms(it) } ?: context.toast(notYet) },
                        onShare = { context.shareTrip(trip) },
                        onSafety = { showSafety = true },
                    )
                    TripStatus.OnTrip -> OnTrip(
                        trip = trip,
                        onShare = { context.shareTrip(trip) },
                        onCall = { trip.rider?.phone?.let { context.dial(it) } ?: context.toast(notYet) },
                        onSafety = { showSafety = true },
                    )
                    else -> Unit
                }
                if (trip.status in TripStatus.CANCELLABLE) {
                    TextButton(
                        onClick = { confirmCancel = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(
                            stringResource(if (trip.status == TripStatus.Searching) R.string.trip_cancel_request else R.string.trip_cancel_ride),
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }

    if (confirmCancel) {
        AlertDialog(
            onDismissRequest = { confirmCancel = false },
            title = { Text(stringResource(R.string.trip_cancel_title)) },
            text = { Text(stringResource(R.string.trip_cancel_body)) },
            confirmButton = {
                TextButton(onClick = { confirmCancel = false; onCancel() }) {
                    Text(stringResource(R.string.trip_cancel_yes), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmCancel = false }) { Text(stringResource(R.string.trip_cancel_no)) } },
        )
    }
    if (showSafety) {
        SafetySheet(
            contacts = contacts,
            onDismiss = { showSafety = false },
            onCall999 = { showSafety = false; context.dialEmergency() },
            onSendTo = { contact -> showSafety = false; context.smsTrip(contact.phone, trip) },
            onShare = { showSafety = false; context.shareTrip(trip) },
            onManageContacts = { showSafety = false; onManageContacts() },
        )
    }
}

@Composable
private fun MeetBanner(trip: Trip, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.brandPanel, contentColor = Color.White, modifier = modifier) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.trip_meet_at, trip.pickupLabel()),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                if (trip.status == TripStatus.RiderArrived) stringResource(R.string.trip_here) else stringResource(R.string.trip_minutes, trip.etaMinutes ?: 1),
                color = DashBrand.Mint,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

@Composable
private fun Searching(trip: Trip) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.trip_finding), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp), trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
        Text(stringResource(R.string.trip_finding_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    TripLine(trip)
    FareRow(trip)
}

@Composable
private fun RiderComing(trip: Trip, onCall: () -> Unit, onMessage: () -> Unit, onShare: () -> Unit, onSafety: () -> Unit) {
    Text(
        stringResource(if (trip.status == TripStatus.RiderArrived) R.string.trip_rider_arrived else R.string.trip_rider_coming),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.ExtraBold,
    )
    trip.rider?.let { RiderCard(it) }
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.trip_code_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                trip.code.toCharArray().joinToString(" "),
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.semantics { contentDescription = trip.code.toCharArray().joinToString(", ") },
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ActionTile(Icons.Filled.Call, stringResource(R.string.trip_call), onCall, Modifier.weight(1f))
        ActionTile(Icons.Filled.Email, stringResource(R.string.trip_message), onMessage, Modifier.weight(1f))
        ActionTile(Icons.Filled.Share, stringResource(R.string.trip_share), onShare, Modifier.weight(1f))
        ActionTile(DashIcons.Shield, stringResource(R.string.trip_safety), onSafety, Modifier.weight(1f))
    }
}

@Composable
private fun OnTrip(trip: Trip, onShare: () -> Unit, onCall: () -> Unit, onSafety: () -> Unit) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            stringResource(R.string.trip_heading_to, trip.destination.name),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(R.string.trip_arrive_at, context.clockIn(trip.etaMinutes ?: 0)),
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
        )
    }
    LinearProgressIndicator(
        progress = { trip.legProgress },
        modifier = Modifier.fillMaxWidth().height(6.dp),
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    )
    val kmLeft = trip.distanceMeters * (1 - trip.legProgress) / 1000.0
    Text(
        stringResource(R.string.trip_left, trip.etaMinutes ?: 0, kmLeft, trip.fareKes),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    trip.rider?.let { RiderCard(it) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ActionTile(Icons.Filled.Share, stringResource(R.string.trip_share), onShare, Modifier.weight(1f))
        ActionTile(Icons.Filled.Call, stringResource(R.string.trip_call_rider), onCall, Modifier.weight(1f))
        ActionTile(DashIcons.Shield, stringResource(R.string.trip_safety), onSafety, Modifier.weight(1f))
    }
}

@Composable
private fun RiderCard(rider: Rider) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
            Modifier.size(52.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(28.dp))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(rider.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(6.dp))
                rider.rating?.let { rating ->
                    Icon(Icons.Filled.Star, contentDescription = null, tint = StarGold, modifier = Modifier.size(16.dp))
                    Text(
                        "%.1f".format(rating),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { contentDescription = "Rated %.1f".format(rating) },
                    )
                }
            }
            Text(rider.bike, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // Number plates are black on yellow in Kenya (rear plate), so the badge keeps those colours in both themes.
        Text(
            rider.plate,
            color = Color.Black,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.sp,
            modifier = Modifier
                .background(PlateYellow, RoundedCornerShape(6.dp))
                .border(2.dp, Color.Black, RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun ActionTile(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier.heightIn(min = 72.dp),
    ) {
        Column(
            Modifier.padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun TripLine(trip: Trip) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
            Box(Modifier.width(2.dp).height(22.dp).background(MaterialTheme.colorScheme.outlineVariant))
            Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.onSurface, RoundedCornerShape(2.dp)))
        }
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(trip.pickupLabel(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(trip.destination.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun FareRow(trip: Trip) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.trip_cash), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text(
            stringResource(R.string.booking_fare, trip.fareKes),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** Arrived: pay and rate. Rating is optional; "Done" always works. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TripDone(trip: Trip, onFinish: (PaymentMethod, Int?, Set<String>, String) -> Unit) {
    val context = LocalContext.current
    var stars by rememberSaveable { mutableIntStateOf(0) }
    var tags by rememberSaveable { mutableStateOf(listOf<String>()) }
    var note by rememberSaveable { mutableStateOf("") }
    val tagOptions = listOf(
        stringResource(R.string.trip_tag_safe), stringResource(R.string.trip_tag_on_time), stringResource(R.string.trip_tag_friendly),
        stringResource(R.string.trip_tag_helmet), stringResource(R.string.trip_tag_route),
    )
    val riderName = trip.rider?.name ?: stringResource(R.string.trip_your_rider)

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(64.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(32.dp))
            }
            Text(
                stringResource(R.string.trip_arrived_at, trip.destination.name),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Text(
                stringResource(
                    R.string.trip_summary,
                    context.clockAt(trip.completedAtMillis ?: System.currentTimeMillis()),
                    trip.distanceMeters / 1000.0,
                    BodaFare.etaMinutes(trip.durationSeconds),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Surface(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.trip_total), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.booking_fare, trip.fareKes), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PaymentOption(stringResource(R.string.trip_cash), selected = true, enabled = true, badge = null, onClick = {}, modifier = Modifier.weight(1f))
                    PaymentOption(stringResource(R.string.trip_mpesa), selected = false, enabled = false, badge = stringResource(R.string.trip_soon), onClick = {}, modifier = Modifier.weight(1f))
                }
                Text(
                    stringResource(R.string.trip_pay_cash_body, riderName, trip.fareKes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.trip_rate_title, riderName), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row {
                for (i in 1..5) {
                    val label = stringResource(R.string.trip_rate_star, i)
                    IconButton(
                        onClick = { stars = i },
                        modifier = Modifier.size(52.dp).semantics { contentDescription = label },
                        colors = IconButtonDefaults.iconButtonColors(
                            // Empty stars use the outline colour: visible on white and on near-black.
                            contentColor = if (i <= stars) StarGold else MaterialTheme.colorScheme.outline,
                        ),
                    ) {
                        Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(40.dp))
                    }
                }
            }
        }

        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            tagOptions.forEach { tag ->
                val selected = tag in tags
                FilterChip(
                    selected = selected,
                    onClick = { tags = if (selected) tags - tag else tags + tag },
                    label = { Text(tag, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) },
                    leadingIcon = if (selected) {
                        { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    } else {
                        null
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                )
            }
        }

        OutlinedTextField(
            value = note,
            onValueChange = { if (it.length <= 500) note = it },
            label = { Text(stringResource(R.string.trip_note)) },
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            onClick = { onFinish(PaymentMethod.Cash, stars.takeIf { it > 0 }, tags.toSet(), note) },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text(stringResource(R.string.trip_done), fontWeight = FontWeight.Bold)
        }
        if (stars == 0) {
            OutlinedButton(onClick = { onFinish(PaymentMethod.Cash, null, emptySet(), "") }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.trip_skip_rating))
            }
        }
    }
}

/** One way to pay. Selected: brand border, tint and a tick, so it reads clearly in light and dark. */
@Composable
private fun PaymentOption(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    badge: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) colors.primaryContainer else colors.surface,
        contentColor = when {
            selected -> colors.onPrimaryContainer
            enabled -> colors.onSurface
            else -> colors.onSurfaceVariant
        },
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant),
        modifier = modifier,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(label, fontWeight = FontWeight.Bold)
            if (badge != null) {
                Spacer(Modifier.width(6.dp))
                Text(
                    badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier
                        .background(colors.surfaceContainerHighest, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

private fun Trip.pickupLabel(): String = pickup.name

private fun Context.clockAt(millis: Long): String = DateFormat.getTimeFormat(this).format(Date(millis))
private fun Context.clockIn(minutes: Int): String = clockAt(System.currentTimeMillis() + minutes * 60_000L)

private fun Context.toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

internal fun Context.startSafely(intent: Intent) {
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: android.content.ActivityNotFoundException) {
        toast(getString(R.string.trip_no_app))
    }
}

/** Opens the dialler with Kenya's emergency number filled in; the person presses call. */
internal fun Context.dialEmergency() = startSafely(Intent(Intent.ACTION_DIAL, "tel:$EMERGENCY_NUMBER".toUri()))
private fun Context.dial(phone: String) = startSafely(Intent(Intent.ACTION_DIAL, "tel:$phone".toUri()))
private fun Context.sms(phone: String) = startSafely(Intent(Intent.ACTION_SENDTO, "smsto:$phone".toUri()))

private fun Context.tripText(trip: Trip): String {
    val rider = trip.rider
    return if (rider != null) {
        getString(R.string.trip_share_text, rider.name, rider.bike, rider.plate, trip.pickup.name, trip.destination.name)
    } else {
        getString(R.string.trip_share_text_no_rider, trip.pickup.name, trip.destination.name)
    }
}

/** Lets someone the customer trusts know which bike they're on and when they should arrive. */
private fun Context.shareTrip(trip: Trip) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, tripText(trip))
    startSafely(Intent.createChooser(send, getString(R.string.trip_share)))
}

/** Opens the SMS app to [phone] with the trip filled in. The customer presses send; nothing goes on its own. */
private fun Context.smsTrip(phone: String, trip: Trip) =
    startSafely(Intent(Intent.ACTION_SENDTO, "smsto:$phone".toUri()).putExtra("sms_body", tripText(trip)))

/** Help during a ride: 999, the trip by SMS to each emergency contact, or any app. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SafetySheet(
    contacts: List<EmergencyContact>,
    onDismiss: () -> Unit,
    onCall999: () -> Unit,
    onSendTo: (EmergencyContact) -> Unit,
    onShare: () -> Unit,
    onManageContacts: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.raisedSurface) {
        Column(
            Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(DashIcons.Shield, contentDescription = null, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.trip_safety), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
            }
            SafetyOption(Icons.Filled.Call, stringResource(R.string.trip_safety_call), stringResource(R.string.trip_safety_call_body), danger = true, onClick = onCall999)
            contacts.forEach { contact ->
                SafetyOption(
                    Icons.Filled.Email,
                    stringResource(R.string.trip_safety_send_to, contact.name),
                    stringResource(R.string.trip_safety_send_body),
                    onClick = { onSendTo(contact) },
                )
            }
            SafetyOption(Icons.Filled.Share, stringResource(R.string.trip_safety_share_other), stringResource(R.string.trip_safety_share_other_body), onClick = onShare)
            TextButton(onClick = onManageContacts, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(
                    stringResource(if (contacts.isEmpty()) R.string.trip_safety_add_contacts else R.string.trip_safety_manage_contacts),
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun SafetyOption(icon: ImageVector, title: String, body: String, danger: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (danger) colors.errorContainer else colors.surfaceContainerHighest,
        contentColor = if (danger) colors.onErrorContainer else colors.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(body, style = MaterialTheme.typography.bodySmall, color = if (danger) colors.onErrorContainer else colors.onSurfaceVariant)
            }
        }
    }
}

/** National emergency line (police, ambulance, fire). 112 also works. */
private const val EMERGENCY_NUMBER = "999"
