package com.elegantgeek.egmail

import android.app.Application
import com.elegantgeek.egmail.core.AppGraph

class EgMailApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppGraph.init(this)
    }
}
