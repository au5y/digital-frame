package com.pictureframe.ui.login

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pictureframe.ui.AppViewModel

@Composable
fun LoginScreen(vm: AppViewModel) {
    val activity = LocalContext.current as Activity
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().padding(48.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Picture Frame", style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.height(16.dp))
            Text(
                "Sign in to Dropbox or OneDrive, pick a folder, and this tablet becomes a picture frame. " +
                    "Photos are streamed, not saved, unless you turn on Offline Mode.",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 560.dp),
            )
            Spacer(Modifier.height(32.dp))
            val error by vm.loginError.collectAsState()
            val oneDrive = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                vm.completeOneDriveLogin(it.data)
            }
            if (vm.dropboxConfigured) {
                Button(onClick = { vm.startDropboxLogin(activity) }, Modifier.widthIn(min = 280.dp)) {
                    Text("Sign in with Dropbox")
                }
            }
            if (vm.oneDriveConfigured) {
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { vm.oneDriveLoginIntent()?.let(oneDrive::launch) },
                    Modifier.widthIn(min = 280.dp),
                ) { Text("Sign in with OneDrive") }
            }
            if (!vm.dropboxConfigured && !vm.oneDriveConfigured) {
                Text(
                    "DROPBOX_APP_KEY or ONEDRIVE_CLIENT_ID is missing. Add one to local.properties and rebuild.",
                    color = MaterialTheme.colorScheme.error,
                )
            }
            error?.let {
                Spacer(Modifier.height(16.dp))
                Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            }
        }
    }
}
