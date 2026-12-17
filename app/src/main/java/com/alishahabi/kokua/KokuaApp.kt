package com.alishahabi.kokua

import android.app.Application
import com.alishahabi.kokua.di.AppContainer
import com.alishahabi.kokua.work.WorkScheduler

class KokuaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        WorkScheduler.schedulePeriodic(this)
        WorkScheduler.syncAutomations(this, container.settings.state.value.automations)
    }
}
