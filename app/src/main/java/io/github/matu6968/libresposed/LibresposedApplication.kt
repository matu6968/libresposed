package io.github.matu6968.libresposed

import android.app.Application
import io.github.matu6968.libresposed.utils.AppSettings

class LibresposedApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppSettings.apply(this)
    }
}
