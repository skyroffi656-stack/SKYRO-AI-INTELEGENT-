package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.configureAppCheck
import com.example.core.signOutFromSkyro
import com.example.ui.AuthScreen
import com.example.ui.ChatScreen
import com.example.ui.DataControlScreen
import com.example.ui.MainViewModel
import com.example.ui.MediaStudioScreen
import com.example.ui.ProjectsScreen
import com.example.ui.SkyroDestination
import com.example.ui.SkyroDrawerContent
import com.example.ui.theme.MidnightBg
import com.example.ui.theme.SkyroTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent BEFORE Compose UI or ViewModels.
        configureAppCheck(this, intent)

        // STEP 2: Enable dark edge-to-edge matching SKYRO midnight navy.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(MidnightBg.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(MidnightBg.toArgb())
        )

        setContent {
            SkyroTheme {
                Surface(
                    color = MidnightBg,
                    modifier = Modifier.fillMaxSize()
                ) {
                    SkyroAppRoot()
                }
            }
        }
    }
}

@Composable
private fun SkyroAppRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            SkyroWorkspace(
                uid = user.uid,
                userName = user.displayName ?: "SKYRO User",
                userEmail = user.email.orEmpty()
            )
        }
    }
}

@Composable
private fun SkyroWorkspace(
    uid: String,
    userName: String,
    userEmail: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { lazy { CredentialManager.create(context) } }

    val viewModel: MainViewModel = viewModel(
        key = uid,
        factory = MainViewModel.provideFactory(context, uid)
    )

    val destination by viewModel.destination.collectAsStateWithLifecycle()
    val activeChatId by viewModel.activeChatId.collectAsStateWithLifecycle()
    val chatsState by viewModel.chatsState.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val doSignOut: () -> Unit = {
        scope.launch { drawerState.close() }
        signOutFromSkyro(credentialManager.value, scope)
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        scrimColor = Color.Black.copy(alpha = 0.55f),
        drawerContent = {
            SkyroDrawerContent(
                currentDestination = destination,
                activeChatId = activeChatId,
                chatsState = chatsState,
                userName = userName,
                userEmail = userEmail,
                onNewChat = {
                    viewModel.startNewChat()
                    scope.launch { drawerState.close() }
                },
                onSelectDestination = { dest ->
                    viewModel.navigateTo(dest)
                    scope.launch { drawerState.close() }
                },
                onSelectChat = { chatId ->
                    viewModel.openChat(chatId)
                    scope.launch { drawerState.close() }
                },
                onTogglePin = { viewModel.togglePinChat(it) },
                onDeleteChat = { viewModel.deleteChat(it) },
                onSignOut = doSignOut
            )
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when (destination) {
                SkyroDestination.CHAT -> ChatScreen(
                    viewModel = viewModel,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onOpenStudio = { viewModel.navigateTo(SkyroDestination.MEDIA_STUDIO) }
                )

                SkyroDestination.MEDIA_STUDIO -> MediaStudioScreen(
                    viewModel = viewModel,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onNavigateBack = { viewModel.navigateTo(SkyroDestination.CHAT) }
                )

                SkyroDestination.PROJECTS -> ProjectsScreen(
                    viewModel = viewModel,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onOpenSourceChat = { chatId -> viewModel.openChat(chatId) },
                    onNavigateBack = { viewModel.navigateTo(SkyroDestination.CHAT) }
                )

                SkyroDestination.DATA_CONTROL -> DataControlScreen(
                    viewModel = viewModel,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onNavigateBack = { viewModel.navigateTo(SkyroDestination.CHAT) },
                    onDataDeletedSignOut = doSignOut
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 80.dp, start = 16.dp, end = 16.dp)
            )
        }
    }
}
