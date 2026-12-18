package com.kinly.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.lifecycleScope
import com.kinly.app.auth.AppAuthRepository
import com.kinly.app.auth.AuthConfig
import com.kinly.app.circles.HttpCircleRepository
import com.kinly.app.consent.HttpSharingRepository
import com.kinly.app.presentation.AuthViewModel
import com.kinly.app.presentation.CircleViewModel
import com.kinly.app.presentation.SharingViewModel
import com.kinly.app.data.HttpBackendStatusRepository
import com.kinly.app.presentation.BackendStatusViewModel
import com.kinly.app.ui.KinlyApp
import com.kinly.app.ui.theme.KinlyTheme
import com.kinly.app.location.HttpForegroundLocationRepository
import com.kinly.app.location.QueuedForegroundLocationRepository
import com.kinly.app.location.SharedPreferencesForegroundLocationPendingStore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val authRepository by lazy { AppAuthRepository(applicationContext, AuthConfig.fromBuild()) }
    private val authViewModel: AuthViewModel by viewModels {
        AuthViewModel.factory(authRepository)
    }
    private val circleViewModel: CircleViewModel by viewModels {
        CircleViewModel.factory(HttpCircleRepository(BuildConfig.CIRCLES_URL, authRepository))
    }
    private val sharingViewModel: SharingViewModel by viewModels {
        SharingViewModel.factory(HttpSharingRepository(BuildConfig.CIRCLES_URL, authRepository))
    }
    private val foregroundLocationRepository by lazy {
        QueuedForegroundLocationRepository(
            HttpForegroundLocationRepository(BuildConfig.CIRCLES_URL, authRepository),
            SharedPreferencesForegroundLocationPendingStore(applicationContext),
        )
    }
    private val authLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        authViewModel.complete(result.data)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val repository = HttpBackendStatusRepository(BuildConfig.BACKEND_READINESS_URL)
        val factory = BackendStatusViewModel.factory(repository)

        setContent {
            KinlyTheme {
                val statusViewModel: BackendStatusViewModel = viewModel(factory = factory)
                KinlyApp(
                    viewModel = statusViewModel,
                    authViewModel = authViewModel,
                    circleViewModel = circleViewModel,
                    sharingViewModel = sharingViewModel,
                    onSignIn = {
                        authViewModel.beginSignIn()?.let(authLauncher::launch)
                    },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        lifecycleScope.launch { foregroundLocationRepository.flush() }
    }
}
