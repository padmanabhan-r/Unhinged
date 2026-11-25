package site.hammerlimbo.unhinged.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import site.hammerlimbo.unhinged.ai.DeviceStatus
import site.hammerlimbo.unhinged.ai.ReadingModel
import site.hammerlimbo.unhinged.core.CloudProblem
import site.hammerlimbo.unhinged.core.DeviceModel
import site.hammerlimbo.unhinged.core.ReaderState
import site.hammerlimbo.unhinged.core.readerState

/** The last problem the cloud reported, shared by every screen that asks it. Forgotten after ten minutes. */
object CloudHealth {
    var problem by mutableStateOf<CloudProblem?>(null)
        private set
    private var at = 0L

    fun note(problem: CloudProblem?) {
        this.problem = problem
        at = System.currentTimeMillis()
    }

    fun current(): CloudProblem? {
        if (problem != null && System.currentTimeMillis() - at > 10 * 60_000) problem = null
        return problem
    }
}

/** The reader's state, kept current as the connection and the phone's model change. */
@Composable
fun rememberReaderState(reading: ReadingModel?): ReaderState {
    val context = LocalContext.current
    var online by remember { mutableStateOf(isOnline(context)) }
    var device by remember { mutableStateOf<DeviceModel?>(null) }

    DisposableEffect(Unit) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { online = true }
            override fun onLost(network: Network) { online = isOnline(context) }
        }
        runCatching { cm.registerDefaultNetworkCallback(callback) }
        onDispose { runCatching { cm.unregisterNetworkCallback(callback) } }
    }
    LaunchedEffect(reading) {
        while (true) {
            device = when (reading?.status()) {
                DeviceStatus.AVAILABLE -> DeviceModel.AVAILABLE
                DeviceStatus.DOWNLOADABLE -> DeviceModel.DOWNLOADABLE
                DeviceStatus.DOWNLOADING -> DeviceModel.DOWNLOADING
                else -> DeviceModel.NONE
            }
            if (device != DeviceModel.DOWNLOADING) break
            delay(5000)
        }
    }
    return readerState(device, online, CloudHealth.current(), configured = reading?.available == true)
}

internal fun isOnline(context: Context): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}
