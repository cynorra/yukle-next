package com.cynorra.loadly

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import com.cynorra.loadly.ui.screens.LoadDetailScreen
import com.cynorra.loadly.ui.theme.LoadlyTheme

class LoadDetailActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val loadId = intent.getStringExtra(EXTRA_LOAD_ID)
        val themeMode = LoadlyApplication.getThemeMode(this)

        setContent {
            LoadlyTheme(themeMode = themeMode) {
                LoadDetailScreen(
                    loadId = loadId,
                    onBack = { finish() },
                )
            }
        }
    }

    companion object {
        const val EXTRA_LOAD_ID = "load_id"
    }
}
