package com.duelarena.app

import android.app.Application
import com.duelarena.app.di.AppContainer

class DuelArenaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
