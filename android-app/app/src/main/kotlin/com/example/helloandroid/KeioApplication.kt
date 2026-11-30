package com.example.helloandroid

import android.app.Application
import com.example.helloandroid.recording.RecordingEngine

/**
 * Holds the app-scoped recording engine: sessions survive the activity being destroyed while
 * background recording runs, and the foreground service reads the same engine.
 */
class KeioApplication : Application() {
  // Lazy: getFilesDir() etc. are only valid once the base context is attached, so the engine must
  // not be built inside the Application constructor.
  val engine: RecordingEngine by lazy { RecordingEngine(this) }
}
