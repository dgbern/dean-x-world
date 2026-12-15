package com.deanxworld

import android.app.Application
import com.deanxworld.di.AppContainer

class DeanWorldApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
