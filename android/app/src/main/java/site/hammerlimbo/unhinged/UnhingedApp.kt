package site.hammerlimbo.unhinged

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

class UnhingedApp : Application() {
    override fun onCreate() {
        super.onCreate()
        startAppCheck()
        // The model name, the instructions and where each feature runs first, from Firebase Remote Config.
        site.hammerlimbo.unhinged.ai.RemoteSettings.start(this, BuildConfig.DEBUG)
    }

    /**
     * App Check proves requests come from this app, so the Gemini API behind Firebase AI Logic cannot be
     * called by anyone else with our config. It must be installed before anything calls Firebase AI Logic.
     * Builds made on a computer use a debug token, which the debug provider prints to the log on first run
     * and which is registered in the Firebase console; the Play build uses Play Integrity.
     * With no Firebase config in the build, the app runs without Firebase and this does nothing.
     */
    private fun startAppCheck() {
        if (FirebaseApp.getApps(this).isEmpty()) return
        val appCheck = FirebaseAppCheck.getInstance()
        appCheck.installAppCheckProviderFactory(
            if (BuildConfig.APP_CHECK_DEBUG) DebugAppCheckProviderFactory.getInstance()
            else PlayIntegrityAppCheckProviderFactory.getInstance(),
        )
        if (BuildConfig.APP_CHECK_DEBUG) {
            appCheck.getAppCheckToken(false)
                .addOnSuccessListener { Log.i(TAG, "App Check token issued (${it.token.length} chars)") }
                .addOnFailureListener { Log.w(TAG, "App Check token refused: ${it.message}") }
        }
    }

    private companion object {
        const val TAG = "UnhingedAppCheck"
    }
}
