package app.gridlink.ui.connect

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.gridlink.ui.gridlink.GridlinkApp
import app.gridlink.ui.theme.GridlinkMaterialSkin

/**
 * First-launch onboarding for Atomic Mail:
 * 1. One-click `@atomicmail.ai` account creation and automatic sign-in.
 * 2. Add any existing account via Email + API Key / JMAP Token.
 * 3. Hand off to [ConnectScreen] for manual JMAP / IMAP / OAuth providers.
 */
@Composable
fun GridlinkSetupHost(
    onConnected: () -> Unit,
    onAdvanced: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ConnectViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val atomicStatus by viewModel.atomicStatus.collectAsStateWithLifecycle()
    val application = LocalContext.current.applicationContext as Application

    LaunchedEffect(state) {
        if (state is ConnectState.Connected) {
            onConnected()
        }
    }

    val busy = state is ConnectState.Connecting || state is ConnectState.Discovering
    val error = (state as? ConnectState.Error)?.message

    GridlinkApp {
        GridlinkMaterialSkin {
            Surface(
                modifier = modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        text = "Atomic Mail",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Create an @atomicmail.ai inbox in one tap, or sign in with an email address and token/key.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    AtomicSetupPanel(
                        busy = busy,
                        atomicStatus = atomicStatus,
                        errorMessage = error,
                        onCreateAtomicAccount = { username ->
                            viewModel.createAtomicMailAccount(username)
                        },
                        onConnectWithToken = { email, tokenOrKey, server, atomicMode ->
                            viewModel.connectWithEmailAndToken(
                                email = email,
                                tokenOrKey = tokenOrKey,
                                server = server,
                                atomicMailMode = atomicMode,
                            )
                        },
                    )

                    TextButton(
                        onClick = onAdvanced,
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.CenterHorizontally),
                    ) {
                        Text("More options (Manual JMAP / IMAP / OAuth)")
                    }
                }
            }
        }
    }
}
