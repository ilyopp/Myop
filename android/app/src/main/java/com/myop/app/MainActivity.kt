package com.myop.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.myop.app.ui.LanguageScreen
import com.myop.app.ui.MyopApp
import com.myop.app.ui.UpdatesChoiceScreen
import com.myop.app.ui.theme.MyopTheme

class MainActivity : ComponentActivity() {
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Language.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permissions.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        Updater.launchCheck(applicationContext)
        setContent {
            val player: PlayerViewModel = viewModel()
            val accent by player.accent.collectAsStateWithLifecycle()
            var chosen by remember { mutableStateOf(Language.chosen(this) != null) }
            var updates by remember { mutableStateOf(Updater.auto(this) != null) }
            MyopTheme(accent = accent) {
                when {
                    !chosen -> LanguageScreen { chosen = true }
                    !updates -> UpdatesChoiceScreen {
                        updates = true
                        Updater.launchCheck(applicationContext)
                    }
                    else -> MyopApp()
                }
            }
        }
    }
}
