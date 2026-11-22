package site.hammerlimbo.unhinged.ai

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.remoteconfig.ConfigUpdate
import com.google.firebase.remoteconfig.ConfigUpdateListener
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigException
import com.google.firebase.remoteconfig.remoteConfig
import com.google.firebase.remoteconfig.remoteConfigSettings
import site.hammerlimbo.unhinged.core.AppSettings
import site.hammerlimbo.unhinged.core.DEFAULT_SETTINGS
import site.hammerlimbo.unhinged.core.SettingKeys
import site.hammerlimbo.unhinged.core.toRaw

// Firebase Remote Config: the model name, the instructions and where each feature runs first can be changed in
// the Firebase console and reach the app without a new build. The built-in values are the defaults, so the app
// behaves the same with no connection, with no Firebase, and before the first fetch answers.

object RemoteSettings {
    private var started = false

    private fun use(rc: FirebaseRemoteConfig) {
        val raw = SettingKeys.all.associateWith { rc.getString(it) }
        val remote = SettingKeys.all.any { rc.getValue(it).source == FirebaseRemoteConfig.VALUE_SOURCE_REMOTE }
        AppSettings.apply(raw, remote, rc.info.fetchTimeMillis.takeIf { it > 0 })
    }

    /**
     * Starts Remote Config: uses what the last run fetched, fetches again (at most once an hour), and listens
     * for a change published while the app is open. Does nothing without Firebase. A failure leaves the
     * built-in values in place.
     */
    fun start(context: Context, debug: Boolean) {
        if (started || FirebaseApp.getApps(context).isEmpty()) return
        started = true
        runCatching {
            val rc = Firebase.remoteConfig
            rc.setConfigSettingsAsync(
                remoteConfigSettings {
                    minimumFetchIntervalInSeconds = if (debug) 0 else 3600
                    fetchTimeoutInSeconds = 10
                },
            )
            rc.setDefaultsAsync(DEFAULT_SETTINGS.toRaw()).addOnCompleteListener {
                runCatching { use(rc) }
                rc.fetchAndActivate().addOnCompleteListener { runCatching { use(rc) } }
            }
            rc.addOnConfigUpdateListener(object : ConfigUpdateListener {
                override fun onUpdate(configUpdate: ConfigUpdate) {
                    rc.activate().addOnCompleteListener { runCatching { use(rc) } }
                }

                override fun onError(error: FirebaseRemoteConfigException) = Unit
            })
        }
    }
}
