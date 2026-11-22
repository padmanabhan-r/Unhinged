package site.hammerlimbo.unhinged

import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseApp
import site.hammerlimbo.unhinged.ai.ReadingModel
import site.hammerlimbo.unhinged.core.FileTextStore
import site.hammerlimbo.unhinged.core.localStorage
import site.hammerlimbo.unhinged.core.privateStorage
import site.hammerlimbo.unhinged.ui.App
import site.hammerlimbo.unhinged.ui.AppState
import java.io.File

/** Holds the app's state across rotation. Records are files in the app's own storage. */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("unhinged", Context.MODE_PRIVATE)
    private val storage = localStorage(FileTextStore(File(app.filesDir, "records")))

    // The cloud copy: off until the person turns it on. Firebase is only touched then, or when a report is sent.
    private val backup = site.hammerlimbo.unhinged.sync.Backup(
        storage,
        FileTextStore(File(app.filesDir, "notes")),
        if (FirebaseApp.getApps(app).isEmpty()) null else site.hammerlimbo.unhinged.sync.FirestoreCloud(),
        viewModelScope,
        online = {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            cm?.activeNetwork != null
        },
    ).also { it.start() }

    val state = AppState(
        storage = storage,
        welcomed = prefs.getBoolean("welcomed", false),
        onWelcomed = { prefs.edit().putBoolean("welcomed", true).apply() },
        notes = FileTextStore(File(app.filesDir, "notes")),
        reading = ReadingModel(app, store = FileTextStore(File(app.filesDir, "cache"))),
        // Notes about the body, in the app's own storage and nowhere else.
        private = privateStorage(FileTextStore(File(app.filesDir, "private"))),
        backup = backup,
    )
}

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge to edge on a dark ground: light icons in both system bars.
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        setContent { App(model.state) }
    }
}
