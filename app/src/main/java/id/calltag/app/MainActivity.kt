package id.calltag.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import id.calltag.app.ui.MainScaffold
import id.calltag.app.ui.screens.OnboardingScreen
import id.calltag.app.ui.theme.CallTagDesign
import id.calltag.app.ui.theme.CallTagTheme
import id.calltag.app.ui.viewmodel.CallTagMainViewModel

class MainActivity : ComponentActivity() {

    private var screenedRequestCounter = 0
    private val pendingScreenedPhone = mutableStateOf<Pair<Int, String>?>(null)
    private val focusSearchToken = mutableIntStateOf(0)

    private fun consumeScreenedPhone(source: Intent?) {
        val phone = source?.getStringExtra("screened_phone")?.trim()?.takeIf { it.isNotEmpty() } ?: return
        source.removeExtra("screened_phone")
        screenedRequestCounter += 1
        pendingScreenedPhone.value = screenedRequestCounter to phone
        focusSearchToken.intValue += 1
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as CallTagApplication
        consumeScreenedPhone(intent)

        setContent {
            val mainViewModel: CallTagMainViewModel = viewModel(
                factory = CallTagMainViewModel.provideFactory(
                    repository = app.repository,
                    preferences = app.preferences,
                    contactSyncManager = app.contactSyncManager
                )
            )
            val onboardingVersion by mainViewModel.onboardingCompletedVersion.collectAsState()
            val screenedRequest = pendingScreenedPhone.value
            LaunchedEffect(screenedRequest) {
                screenedRequest?.let { (_, phone) ->
                    mainViewModel.performPhoneLookup(phone)
                    pendingScreenedPhone.value = null
                }
            }

            val isDarkMode by mainViewModel.isDarkMode.collectAsState()

            CallTagTheme(darkTheme = isDarkMode) {
                val colors = CallTagDesign.colors
                SideEffect {
                    window.statusBarColor = colors.backgroundPrimary.toArgb()
                    window.navigationBarColor = colors.surfaceCard.toArgb()
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !isDarkMode
                        isAppearanceLightNavigationBars = !isDarkMode
                    }
                }
                when {
                    onboardingVersion < 0 -> androidx.compose.foundation.layout.Box(
                        modifier = androidx.compose.ui.Modifier
                            .fillMaxSize()
                            .background(colors.backgroundPrimary)
                    )
                    onboardingVersion < 1 -> OnboardingScreen(viewModel = mainViewModel)
                    else -> MainScaffold(
                        viewModel = mainViewModel,
                        focusSearchToken = focusSearchToken.intValue
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeScreenedPhone(intent)
    }
}
