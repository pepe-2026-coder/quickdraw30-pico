package com.pepe.quickdraw30.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.pepe.quickdraw30.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
