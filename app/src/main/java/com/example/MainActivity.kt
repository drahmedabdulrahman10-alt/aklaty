package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.data.local.AklatyDatabase
import com.example.data.local.SettingsStore
import com.example.data.repository.AklatyRepository
import com.example.ui.AklatyApp
import com.example.ui.AklatyViewModel
import com.example.ui.theme.AklatyTheme
import com.example.util.ArabicTtsHelper

class MainActivity : ComponentActivity() {

    private lateinit var ttsHelper: ArabicTtsHelper
    private lateinit var viewModel: AklatyViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )

        val database = AklatyDatabase.getInstance(applicationContext)
        val settingsStore = SettingsStore(applicationContext)
        val repository = AklatyRepository(database, settingsStore)
        viewModel = ViewModelProvider(
            this,
            AklatyViewModel.Factory(repository)
        )[AklatyViewModel::class.java]

        ttsHelper = ArabicTtsHelper(applicationContext)

        setContent {
            AklatyTheme {
                AklatyApp(
                    viewModel = viewModel,
                    ttsHelper = ttsHelper
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::viewModel.isInitialized) {
            viewModel.refreshTodayIfRollover()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::ttsHelper.isInitialized) {
            ttsHelper.shutdown()
        }
    }
}
