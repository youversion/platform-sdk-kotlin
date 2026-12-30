package com.youversion.platform.ui.tabs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.youversion.platform.core.YouVersionPlatformConfiguration
import com.youversion.platform.core.api.YouVersionApi
import com.youversion.platform.core.users.model.YouVersionPermissions
import com.youversion.platform.ui.components.SampleBottomBar
import com.youversion.platform.ui.components.SampleDestination
import com.youversion.platform.ui.dataexchange.rememberDataExchangeWithPermissionValues
import com.youversion.platform.ui.signin.SignInViewModel
import com.youversion.platform.ui.theme.linkTextColor
import com.youversion.platform.ui.views.SignInWithYouVersionButton
import kotlinx.coroutines.launch

/**
 * The Profile tab: a sign-in prompt, or the signed-in user's account, granted permissions, and sign-out button.
 *
 * @param onDestinationClick Called when the user picks a tab in the bottom bar.
 * @param modifier The modifier for the whole screen.
 * @param signInViewModel The view model that holds the sign-in state and signs the user out.
 */
@Composable
fun ProfileViewTab(
    onDestinationClick: (SampleDestination) -> Unit,
    modifier: Modifier = Modifier,
    signInViewModel: SignInViewModel = viewModel(),
) {
    val state by signInViewModel.state.collectAsStateWithLifecycle()
    val config by YouVersionPlatformConfiguration.configState.collectAsStateWithLifecycle()
    val avatarUrl = remember(config?.idToken) { YouVersionApi.users.currentUserProfilePicture }
    val account =
        buildProfileAccount(
            isSignedIn = state.isSignedIn,
            userName = state.userName,
            userEmail = state.userEmail,
            avatarUrl = avatarUrl,
            grantedPermissionValues = config?.grantedPermissionValues.orEmpty(),
        )
    val scope = rememberCoroutineScope()
    val sessionId = remember(config) { YouVersionApi.currentSessionId }
    var dataExchangeStatusText by remember(state.isSignedIn, sessionId) {
        mutableStateOf<String?>(null)
    }
    val requestDataExchange = rememberDataExchangeWithPermissionValues()

    LaunchedEffect(Unit) {
        signInViewModel.onAction(SignInViewModel.Action.UpdateSignInState)
    }

    Scaffold(
        modifier = modifier,
        bottomBar = {
            SampleBottomBar(
                currentDestination = SampleDestination.Profile,
                onDestinationClick = onDestinationClick,
            )
        },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
        ) {
            Text(
                text = "Profile",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                modifier =
                    Modifier
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                        .semantics { heading() },
            )
            if (account == null) {
                SignedOutProfile(modifier = Modifier.weight(1f))
            } else {
                SignedInProfile(
                    account = account,
                    dataExchangeStatusText = dataExchangeStatusText,
                    onRequestHighlightsClick = {
                        dataExchangeStatusText = null
                        scope.launch {
                            val result = requestDataExchange(setOf(YouVersionPermissions.HIGHLIGHTS))
                            dataExchangeStatusText = highlightsDataExchangeMessage(result)
                        }
                    },
                    onSignOutClick = {
                        dataExchangeStatusText = null
                        signInViewModel.onAction(SignInViewModel.Action.SignOut())
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SignedOutProfile(modifier: Modifier = Modifier) {
    Column(
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 32.dp, vertical = 24.dp),
    ) {
        ProfileAvatar(avatarUrl = null, size = 96.dp, iconSize = 44.dp)
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Your profile",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Sign in with your YouVersion account to see your profile here.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 260.dp),
        )
        Spacer(modifier = Modifier.height(20.dp))
        Box(
            propagateMinConstraints = true,
            modifier = Modifier.fillMaxWidth(),
        ) {
            SignInWithYouVersionButton(
                permissions = setOf(YouVersionPermissions.PROFILE, YouVersionPermissions.EMAIL),
                stroked = true,
            )
        }
    }
}

@Composable
private fun SignedInProfile(
    account: ProfileAccount,
    dataExchangeStatusText: String?,
    onRequestHighlightsClick: () -> Unit,
    onSignOutClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(24.dp),
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        AccountHeader(account = account)
        GrantedPermissions(
            account = account,
            dataExchangeStatusText = dataExchangeStatusText,
            onRequestHighlightsClick = onRequestHighlightsClick,
        )
        OutlinedButton(
            onClick = onSignOutClick,
            shape = CircleShape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
        ) {
            Text(
                text = "Sign out",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun AccountHeader(account: ProfileAccount) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ProfileAvatar(avatarUrl = account.avatarUrl, size = 64.dp, iconSize = 28.dp)
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = account.name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = account.email,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GrantedPermissions(
    account: ProfileAccount,
    dataExchangeStatusText: String?,
    onRequestHighlightsClick: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(horizontal = 4.dp),
    ) {
        Text(
            text = "Granted permissions",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
        )
        if (account.grantedPermissions.isEmpty()) {
            Text(
                text = "No permissions granted.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        account.grantedPermissions.forEach { permission ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
                Text(text = permission, style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (account.showsRequestHighlights) {
            TextButton(
                colors = ButtonDefaults.textButtonColors(contentColor = linkTextColor),
                contentPadding = PaddingValues(vertical = 8.dp),
                onClick = onRequestHighlightsClick,
            ) {
                Text("Request highlights permission")
            }
        }
        dataExchangeStatusText?.let { text ->
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProfileAvatar(
    avatarUrl: String?,
    size: Dp,
    iconSize: Dp,
) {
    var imageState by remember(avatarUrl) {
        mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        if (avatarUrl != null) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onState = { imageState = it },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (avatarUrl == null || imageState !is AsyncImagePainter.State.Success) {
            Icon(
                Icons.Outlined.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}
