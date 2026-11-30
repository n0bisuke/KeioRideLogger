package com.example.helloandroid

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import com.example.helloandroid.recording.BleShareController
import com.example.helloandroid.recording.RecordingEngine
import com.example.helloandroid.ui.main.MainScreen
import com.example.helloandroid.ui.theme.HelloAndroidTheme

class MainActivity : ComponentActivity() {
  // App-scoped engine: sessions survive teardown while background recording runs.
  private val recorder: RecordingEngine
    get() = (application as KeioApplication).engine

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    enableEdgeToEdge()
    setContent {
      val state by recorder.state.collectAsState()

      val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
          recorder.refreshPermissions()
        }
      val saveLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
          if (uri != null) recorder.saveTo(uri)
        }
      // BLE share: ask for the nearby-devices permissions first; the controller reports a denial.
      val blePermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
          recorder.setBleEnabled(true)
        }

      // With the background switch off the MVP keeps the screen on while recording; with the
      // switch on the session lives in the foreground service and the screen may go off.
      val view = LocalView.current
      DisposableEffect(state.recording, state.backgroundEnabled) {
        view.keepScreenOn = state.recording && !state.backgroundEnabled
        onDispose { view.keepScreenOn = false }
      }

      HelloAndroidTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          MainScreen(
            state = state,
            onStart = recorder::start,
            onStop = { recorder.stop() },
            onSave = { state.savableFileName?.let(saveLauncher::launch) },
            onProbeEnabledChange = recorder::setProbeEnabled,
            mapTiles = recorder.mapTiles,
            onMapEnabledChange = recorder::setMapEnabled,
            onCsvEnabledChange = recorder::setCsvEnabled,
            onBackgroundEnabledChange = recorder::setBackgroundEnabled,
            onDeleteAllSessionFiles = recorder::deleteAllSessionFiles,
            onBleEnabledChange = { enabled ->
              val missing =
                BleShareController.requiredPermissions().filter {
                  checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
                }
              if (enabled && missing.isNotEmpty()) blePermissionLauncher.launch(missing.toTypedArray())
              else recorder.setBleEnabled(enabled)
            },
            onRequestPermissions = {
              permissionLauncher.launch(
                arrayOf(
                  Manifest.permission.ACCESS_FINE_LOCATION,
                  Manifest.permission.ACCESS_COARSE_LOCATION,
                  Manifest.permission.READ_PHONE_STATE,
                  // Denied or missing on API 26..32 with no harm: the notification is optional.
                  Manifest.permission.POST_NOTIFICATIONS,
                )
              )
            },
          )
        }
      }
    }
  }

  override fun onResume() {
    super.onResume()
    // Permissions may have been changed in system settings while away.
    recorder.refreshPermissions()
  }

  override fun onStop() {
    super.onStop()
    // MVP behavior unless the user switched background recording on: the session keeps running in
    // the foreground service, so hiding the screen must not stop it.
    if (!recorder.state.value.backgroundEnabled && !isChangingConfigurations) {
      recorder.stop("background")
    }
  }
}
