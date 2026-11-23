package site.hammerlimbo.unhinged.sync

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/**
 * Google's own account sheet, through Credential Manager. It hands back an ID token for the account chosen, which
 * Firebase Auth signs in with. [serverClientId] is the web client of the Firebase project, from google-services.json.
 */
class CredentialGoogleIds(private val app: Context, private val serverClientId: String) : GoogleIds {
    override suspend fun idToken(activity: Context): String? {
        val option = GetGoogleIdOption.Builder()
            // Every Google account on the phone, not only ones that signed in to this app before.
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(serverClientId)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        return try {
            val credential = CredentialManager.create(activity).getCredential(activity, request).credential
            if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                GoogleIdTokenCredential.createFrom(credential.data).idToken
            } else error("Not a Google account")
        } catch (_: GetCredentialCancellationException) {
            // Closed without choosing: nothing happens.
            null
        }
    }

    override suspend fun forget() {
        CredentialManager.create(app).clearCredentialState(ClearCredentialStateRequest())
    }
}

/** The web client id the google-services plugin writes from google-services.json, or null in a build without one. */
fun webClientId(context: Context): String? {
    // Looked up by name: a fresh clone has no google-services.json, and so no such string, and must still build.
    @Suppress("DiscouragedApi")
    val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
    return if (id == 0) null else context.getString(id).ifBlank { null }
}
