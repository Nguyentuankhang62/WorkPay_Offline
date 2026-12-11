package com.workpay.offline

import android.app.Application
import com.workpay.offline.di.AppContainer

class WorkPayApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
