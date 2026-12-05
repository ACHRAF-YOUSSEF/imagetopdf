package tech.youssefachraf.image_to_pdf

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.rememberNavController
import tech.youssefachraf.image_to_pdf.navigation.AppNavGraph
import tech.youssefachraf.image_to_pdf.ui.theme.ImagetopdfTheme
import tech.youssefachraf.image_to_pdf.ui.update.UpdateDialog
import tech.youssefachraf.image_to_pdf.update.UpdateManager

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        setContent {
            ImagetopdfTheme {
                val navController = rememberNavController()
                val updates: UpdateManager = viewModel()
                AppNavGraph(navController = navController, onCheckForUpdates = { updates.check() })
                UpdateDialog(updates)
            }
        }
    }
}
