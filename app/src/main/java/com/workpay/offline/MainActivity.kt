package com.workpay.offline

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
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
            WorkPayTheme {
                WorkPayApp(container = appContainer)
            }
        }
    }
}
