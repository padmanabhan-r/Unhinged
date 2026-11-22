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
    val state = AppState(
        storage = localStorage(FileTextStore(File(app.filesDir, "records"))),
        welcomed = prefs.getBoolean("welcomed", false),
        onWelcomed = { prefs.edit().putBoolean("welcomed", true).apply() },
        notes = FileTextStore(File(app.filesDir, "notes")),
        reading = ReadingModel(app, store = FileTextStore(File(app.filesDir, "cache"))),
        // Notes about the body, in the app's own storage and nowhere else.
        private = privateStorage(FileTextStore(File(app.filesDir, "private"))),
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
