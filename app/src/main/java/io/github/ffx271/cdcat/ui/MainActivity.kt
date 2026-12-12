package io.github.ffx271.cdcat.ui

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import io.github.ffx271.cdcat.CdcatApp

enum class Screen { HOME, SCAN, REVIEW, PICK, FOLLOW_UP, ALL, SETTINGS }

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as CdcatApp
        // Pick up anything left over from a previous session.
        app.processNow()
        setContent {
            CdcatTheme {
                Surface {
                    App(app)
                }
            }
        }
    }
}

@Composable
fun CdcatTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme(
            primary = Color(0xFF7DDBA9), onPrimary = Color(0xFF003822),
            primaryContainer = Color(0xFF005234), onPrimaryContainer = Color(0xFF99F7C4),
            secondary = Color(0xFFB4CCBC), tertiary = Color(0xFFA3CDDB),
        )
        else -> lightColorScheme(
            primary = Color(0xFF006C47), onPrimary = Color.White,
            primaryContainer = Color(0xFF99F7C4), onPrimaryContainer = Color(0xFF002113),
            secondary = Color(0xFF4D6356), tertiary = Color(0xFF3D6470),
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun App(app: CdcatApp) {
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    val actions = remember(app) { Actions(app) }
    val goHome = { screen = Screen.HOME }

    BackHandler(enabled = screen != Screen.HOME) { goHome() }

    when (screen) {
        Screen.HOME -> HomeScreen(app, navigate = { screen = it })
        Screen.SCAN -> ScanScreen(app, onBack = goHome)
        Screen.REVIEW -> ReviewScreen(app, actions, onBack = goHome)
        Screen.PICK -> PickScreen(app, actions, onBack = goHome)
        Screen.FOLLOW_UP -> FollowUpScreen(app, actions, onBack = goHome)
        Screen.ALL -> AllItemsScreen(app, actions, onBack = goHome)
        Screen.SETTINGS -> SettingsScreen(app, onBack = goHome)
    }
}
