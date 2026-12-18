package com.kinly.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kinly.app.presentation.BackendStatusUiState
import com.kinly.app.presentation.BackendStatusViewModel
import com.kinly.app.presentation.AuthUiState
import com.kinly.app.presentation.AuthViewModel
import com.kinly.app.presentation.CircleUiState
import com.kinly.app.presentation.CircleViewModel
import com.kinly.app.presentation.MembershipUiState
import com.kinly.app.presentation.SharingUiState
import com.kinly.app.presentation.SharingViewModel
import com.kinly.app.consent.SharingDuration
import com.kinly.app.consent.SharingPrecision
import com.kinly.app.circles.CircleRole
import com.kinly.app.circles.CircleMember
import com.kinly.app.circles.CircleSummary
import com.kinly.app.ui.theme.Border
import com.kinly.app.ui.theme.Danger100
import com.kinly.app.ui.theme.Danger600
import com.kinly.app.ui.theme.Fresh100
import com.kinly.app.ui.theme.Fresh600
import com.kinly.app.ui.theme.Ink600
import com.kinly.app.ui.theme.Ocean700
import com.kinly.app.ui.theme.Ocean900
import com.kinly.app.ui.theme.Sky100

internal enum class Destination(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Rounded.Home),
    Safety("Safety", Icons.Rounded.Security),
    History("History", Icons.Rounded.History),
    Settings("Settings", Icons.Rounded.Settings),
}

@Composable
fun KinlyApp(
    viewModel: BackendStatusViewModel,
    authViewModel: AuthViewModel,
    circleViewModel: CircleViewModel,
    sharingViewModel: SharingViewModel,
    onSignIn: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val authState by authViewModel.state.collectAsStateWithLifecycle()
    val circleState by circleViewModel.state.collectAsStateWithLifecycle()
    val membershipState by circleViewModel.membershipState.collectAsStateWithLifecycle()
    val sharingState by sharingViewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(authState) {
        if (authState is AuthUiState.SignedIn) circleViewModel.refresh() else circleViewModel.clear()
    }
    val selectedCircle = (circleState as? CircleUiState.Ready)?.let { ready ->
        ready.circles.firstOrNull { it.id == ready.selectedId }
    }
    LaunchedEffect(authState, selectedCircle?.id) {
        if (authState is AuthUiState.SignedIn && selectedCircle != null) {
            sharingViewModel.load(selectedCircle)
        } else {
            sharingViewModel.clear()
        }
    }
    KinlyShell(
        state = state,
        onRetry = viewModel::refresh,
        authState = authState,
        onSignIn = onSignIn,
        onSignOut = authViewModel::signOut,
        onAuthRetry = authViewModel::refresh,
        circleState = circleState,
        onCircleRetry = circleViewModel::refresh,
        onCircleSelect = circleViewModel::select,
        onCircleCreate = circleViewModel::create,
        onCircleRename = circleViewModel::rename,
        onCircleLeave = circleViewModel::leave,
        onCircleDelete = circleViewModel::delete,
        membershipState = membershipState,
        onManageCircle = circleViewModel::manage,
        onInviteMember = circleViewModel::invite,
        onReviewInvitation = circleViewModel::reviewInvitation,
        onAcceptInvitation = circleViewModel::acceptReviewedInvitation,
        onDeclineInvitation = circleViewModel::declineReviewedInvitation,
        onCancelInvitation = circleViewModel::cancelInvitation,
        onChangeMemberRole = circleViewModel::changeRole,
        onRemoveMember = circleViewModel::removeMember,
        onTransferOwnership = circleViewModel::transferOwnership,
        onHideInvitationSecret = circleViewModel::hideInvitationSecret,
        onCloseMembership = circleViewModel::closeMembership,
        sharingState = sharingState,
        onSharingRetry = { selectedCircle?.let(sharingViewModel::load) },
        onActivateSharing = sharingViewModel::activate,
        onPauseSharing = sharingViewModel::pause,
    )
}

@Composable
fun KinlyShell(
    state: BackendStatusUiState,
    onRetry: () -> Unit,
    authState: AuthUiState = AuthUiState.NotConfigured,
    onSignIn: () -> Unit = {},
    onSignOut: () -> Unit = {},
    onAuthRetry: () -> Unit = {},
    circleState: CircleUiState = CircleUiState.SignedOut,
    onCircleRetry: () -> Unit = {},
    onCircleSelect: (java.util.UUID?) -> Unit = {},
    onCircleCreate: (String) -> Unit = {},
    onCircleRename: (java.util.UUID, String) -> Unit = { _, _ -> },
    onCircleLeave: (java.util.UUID) -> Unit = {},
    onCircleDelete: (java.util.UUID) -> Unit = {},
    membershipState: MembershipUiState = MembershipUiState.Idle,
    onManageCircle: (CircleSummary) -> Unit = {},
    onInviteMember: (CircleSummary, String) -> Unit = { _, _ -> },
    onReviewInvitation: (String) -> Unit = {},
    onAcceptInvitation: () -> Unit = {},
    onDeclineInvitation: () -> Unit = {},
    onCancelInvitation: (CircleSummary, java.util.UUID) -> Unit = { _, _ -> },
    onChangeMemberRole: (CircleSummary, CircleMember, CircleRole) -> Unit = { _, _, _ -> },
    onRemoveMember: (CircleSummary, CircleMember) -> Unit = { _, _ -> },
    onTransferOwnership: (CircleSummary, CircleMember) -> Unit = { _, _ -> },
    onHideInvitationSecret: () -> Unit = {},
    onCloseMembership: () -> Unit = {},
    sharingState: SharingUiState = SharingUiState.Idle,
    onSharingRetry: () -> Unit = {},
    onActivateSharing: (SharingPrecision, SharingDuration, Boolean) -> Unit = { _, _, _ -> },
    onPauseSharing: () -> Unit = {},
) {
    var destination by remember { mutableStateOf(Destination.Home) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { KinlyTopBar() },
        bottomBar = {
            KinlyNavigationBar(
                selected = destination,
                onSelected = { destination = it },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (destination == Destination.Home) {
                HomeContent(
                    state = state,
                    onRetry = onRetry,
                    authState = authState,
                    onSignIn = onSignIn,
                    onSignOut = onSignOut,
                    onAuthRetry = onAuthRetry,
                    circleState = circleState,
                    onCircleRetry = onCircleRetry,
                    onCircleSelect = onCircleSelect,
                )
            } else if (destination == Destination.Settings) {
                CircleManagementScreen(
                    state = circleState,
                    onRetry = onCircleRetry,
                    onCreate = onCircleCreate,
                    onRename = onCircleRename,
                    onSelect = onCircleSelect,
                    onLeave = onCircleLeave,
                    onDelete = onCircleDelete,
                    membershipState = membershipState,
                    onManage = onManageCircle,
                    onInvite = onInviteMember,
                    onReviewInvitation = onReviewInvitation,
                    onAcceptInvitation = onAcceptInvitation,
                    onDeclineInvitation = onDeclineInvitation,
                    onCancelInvitation = onCancelInvitation,
                    onChangeRole = onChangeMemberRole,
                    onRemoveMember = onRemoveMember,
                    onTransferOwnership = onTransferOwnership,
                    onHideInvitationSecret = onHideInvitationSecret,
                    onCloseMembership = onCloseMembership,
                    sharingState = sharingState,
                    onSharingRetry = onSharingRetry,
                    onActivateSharing = onActivateSharing,
                    onPauseSharing = onPauseSharing,
                )
            } else {
                UnavailableDestination(destination = destination)
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun KinlyTopBar() {
    TopAppBar(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = Ocean700,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Kinly",
                    color = Ocean900,
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
        ),
    )
}

@Composable
private fun HomeContent(
    state: BackendStatusUiState,
    onRetry: () -> Unit,
    authState: AuthUiState,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onAuthRetry: () -> Unit,
    circleState: CircleUiState,
    onCircleRetry: () -> Unit,
    onCircleSelect: (java.util.UUID?) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Home",
                style = MaterialTheme.typography.headlineMedium,
                color = Ocean900,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Your circle, at a glance",
                style = MaterialTheme.typography.bodyLarge,
                color = Ink600,
            )
        }

        OceanSkyMapSurface()

        Button(
            onClick = { },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                containerColor = com.kinly.app.ui.theme.Sky500,
                contentColor = Ocean900,
            ),
        ) {
            Icon(Icons.Rounded.LocationOn, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Send a gentle check-in", fontWeight = FontWeight.SemiBold)
        }

        BackendStatusCard(state = state, onRetry = onRetry)
        AuthStatusCard(
            state = authState,
            onSignIn = onSignIn,
            onSignOut = onSignOut,
            onRetry = onAuthRetry,
        )
        if (authState is AuthUiState.SignedIn) {
            CircleContextCard(circleState, onCircleRetry, onCircleSelect)
            ForegroundLocationCard()
        }

        HorizontalDivider(color = Border)

        Text(
            text = "Foreground location sharing is consent-led. Background collection and live maps are not enabled in this build.",
            style = MaterialTheme.typography.bodyMedium,
            color = Ink600,
        )
    }
}

@Composable
private fun OceanSkyMapSurface() {
    Card(
        modifier = Modifier.fillMaxWidth().height(250.dp).semantics {
            contentDescription = "Map area unavailable"
            stateDescription = "Synthetic preview only; no live map or member coordinates"
        },
        colors = CardDefaults.cardColors(containerColor = Sky100),
        border = BorderStroke(1.dp, Border),
        shape = RoundedCornerShape(24.dp),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = Ocean700, modifier = Modifier.size(40.dp))
                Text("Map unavailable in this build", color = Ocean900, fontWeight = FontWeight.SemiBold)
                Text("Live maps and member coordinates are not enabled yet.", color = Ink600, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
internal fun ForegroundLocationCard() {
    Card(
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = "Foreground location sharing status"
            stateDescription = "Ready when you choose to share"
        },
        colors = CardDefaults.cardColors(containerColor = Sky100),
        border = BorderStroke(1.dp, Border),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Foreground location", style = MaterialTheme.typography.titleLarge, color = Ocean900)
            Text("Choose a sharing mode before Kinly requests foreground location access.", color = Ink600)
            Text("No background collection or map is active.", color = Ink600)
        }
    }
}

@Composable
internal fun CircleContextCard(
    state: CircleUiState,
    onRetry: () -> Unit,
    onSelect: (java.util.UUID?) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = "Current circle context"
            stateDescription = when (state) {
                is CircleUiState.Ready -> state.circles.firstOrNull { it.id == state.selectedId }?.name
                    ?: "All circles"
                CircleUiState.Empty -> "No circles"
                CircleUiState.Loading -> "Loading circles"
                CircleUiState.Offline -> "Circles unavailable offline"
                CircleUiState.Unavailable -> "Circles unavailable"
                CircleUiState.SessionEnded -> "Session ended"
                is CircleUiState.Invalid -> state.message
                CircleUiState.SignedOut -> "Signed out"
            }
        },
        colors = CardDefaults.cardColors(containerColor = Sky100),
        border = BorderStroke(1.dp, Border),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Circle context", style = MaterialTheme.typography.titleLarge, color = Ocean900)
            when (state) {
                CircleUiState.Loading -> Text("Loading circles", color = Ink600)
                CircleUiState.Empty -> Text("No circles yet. Create one from Settings.", color = Ink600)
                is CircleUiState.Ready -> {
                    Button(onClick = { onSelect(null) }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                        Text(if (state.selectedId == null) "All circles · selected" else "All circles")
                    }
                    state.circles.forEach { circle ->
                        Button(
                            onClick = { onSelect(circle.id) },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            Text(if (state.selectedId == circle.id) "${circle.name} · selected" else circle.name)
                        }
                    }
                }
                CircleUiState.Offline -> CircleRetry("Circles are unavailable while offline.", onRetry)
                CircleUiState.Unavailable -> CircleRetry("Circles are temporarily unavailable.", onRetry)
                CircleUiState.SessionEnded -> Text("Your session ended. Sign in again.", color = Danger600)
                is CircleUiState.Invalid -> CircleRetry(state.message, onRetry)
                CircleUiState.SignedOut -> Text("Sign in to use private circles.", color = Ink600)
            }
        }
    }
}

@Composable
private fun CircleRetry(message: String, onRetry: () -> Unit) {
    Text(message, color = Ink600)
    Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Retry circles") }
}

@Composable
internal fun CircleManagementScreen(
    state: CircleUiState,
    onRetry: () -> Unit,
    onCreate: (String) -> Unit,
    onRename: (java.util.UUID, String) -> Unit,
    onSelect: (java.util.UUID?) -> Unit,
    onLeave: (java.util.UUID) -> Unit,
    onDelete: (java.util.UUID) -> Unit,
    membershipState: MembershipUiState = MembershipUiState.Idle,
    onManage: (CircleSummary) -> Unit = {},
    onInvite: (CircleSummary, String) -> Unit = { _, _ -> },
    onReviewInvitation: (String) -> Unit = {},
    onAcceptInvitation: () -> Unit = {},
    onDeclineInvitation: () -> Unit = {},
    onCancelInvitation: (CircleSummary, java.util.UUID) -> Unit = { _, _ -> },
    onChangeRole: (CircleSummary, CircleMember, CircleRole) -> Unit = { _, _, _ -> },
    onRemoveMember: (CircleSummary, CircleMember) -> Unit = { _, _ -> },
    onTransferOwnership: (CircleSummary, CircleMember) -> Unit = { _, _ -> },
    onHideInvitationSecret: () -> Unit = {},
    onCloseMembership: () -> Unit = {},
    sharingState: SharingUiState = SharingUiState.Idle,
    onSharingRetry: () -> Unit = {},
    onActivateSharing: (SharingPrecision, SharingDuration, Boolean) -> Unit = { _, _, _ -> },
    onPauseSharing: () -> Unit = {},
) {
    var newName by remember { mutableStateOf("") }
    var incomingSecret by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf<CircleSummary?>(null) }
    confirmation?.let { circle ->
        val deleting = circle.role == CircleRole.OWNER
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = { Text(if (deleting) "Delete circle?" else "Leave circle?") },
            text = { Text(if (deleting) "Everyone will immediately lose access to this circle. This does not delete personal account data." else "You will immediately lose access to this circle.") },
            confirmButton = {
                TextButton(onClick = {
                    if (deleting) onDelete(circle.id) else onLeave(circle.id)
                    confirmation = null
                }) { Text(if (deleting) "Delete circle" else "Leave circle", color = Danger600) }
            },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Cancel") } },
        )
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Private circles", style = MaterialTheme.typography.headlineMedium, color = Ocean900, fontWeight = FontWeight.Bold)
        Text("Membership does not enable location sharing.", color = Ink600)
        OutlinedTextField(
            value = newName,
            onValueChange = { if (it.length <= 80) newName = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Circle name") },
            supportingText = { Text("${newName.length} of 80 characters") },
            singleLine = true,
        )
        Button(
            onClick = { onCreate(newName); newName = "" },
            enabled = newName.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) { Text("Create private circle") }
        OutlinedTextField(
            value = incomingSecret,
            onValueChange = { if (it.length <= 64) incomingSecret = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Invitation secret") },
            supportingText = { Text("Review before joining. Joining never enables location sharing.") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
        )
        Button(
            onClick = { onReviewInvitation(incomingSecret) },
            enabled = incomingSecret.length >= 40,
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) { Text("Review invitation") }
        when (state) {
            CircleUiState.Loading -> CircularProgressIndicator(Modifier.semantics { contentDescription = "Loading circles" })
            CircleUiState.Empty -> Text("No circles yet.", color = Ink600)
            is CircleUiState.Ready -> state.circles.forEach { circle ->
                CircleManagementCard(circle, state.selectedId == circle.id, onRename, onSelect, onManage) {
                    confirmation = circle
                }
            }
            CircleUiState.Offline -> CircleRetry("Circles are unavailable while offline.", onRetry)
            CircleUiState.Unavailable -> CircleRetry("Circles are temporarily unavailable.", onRetry)
            CircleUiState.SessionEnded -> Text("Your session ended. Sign in again.", color = Danger600)
            is CircleUiState.Invalid -> CircleRetry(state.message, onRetry)
            CircleUiState.SignedOut -> Text("Sign in to manage private circles.", color = Ink600)
        }
        SharingControlsCard(
            state = sharingState,
            onRetry = onSharingRetry,
            onActivate = onActivateSharing,
            onPause = onPauseSharing,
        )
        MembershipPanel(
            state = membershipState,
            onInvite = onInvite,
            onAcceptInvitation = onAcceptInvitation,
            onDeclineInvitation = onDeclineInvitation,
            onCancelInvitation = onCancelInvitation,
            onChangeRole = onChangeRole,
            onRemoveMember = onRemoveMember,
            onTransferOwnership = onTransferOwnership,
            onHideInvitationSecret = onHideInvitationSecret,
            onClose = onCloseMembership,
        )
    }
}

@Composable
internal fun SharingControlsCard(
    state: SharingUiState,
    onRetry: () -> Unit,
    onActivate: (SharingPrecision, SharingDuration, Boolean) -> Unit,
    onPause: () -> Unit,
) {
    val ready = state as? SharingUiState.Ready
    var precision by remember(ready?.grant?.precision) {
        mutableStateOf(ready?.grant?.precision ?: SharingPrecision.APPROXIMATE)
    }
    var duration by remember(ready?.grant?.version) { mutableStateOf(SharingDuration.ONGOING) }
    var confirming by remember { mutableStateOf(false) }
    if (confirming && ready != null) {
        val audience = (ready.grant.authorizedAudience + ready.grant.excludedMembers)
            .joinToString { it.displayName ?: it.verifiedEmail }
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Confirm sharing choice") },
            text = {
                Text(
                    "${precision.name.lowercase().replaceFirstChar(Char::uppercase)} sharing will be visible to " +
                        "current confirmed adults in ${ready.circle.name}: ${audience.ifBlank { "no other members yet" }}. " +
                        "New members stay excluded until you confirm again. This build does not collect location or request location permission.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onActivate(precision, duration, true)
                    confirming = false
                }) { Text("Confirm choice") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } },
        )
    }
    Card(
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Your location sharing choice" },
        border = BorderStroke(1.dp, Border),
        colors = CardDefaults.cardColors(containerColor = Sky100),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Your sharing choice", style = MaterialTheme.typography.titleLarge, color = Ocean900)
            Text("Only you can change this choice. Circle administrators cannot override it.", color = Ink600)
            Text("Location collection is not active. No location permission is requested in this build.", color = Ink600)
            when (state) {
                SharingUiState.Idle -> Text("Select a circle to choose sharing.", color = Ink600)
                is SharingUiState.Loading -> CircularProgressIndicator(
                    Modifier.semantics { contentDescription = "Loading sharing choice" },
                )
                is SharingUiState.Offline -> SharingRetry("Sharing controls are unavailable while offline.", onRetry)
                is SharingUiState.Unavailable -> SharingRetry("Sharing controls are temporarily unavailable.", onRetry)
                SharingUiState.SessionEnded -> Text("Your session ended. Sign in again.", color = Danger600)
                SharingUiState.MembershipLost -> Text("You no longer have access to this circle.", color = Danger600)
                is SharingUiState.Invalid -> SharingRetry(state.message, onRetry)
                is SharingUiState.Ready -> {
                    val grant = state.grant
                    Text(
                        if (grant.state == "ACTIVE") "Active: ${grant.precision?.name?.lowercase()}" else "Paused",
                        fontWeight = FontWeight.Bold,
                        color = if (grant.state == "ACTIVE") Fresh600 else Ocean900,
                    )
                    grant.expiresAt?.let { Text("Ends at $it (${grant.expiryTimezone})", color = Ink600) }
                    state.message?.let { Text(it, color = Fresh600) }
                    Text("Choose precision", fontWeight = FontWeight.Bold, color = Ocean900)
                    SharingChoiceRow("Approximate", precision == SharingPrecision.APPROXIMATE) {
                        precision = SharingPrecision.APPROXIMATE
                    }
                    SharingChoiceRow("Precise", precision == SharingPrecision.PRECISE) {
                        precision = SharingPrecision.PRECISE
                    }
                    Text("Choose duration", fontWeight = FontWeight.Bold, color = Ocean900)
                    SharingDuration.entries.forEach { option ->
                        val label = when (option) {
                            SharingDuration.ONGOING -> "Ongoing"
                            SharingDuration.ONE_HOUR -> "1 hour"
                            SharingDuration.EIGHT_HOURS -> "8 hours"
                            SharingDuration.TWENTY_FOUR_HOURS -> "24 hours"
                        }
                        SharingChoiceRow(label, duration == option) { duration = option }
                    }
                    Text("Confirmed audience", fontWeight = FontWeight.Bold, color = Ocean900)
                    if (grant.authorizedAudience.isEmpty()) Text("No other adults confirmed yet.", color = Ink600)
                    grant.authorizedAudience.forEach { member ->
                        Text(member.displayName ?: member.verifiedEmail, color = Ink600)
                    }
                    if (grant.excludedMembers.isNotEmpty()) {
                        Text("Excluded until you confirm again", fontWeight = FontWeight.Bold, color = Ocean900)
                        grant.excludedMembers.forEach { member ->
                            Text(member.displayName ?: member.verifiedEmail, color = Ink600)
                        }
                    }
                    Button(
                        onClick = { confirming = true },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) { Text(if (grant.state == "ACTIVE") "Review and save sharing" else "Review and start sharing") }
                    if (grant.state == "ACTIVE") {
                        TextButton(onClick = onPause, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                            Text("Pause sharing now", color = Danger600)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SharingChoiceRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(48.dp).semantics { stateDescription = if (selected) "Selected" else "Not selected" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        TextButton(onClick = onSelect, modifier = Modifier.weight(1f).height(48.dp)) {
            Text(label, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
        }
    }
}

@Composable
private fun SharingRetry(message: String, onRetry: () -> Unit) {
    Text(message, color = Ink600)
    Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Retry sharing controls") }
}

@Composable
private fun CircleManagementCard(
    circle: CircleSummary,
    selected: Boolean,
    onRename: (java.util.UUID, String) -> Unit,
    onSelect: (java.util.UUID?) -> Unit,
    onManage: (CircleSummary) -> Unit,
    onDestructiveAction: () -> Unit,
) {
    var name by remember(circle.id, circle.name) { mutableStateOf(circle.name) }
    Card(
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "${circle.name}, ${circle.role.name.lowercase()}" },
        border = BorderStroke(1.dp, Border),
        colors = CardDefaults.cardColors(containerColor = Color.White),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(circle.role.name.lowercase().replaceFirstChar(Char::uppercase), color = Ink600)
            if (circle.role == CircleRole.OWNER) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 80) name = it },
                    label = { Text("Circle name") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Button(
                    onClick = { onRename(circle.id, name) },
                    enabled = name.isNotBlank() && name.trim() != circle.name,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) { Text("Save name") }
            } else {
                Text(circle.name, style = MaterialTheme.typography.titleLarge, color = Ocean900)
            }
            Button(onClick = { onSelect(circle.id) }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text(if (selected) "Selected circle" else "Select circle")
            }
            Button(onClick = { onManage(circle) }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text("Manage members")
            }
            TextButton(onClick = onDestructiveAction, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                Text(if (circle.role == CircleRole.OWNER) "Delete circle" else "Leave circle", color = Danger600)
            }
        }
    }
}

private enum class MemberAction { Remove, Transfer }

@Composable
private fun MembershipPanel(
    state: MembershipUiState,
    onInvite: (CircleSummary, String) -> Unit,
    onAcceptInvitation: () -> Unit,
    onDeclineInvitation: () -> Unit,
    onCancelInvitation: (CircleSummary, java.util.UUID) -> Unit,
    onChangeRole: (CircleSummary, CircleMember, CircleRole) -> Unit,
    onRemoveMember: (CircleSummary, CircleMember) -> Unit,
    onTransferOwnership: (CircleSummary, CircleMember) -> Unit,
    onHideInvitationSecret: () -> Unit,
    onClose: () -> Unit,
) {
    if (state == MembershipUiState.Idle) return
    val context = LocalContext.current
    var email by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Pair<CircleMember, MemberAction>?>(null) }
    val ready = state as? MembershipUiState.Ready
    pending?.let { (member, action) ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(if (action == MemberAction.Remove) "Remove member?" else "Transfer ownership?") },
            text = {
                Text(
                    if (action == MemberAction.Remove) "This person will immediately lose future circle access."
                    else "They will become owner and you will become an administrator.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    ready?.let {
                        if (action == MemberAction.Remove) onRemoveMember(it.circle, member)
                        else onTransferOwnership(it.circle, member)
                    }
                    pending = null
                }) { Text(if (action == MemberAction.Remove) "Remove member" else "Transfer ownership", color = Danger600) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } },
        )
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, Border),
        colors = CardDefaults.cardColors(containerColor = Sky100),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (state) {
                MembershipUiState.Idle -> Unit
                is MembershipUiState.Loading -> {
                    Text("Loading ${state.circle.name} members", color = Ink600)
                    CircularProgressIndicator(Modifier.semantics { contentDescription = "Loading members" })
                }
                is MembershipUiState.Error -> {
                    Text(state.message, color = Danger600)
                    Button(onClick = onClose, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Close") }
                }
                is MembershipUiState.Ready -> {
                    Text("${state.circle.name} members", style = MaterialTheme.typography.titleLarge, color = Ocean900)
                    Text("Membership does not enable location sharing.", color = Ink600)
                    state.message?.let { Text(it, color = Fresh600) }
                    state.invitationSecret?.let { secret ->
                        Text("The invitation secret is available once. Copy it now; Kinly has not delivered it.", color = Ink600)
                        Button(
                            onClick = {
                                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                val clip = android.content.ClipData.newPlainText("Kinly invitation", secret)
                                if (android.os.Build.VERSION.SDK_INT >= 33) {
                                    clip.description.extras = android.os.PersistableBundle().apply {
                                        putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
                                    }
                                }
                                clipboard.setPrimaryClip(clip)
                                onHideInvitationSecret()
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) { Text("Copy invitation secret") }
                    }
                    state.review?.let { review ->
                        Text("Invitation to ${review.circleName}", fontWeight = FontWeight.Bold, color = Ocean900)
                        Text("Invited by ${review.inviterDisplayName ?: "a circle manager"}. You will join as Member. Joining does not enable location sharing.", color = Ink600)
                        Button(onClick = onAcceptInvitation, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Accept invitation") }
                        TextButton(onClick = onDeclineInvitation, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Decline invitation", color = Danger600) }
                    }
                    if (state.circle.role != CircleRole.MEMBER) {
                        OutlinedTextField(
                            value = email,
                            onValueChange = { if (it.length <= 320) email = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Verified email") },
                            singleLine = true,
                        )
                        Button(
                            onClick = { onInvite(state.circle, email); email = "" },
                            enabled = email.contains("@"),
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) { Text("Create invitation") }
                    }
                    state.members.forEach { member ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(member.displayName ?: member.verifiedEmail, fontWeight = FontWeight.Bold, color = Ocean900)
                            Text("${member.verifiedEmail} · ${member.role.name.lowercase().replaceFirstChar(Char::uppercase)}", color = Ink600)
                            val ownerCanManage = state.circle.role == CircleRole.OWNER && member.role != CircleRole.OWNER
                            val adminCanRemove = state.circle.role == CircleRole.ADMINISTRATOR && member.role == CircleRole.MEMBER
                            if (ownerCanManage) {
                                TextButton(onClick = {
                                    onChangeRole(state.circle, member, if (member.role == CircleRole.MEMBER) CircleRole.ADMINISTRATOR else CircleRole.MEMBER)
                                }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                                    Text(if (member.role == CircleRole.MEMBER) "Make administrator" else "Make member")
                                }
                                TextButton(onClick = { pending = member to MemberAction.Transfer }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Transfer ownership") }
                            }
                            if (ownerCanManage || adminCanRemove) {
                                TextButton(onClick = { pending = member to MemberAction.Remove }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Remove member", color = Danger600) }
                            }
                        }
                    }
                    state.invitations.forEach { invitation ->
                        Text("${invitation.intendedEmail} · ${invitation.state.lowercase()}", color = Ink600)
                        if (invitation.state == "PENDING") {
                            TextButton(
                                onClick = { onCancelInvitation(state.circle, invitation.id) },
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) { Text("Cancel invitation", color = Danger600) }
                        }
                    }
                    Button(onClick = onClose, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Close member management") }
                }
            }
        }
    }
}

@Composable
internal fun AuthStatusCard(
    state: AuthUiState,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onRetry: () -> Unit,
) {
    val status = when (state) {
        AuthUiState.Checking -> "Checking sign-in status"
        AuthUiState.NotConfigured -> "Sign-in not available in this build"
        AuthUiState.SignedOut -> "Signed out"
        AuthUiState.OpeningBrowser -> "Opening sign-in"
        is AuthUiState.SignedIn -> "Signed in"
        AuthUiState.Cancelled -> "Sign-in cancelled"
        AuthUiState.Expired -> "Session expired"
        AuthUiState.Revoked -> "Session revoked"
        AuthUiState.Offline -> "Offline, sign-in status not confirmed"
        AuthUiState.Unavailable -> "Sign-in service unavailable"
        AuthUiState.Failed -> "Sign-in failed"
    }
    Card(
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = "Kinly sign-in status"
            stateDescription = status
        },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Sky100),
        border = BorderStroke(1.dp, Border),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Account", style = MaterialTheme.typography.titleLarge, color = Ocean900)
            Text(status, style = MaterialTheme.typography.bodyLarge, color = Ocean900)
            when (state) {
                AuthUiState.SignedOut, AuthUiState.Cancelled, AuthUiState.Expired,
                AuthUiState.Revoked,
                AuthUiState.Failed -> Button(
                    onClick = onSignIn,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) { Text("Sign in") }
                is AuthUiState.SignedIn -> {
                    state.displayName?.let { Text(it, color = Ink600) }
                    Button(
                        onClick = onSignOut,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) { Text("Sign out on this device") }
                }
                AuthUiState.Offline, AuthUiState.Unavailable -> Button(
                    onClick = onRetry,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) { Text("Retry sign-in status") }
                AuthUiState.Checking, AuthUiState.OpeningBrowser,
                AuthUiState.NotConfigured -> Unit
            }
        }
    }
}

@Composable
internal fun BackendStatusCard(
    state: BackendStatusUiState,
    onRetry: () -> Unit,
) {
    val statusDescription = when (state) {
        BackendStatusUiState.Checking -> "Checking backend availability"
        BackendStatusUiState.Available -> "Backend available"
        BackendStatusUiState.Unavailable -> "Backend unavailable"
    }
    val containerColor = when (state) {
        BackendStatusUiState.Available -> Fresh100
        BackendStatusUiState.Unavailable -> Danger100
        BackendStatusUiState.Checking -> Sky100
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = "Kinly service status"
                stateDescription = statusDescription
            },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, Border),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Development service",
                style = MaterialTheme.typography.titleLarge,
                color = Ocean900,
                fontWeight = FontWeight.SemiBold,
            )

            when (state) {
                BackendStatusUiState.Checking -> CheckingStatus()
                BackendStatusUiState.Available -> AvailableStatus()
                BackendStatusUiState.Unavailable -> UnavailableStatus(onRetry)
            }
        }
    }
}

@Composable
private fun CheckingStatus() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(
            modifier = Modifier
                .size(28.dp)
                .semantics { contentDescription = "Checking service" },
            color = Ocean700,
            strokeWidth = 3.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text("Checking availability", fontWeight = FontWeight.Medium, color = Ocean900)
            Text("This usually takes only a moment.", color = Ink600)
        }
    }
}

@Composable
private fun AvailableStatus() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = Fresh600,
            modifier = Modifier.size(32.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text("Available", fontWeight = FontWeight.SemiBold, color = Ocean900)
            Text("The development backend reports that it is ready.", color = Ink600)
        }
    }
}

@Composable
private fun UnavailableStatus(onRetry: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = Danger600,
                modifier = Modifier.size(32.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Unavailable", fontWeight = FontWeight.SemiBold, color = Ocean900)
                Text(
                    "Kinly could not confirm that the development backend is ready.",
                    color = Ink600,
                )
            }
        }
        Button(
            onClick = onRetry,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Retry")
        }
    }
}

@Composable
internal fun UnavailableDestination(destination: Destination) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = destination.icon,
            contentDescription = null,
            tint = Ocean700,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = destination.label,
            style = MaterialTheme.typography.headlineSmall,
            color = Ocean900,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Not available in this build. This area will be added through a separately approved feature.",
            style = MaterialTheme.typography.bodyLarge,
            color = Ink600,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun KinlyNavigationBar(
    selected: Destination,
    onSelected: (Destination) -> Unit,
) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
        Destination.entries.forEach { item ->
            NavigationBarItem(
                selected = selected == item,
                onClick = { onSelected(item) },
                icon = { Icon(item.icon, contentDescription = null) },
                label = { Text(item.label) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Color.White,
                    selectedTextColor = Ocean700,
                    indicatorColor = Ocean700,
                    unselectedIconColor = Ocean900,
                    unselectedTextColor = Ocean900,
                ),
            )
        }
    }
}
