package site.hammerlimbo.unhinged

import android.app.Application
import android.content.Context
import android.animation.ValueAnimator
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.view.View
import android.view.animation.PathInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.core.splashscreen.SplashScreen
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.splashscreen.SplashScreenViewProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseApp
import site.hammerlimbo.unhinged.ai.ReadingModel
import site.hammerlimbo.unhinged.core.FileTextStore
import site.hammerlimbo.unhinged.core.localStorage
import site.hammerlimbo.unhinged.core.privateStorage
import site.hammerlimbo.unhinged.ui.App
import site.hammerlimbo.unhinged.ui.AppState
import site.hammerlimbo.unhinged.ui.Opening
import site.hammerlimbo.unhinged.ui.OpeningMark
import site.hammerlimbo.unhinged.ui.OpeningTimes
import java.io.File

/** Holds the app's state across rotation. Records are files in the app's own storage. */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("unhinged", Context.MODE_PRIVATE)
    private val storage = localStorage(FileTextStore(File(app.filesDir, "records")))

    private val firebase = FirebaseApp.getApps(app).isNotEmpty()
    private val connectivity = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager

    // The person's Google account, offered and never required, and the old anonymous cloud copy for anyone who had it
    // on. Firebase Auth is only asked who is signed in until someone signs in or sends a report.
    private val backup = site.hammerlimbo.unhinged.sync.Backup(
        storage,
        FileTextStore(File(app.filesDir, "notes")),
        if (firebase) site.hammerlimbo.unhinged.sync.FirestoreCloud() else null,
        viewModelScope,
        online = { connectivity?.activeNetwork != null },
        google = site.hammerlimbo.unhinged.sync.webClientId(app)?.takeIf { firebase }?.let { site.hammerlimbo.unhinged.sync.CredentialGoogleIds(app, it) },
    ).also { it.start() }

    // When the connection comes back, the account catches up at once.
    private val network = object : android.net.ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: android.net.Network) = backup.onOnline()
        override fun onLost(network: android.net.Network) {
            if (connectivity?.activeNetwork == null) backup.onOffline()
        }
    }

    init {
        runCatching { connectivity?.registerDefaultNetworkCallback(network) }
    }

    override fun onCleared() {
        runCatching { connectivity?.unregisterNetworkCallback(network) }
    }

    val state = AppState(
        storage = storage,
        welcomed = prefs.getBoolean("welcomed", false),
        onWelcomed = { prefs.edit().putBoolean("welcomed", true).apply() },
        notes = FileTextStore(File(app.filesDir, "notes")),
        reading = ReadingModel(app, store = FileTextStore(File(app.filesDir, "cache"))),
        // Notes about the body, in the app's own storage and nowhere else.
        private = privateStorage(FileTextStore(File(app.filesDir, "private"))),
        backup = backup,
        region = app.getSystemService(android.telephony.TelephonyManager::class.java).let { phone ->
            site.hammerlimbo.unhinged.core.phoneRegion(
                sim = runCatching { phone?.simCountryIso }.getOrNull(),
                network = runCatching { phone?.networkCountryIso }.getOrNull(),
                localeRegion = java.util.Locale.getDefault().country,
                timeZone = java.util.TimeZone.getDefault().id,
            )
        },
    )
}

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    /** The system's opening screen, kept until the app's own copy of it has been drawn on top. */
    private var splash: SplashScreenViewProvider? = null

    /** Where the mark is while the name comes in under it; null when there is no opening to draw. */
    private var naming by mutableStateOf<OpeningMark?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Before super.onCreate: the opening screen with the mark, then the app's own theme.
        val opening = installSplashScreen()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) open(opening)
        // Edge to edge on a dark ground: light icons in both system bars.
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        setContent {
            Box(Modifier.fillMaxSize()) {
                App(model.state)
                naming?.let { mark ->
                    Opening(mark, onShown = { splash?.remove(); splash = null }, onDone = { naming = null })
                }
            }
        }
    }

    /**
     * A cold start. The system shows the mark from the tap. Once the first screen is drawn underneath and the mark
     * has been seen on its own for a moment, the app draws the same mark in the same place, takes the system's
     * screen away, and the name comes in under the mark before the whole thing lifts ([Opening]). With
     * animations turned off on the phone, the mark is simply removed as soon as the first screen is ready.
     */
    private fun open(opening: SplashScreen) {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            opening.setOnExitAnimationListener { it.remove() }
            return
        }
        // Timed from the start of the process, the nearest the app can see to the tap.
        val started = Process.getStartUptimeMillis()
        opening.setKeepOnScreenCondition { SystemClock.uptimeMillis() - started < OPENING_MS }
        opening.setOnExitAnimationListener { screen ->
            val mark = markOf(screen)
            if (mark == null) {
                lift(screen)
                return@setOnExitAnimationListener
            }
            splash = screen
            naming = mark
        }
    }

    /**
     * Where the system drew the mark, measured from the icon's view. From Android 12 the platform's view shows the
     * middle two thirds of the icon's 108-unit box; before that, the compat library's view holds all of it. Null
     * when the system showed no icon, as it can when the app is started by something other than the launcher.
     */
    private fun markOf(screen: SplashScreenViewProvider): OpeningMark? {
        val icon = runCatching { screen.iconView }.getOrNull() ?: return null
        if (icon.width == 0 || icon.height == 0 || !icon.isAttachedToWindow) return null
        val at = IntArray(2).also(icon::getLocationInWindow)
        val origin = IntArray(2).also { findViewById<View>(android.R.id.content).getLocationInWindow(it) }
        val side = icon.width * if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 1.5f else 1f
        return OpeningMark(Offset(at[0] - origin[0] + icon.width / 2f, at[1] - origin[1] + icon.height / 2f), side)
    }

    /** With no icon to hand over, the plain ground lifts off the first screen the way the opening does. */
    private fun lift(screen: SplashScreenViewProvider) {
        screen.view.animate()
            .alpha(0f)
            .scaleX(1.06f)
            .scaleY(1.06f)
            .setDuration(OpeningTimes.LIFT)
            // CSS ease-in, as on the web and in the overlay.
            .setInterpolator(PathInterpolator(0.42f, 0f, 1f, 1f))
            .withEndAction { screen.remove() }
            .start()
    }

    private companion object {
        /**
         * How long after the process starts the mark is held on its own: the name starts coming in about 0.4 s
         * after the tap, as on the web, and the app is open about 1.1 s after it.
         */
        const val OPENING_MS = 350L
    }
}
