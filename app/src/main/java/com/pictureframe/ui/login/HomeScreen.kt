package com.pictureframe.ui.login

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pictureframe.data.auth.Provider
import com.pictureframe.ui.AppViewModel
import com.pictureframe.ui.Route
import com.pictureframe.ui.theme.FrameIcons

/** First screen: choose where the photos come from. Also reached from the frame's Home button. */
@Composable
fun HomeScreen(vm: AppViewModel, hasFolder: Boolean) {
    val activity = LocalContext.current as Activity
    val error by vm.loginError.collectAsState()
    val signedIn by vm.signedIn.collectAsState()
    val provider by vm.provider.collectAsState()
    val dropboxIn by vm.dropboxSignedIn.collectAsState()
    val oneDriveIn by vm.oneDriveSignedIn.collectAsState()
    val oneDriveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.completeOneDriveLogin(it.data)
    }
    val oneDriveLogin = { vm.oneDriveLoginIntent()?.let(oneDriveLauncher::launch); Unit }
    val canResume = signedIn && hasFolder

    BackHandler(enabled = canResume) { vm.navigate(Route.SLIDESHOW) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(48.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Picture Frame", style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.height(12.dp))
            Text(
                "Choose where your photos come from. Photos are streamed, not saved, unless you turn on Offline Mode.",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 560.dp),
            )
            Spacer(Modifier.height(32.dp))
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                SourceCard(
                    name = "Dropbox",
                    logo = FrameIcons.Dropbox,
                    color = Color(0xFF0061FF),
                    configured = vm.dropboxConfigured,
                    signedIn = dropboxIn,
                    active = signedIn && provider == Provider.DROPBOX,
                    missing = "DROPBOX_APP_KEY",
                ) { vm.chooseSource(Provider.DROPBOX, activity, oneDriveLogin) }
                SourceCard(
                    name = "OneDrive",
                    logo = FrameIcons.OneDrive,
                    color = Color(0xFF0078D4),
                    configured = vm.oneDriveConfigured,
                    signedIn = oneDriveIn,
                    active = signedIn && provider == Provider.ONEDRIVE,
                    missing = "ONEDRIVE_CLIENT_ID",
                ) { vm.chooseSource(Provider.ONEDRIVE, activity, oneDriveLogin) }
            }
            if (canResume) {
                Spacer(Modifier.height(32.dp))
                Button(onClick = { vm.navigate(Route.SLIDESHOW) }) { Text("Back to frame") }
            }
            error?.let {
                Spacer(Modifier.height(16.dp))
                Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun SourceCard(
    name: String,
    logo: ImageVector,
    color: Color,
    configured: Boolean,
    signedIn: Boolean,
    active: Boolean,
    missing: String,
    onClick: () -> Unit,
) {
    OutlinedCard(
        onClick = onClick,
        enabled = configured,
        modifier = Modifier.width(280.dp).fillMaxHeight(),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(80.dp).clip(CircleShape).background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    logo, contentDescription = null,
                    tint = if (configured) color else Color.Gray,
                    modifier = Modifier.size(48.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(name, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Text(
                when {
                    !configured -> "Not set up in this build. Add $missing and rebuild."
                    active -> "Playing now"
                    signedIn -> "Signed in"
                    else -> "Tap to sign in"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
