package com.insou.autoa11y

import android.app.Application
import com.insou.autoa11y.shell.ShellGateway

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        deleteSharedPreferences("a11y_watchdog")
        ShellGateway.init(this)
    }
}
