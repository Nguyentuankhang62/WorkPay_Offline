package com.workpay.offline

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workpay.offline.domain.model.AppAppearanceConfig
import com.workpay.offline.ui.navigation.WorkPayApp
import com.workpay.offline.ui.theme.WorkPayTheme

/**
 * Kế thừa FragmentActivity để tương thích trực tiếp với BiometricPrompt cho khóa bảo mật bảng lương.
 */
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContainer = (application as WorkPayApplication).container
        setContent {
            val appearance by appContainer.preferencesRepository.appearanceConfigFlow
                .collectAsStateWithLifecycle(initialValue = AppAppearanceConfig())
            WorkPayTheme(appearance = appearance) {
                WorkPayApp(container = appContainer)
            }
        }
    }
}
