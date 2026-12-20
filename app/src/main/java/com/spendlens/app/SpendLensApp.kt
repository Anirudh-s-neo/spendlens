package com.spendlens.app

import android.app.Application
import com.spendlens.app.data.db.AppDatabase

class SpendLensApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Open the database eagerly so the first frame does not pay for it.
        AppDatabase.get(this)
    }
}
