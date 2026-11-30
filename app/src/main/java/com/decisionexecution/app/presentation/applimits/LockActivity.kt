package com.decisionexecution.app.presentation.applimits

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.decisionexecution.app.MainActivity
import com.decisionexecution.app.domain.model.UserPreferences
import com.decisionexecution.app.domain.repository.PreferencesRepository
import com.decisionexecution.app.presentation.navigation.DeepLinks
import com.decisionexecution.app.presentation.theme.VeltoTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Shown over an app that has used up today's time. The only ways out are earning more time or
 * leaving: back goes to the home screen, not into the app.
 */
@AndroidEntryPoint
class LockActivity : ComponentActivity() {

    @Inject lateinit var preferencesRepository: PreferencesRepository

    private val viewModel: LockViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })
        setContent {
            val preferences by preferencesRepository.getPreferences().collectAsState(initial = UserPreferences())
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            VeltoTheme(themeMode = preferences.themeMode, palette = preferences.themePalette, pureBlack = preferences.pureBlack) {
                LockScreen(
                    state = state,
                    onStartFocus = {
                        lifecycleScope.launch {
                            if (viewModel.takeFocusChallenge()) openFocus()
                        }
                    },
                    onBreathingDone = viewModel::onBreathingDone,
                    onOpenApp = ::openLockedApp,
                    onLeave = ::goHome
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Another app hit its limit while this was up. Start over for that one; recreate() would
        // keep the view model, and with it the first app
        if (intent.getStringExtra(EXTRA_PACKAGE) != this.intent.getStringExtra(EXTRA_PACKAGE)) {
            finish()
            startActivity(intent)
        }
    }

    private fun openFocus() {
        startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(DeepLinks.FOCUS), this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        finish()
    }

    private fun openLockedApp() {
        val launch = packageManager.getLaunchIntentForPackage(viewModel.uiState.value.packageName)
        if (launch == null) goHome() else {
            startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
        }
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        const val EXTRA_PACKAGE = "package"

        fun intent(context: Context, packageName: String): Intent =
            Intent(context, LockActivity::class.java)
                .putExtra(EXTRA_PACKAGE, packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
}
