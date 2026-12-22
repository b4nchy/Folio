package app.folio.viewer

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.folio.viewer.data.DocFile
import app.folio.viewer.ui.LocalNavScope
import app.folio.viewer.ui.LocalSharedScope
import app.folio.viewer.ui.home.HomeScreen
import app.folio.viewer.ui.theme.FolioTheme
import app.folio.viewer.ui.theme.Motion
import app.folio.viewer.ui.viewer.ViewerScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val vm: AppViewModel by viewModels()

    /** A document handed to us by another app, waiting for the UI to open it. */
    private val incoming = mutableStateOf<DocFile?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        if (savedInstanceState == null) handleIntent(intent)

        setContent {
            FolioTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    val nav = rememberNavController()
                    val pending = incoming.value
                    LaunchedEffect(pending) {
                        if (pending != null) {
                            vm.remember(pending)
                            nav.openDoc(pending, sharedKey = null)
                            incoming.value = null
                        }
                    }
                    FolioNavHost(nav, vm)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }

    override fun onStop() {
        super.onStop()
        vm.finishDelete()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val uri: Uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND ->
                if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        } ?: return
        val mime = intent?.type
        lifecycleScope.launch {
            val doc = vm.repo.describe(uri, mime)
            if (doc != null) incoming.value = doc
        }
    }
}

fun NavHostController.openDoc(doc: DocFile, sharedKey: String?) {
    navigate("viewer?key=${Uri.encode(doc.key)}&shared=${Uri.encode(sharedKey ?: "")}") {
        launchSingleTop = true
    }
}

@androidx.compose.runtime.Composable
private fun FolioNavHost(nav: NavHostController, vm: AppViewModel) {
    SharedTransitionLayout {
        CompositionLocalProvider(LocalSharedScope provides this) {
            NavHost(
                navController = nav,
                startDestination = "home",
                enterTransition = { fadeIn(tween(Motion.Medium, easing = Motion.EmphasizedDecelerate)) + scaleIn(tween(Motion.Long, easing = Motion.EmphasizedDecelerate), initialScale = 0.96f) },
                exitTransition = { fadeOut(tween(Motion.Short, easing = Motion.EmphasizedAccelerate)) + scaleOut(tween(Motion.Medium), targetScale = 0.97f) },
                popEnterTransition = { fadeIn(tween(Motion.Medium, easing = Motion.EmphasizedDecelerate)) + scaleIn(tween(Motion.Medium), initialScale = 0.97f) },
                popExitTransition = { fadeOut(tween(Motion.Short, easing = Motion.EmphasizedAccelerate)) + scaleOut(tween(Motion.Medium), targetScale = 0.96f) },
            ) {
                composable("home") {
                    CompositionLocalProvider(LocalNavScope provides this) {
                        HomeScreen(vm = vm, onOpen = { doc, sharedKey ->
                            vm.remember(doc)
                            nav.openDoc(doc, sharedKey)
                        })
                    }
                }
                composable(
                    route = "viewer?key={key}&shared={shared}",
                    arguments = listOf(
                        navArgument("key") { type = NavType.StringType },
                        navArgument("shared") { type = NavType.StringType; defaultValue = "" },
                    ),
                ) { entry ->
                    val key = entry.arguments?.getString("key").orEmpty()
                    val shared = entry.arguments?.getString("shared").orEmpty().ifBlank { null }
                    CompositionLocalProvider(LocalNavScope provides this) {
                        ViewerScreen(vm = vm, docKey = key, sharedKey = shared, onBack = { nav.popBackStack() })
                    }
                }
            }
        }
    }
}
