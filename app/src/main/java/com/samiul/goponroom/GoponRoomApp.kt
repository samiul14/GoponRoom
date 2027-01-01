package com.samiul.goponroom

import android.app.Application

class GoponRoomApp : Application() {
    override fun onCreate() {
        super.onCreate()
        FirebaseSetup.init(this)
    }
}
