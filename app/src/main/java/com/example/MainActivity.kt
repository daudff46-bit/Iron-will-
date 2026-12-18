package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.DisciplineScreen
import com.example.ui.DisciplineViewModel
import com.example.ui.IronWillStartupIntro
import com.example.ui.theme.IronWillTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle =
        SystemBarStyle.auto(
          android.graphics.Color.TRANSPARENT,
          android.graphics.Color.TRANSPARENT,
        ),
      navigationBarStyle =
        SystemBarStyle.auto(
          android.graphics.Color.TRANSPARENT,
          android.graphics.Color.TRANSPARENT,
        ),
    )
    setContent {
      IronWillTheme {
        val viewModel: DisciplineViewModel = viewModel()
        val showStartupIntro by viewModel.showStartupIntro.collectAsStateWithLifecycle()

        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
          DisciplineScreen(viewModel = viewModel)

          if (showStartupIntro) {
            IronWillStartupIntro(
              onFinished = { viewModel.markStartupIntroFinished() },
            )
          }
        }
      }
    }
  }
}
