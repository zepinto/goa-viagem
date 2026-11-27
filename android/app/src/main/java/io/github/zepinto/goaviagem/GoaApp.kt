package io.github.zepinto.goaviagem

import android.app.Application

class GoaApp : Application() {
    lateinit var tour: Tour
        private set

    override fun onCreate() {
        super.onCreate()
        tour = loadTour(this)
        TourState.loadPlayed(this)
    }
}
