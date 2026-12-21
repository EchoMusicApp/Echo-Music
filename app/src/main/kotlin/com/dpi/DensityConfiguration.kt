package com.dpi

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.util.Log
import kotlin.math.roundToInt
import timber.log.Timber

internal class DensityConfiguration(private val densityScale: Float) : ActivityLifecycleManager() {

  private var originalDensityDpi: Int = 0
  private var lastAppliedDensityDpi: Int = 0

  @SuppressLint("LogNotTimber")
  fun applyDensityScaling(context: Context) {
    if (densityScale == 1.0f) return

    try {
      onCreate()
      val resources = context.resources
      val config = Configuration(resources.configuration)
      originalDensityDpi = config.densityDpi
      updateDensityDpi(config, resources)
    } catch (e: Exception) {
      Log.w(TAG, "Failed to apply configuration", e)
    }
  }

  override fun onInit(application: Application): Boolean {
    application.registerComponentCallbacks(
      object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
          if (densityScale == 1.0f) return
          if (newConfig.densityDpi > 0 && newConfig.densityDpi != lastAppliedDensityDpi) {
            originalDensityDpi = newConfig.densityDpi
          }
          try {
            updateDensityDpi(application.resources.configuration, application.resources)
          } catch (e: Exception) {
            Timber.tag(TAG).w(e, "Failed to update density for application")
          }
          forEachActiveActivity(::applyDensityToActivity)
        }

        override fun onLowMemory() {}
      },
    )
    return true
  }

  fun onActivityConfigurationChanged(activity: Activity, newConfig: Configuration) {
    if (densityScale == 1.0f) return
    if (newConfig.densityDpi > 0 && newConfig.densityDpi != lastAppliedDensityDpi) {
      originalDensityDpi = newConfig.densityDpi
    }
    try {
      updateDensityDpi(newConfig, activity.resources)
    } catch (e: Exception) {
      Timber.tag(TAG).w(e, "Failed to update density on configuration change")
    }
  }

  private fun updateDensityDpi(config: Configuration, resources: Resources) {
    if (originalDensityDpi <= 0) return
    val newDensityDpi = (originalDensityDpi * densityScale).roundToInt()
    lastAppliedDensityDpi = newDensityDpi
    config.densityDpi = newDensityDpi
    Timber.tag(TAG).i("Updated densityDpi to: $newDensityDpi")
    @Suppress("DEPRECATION") resources.updateConfiguration(config, resources.displayMetrics)
  }

  override fun onActivityCreated(activity: Activity) {
    applyDensityToActivity(activity)
  }

  override fun onActivityResumed(activity: Activity) {
    applyDensityToActivity(activity)
  }

  override fun onActivityStarted(activity: Activity) {
    applyDensityToActivity(activity)
  }

  override fun onActivityTimer(activity: Activity) {
    if (densityScale != 1.0f && activity.resources.configuration.densityDpi != lastAppliedDensityDpi) {
      applyDensityToActivity(activity)
    }
  }

  private fun applyDensityToActivity(activity: Activity) {
    try {
      val currentDpi = activity.resources.configuration.densityDpi
      if (currentDpi > 0 && currentDpi != lastAppliedDensityDpi) {
        originalDensityDpi = currentDpi
      }
      updateDensityDpi(activity.resources.configuration, activity.resources)
    } catch (e: Exception) {
      Timber.tag(TAG).w(e, "Failed to update density for activity")
    }
  }

  companion object {
    private val TAG = DensityConfiguration::class.java.simpleName
  }
}
