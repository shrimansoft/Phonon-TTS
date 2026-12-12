package com.example

import android.app.Application
import com.example.data.PhononDownloadRepository
import com.example.data.PhononPreferences
import com.example.engine.PhononRuntimeEngine

class PhononApplication : Application() {

  lateinit var preferences: PhononPreferences
    private set

  lateinit var repository: PhononDownloadRepository
    private set

  lateinit var engine: PhononRuntimeEngine
    private set

  override fun onCreate() {
    super.onCreate()
    preferences = PhononPreferences(this)
    repository = PhononDownloadRepository(this)
    engine = PhononRuntimeEngine(this, repository)
  }
}
