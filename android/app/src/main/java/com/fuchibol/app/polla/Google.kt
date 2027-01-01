package com.fuchibol.app.polla

import android.content.Context
import android.content.pm.PackageManager
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.*
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import java.security.MessageDigest

/** La hoja de Google para elegir la cuenta. De ahí solo se usan la credencial y el nombre de pila, para proponer un apodo. */
object Google {
    class Cuenta(val credencial: String, val nombre: String)

    /** Nulo si la persona la cierra. */
    suspend fun elegir(actividad: Context, clienteWeb: String): Cuenta? = try {
        val r = CredentialManager.create(actividad).getCredential(actividad, GetCredentialRequest(listOf(GetSignInWithGoogleOption.Builder(clienteWeb).build()))).credential
        if (r !is CustomCredential || r.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) throw Aviso("Google no devolvió una cuenta válida.")
        GoogleIdTokenCredential.createFrom(r.data).let { Cuenta(it.idToken, it.givenName.orEmpty()) }
    } catch (_: GetCredentialCancellationException) { null }
    catch (_: NoCredentialException) { throw Aviso("No hay una cuenta de Google en este teléfono, o no se pudo usar.") }
    catch (_: GetCredentialProviderConfigurationException) { throw Aviso("Este teléfono no tiene los servicios de Google, que hacen falta para entrar.") }
    catch (_: GetCredentialException) { throw Aviso("Google no respondió. Revisa tu conexión y vuelve a intentarlo.") }

    suspend fun olvidar(c: Context) { runCatching { CredentialManager.create(c).clearCredentialState(ClearCredentialStateRequest()) } }

    /** Con qué se identifica la app ante Google: su paquete y la huella de su firma. */
    fun cabeceras(c: Context): Map<String, String> = runCatching {
        val f = (if (android.os.Build.VERSION.SDK_INT >= 28) c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo!!.apkContentsSigners
            else @Suppress("DEPRECATION") c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_SIGNATURES).signatures!!)[0]
        mapOf("X-Android-Package" to c.packageName, "X-Android-Cert" to MessageDigest.getInstance("SHA-1").digest(f.toByteArray()).joinToString("") { "%02X".format(it) })
    }.getOrDefault(emptyMap())
}
