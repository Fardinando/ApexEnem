package com.apexenem.android.data

import android.app.Activity
import android.util.Log
import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPasswordOption
import androidx.credentials.PasswordCredential
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException

/**
 * Senhas salvas no Google (Credential Manager). O vínculo com o site vem de
 * https://www.apexenem.com.br/.well-known/assetlinks.json, que lista o certificado do app.
 */
object SavedPasswords {
    private const val TAG = "SavedPasswords"

    sealed interface Result {
        data class Found(val email: String, val password: String) : Result
        data object None : Result
        data object Cancelled : Result
        data object Unavailable : Result
    }

    /** Abre a folha do sistema com as senhas salvas; o usuário escolhe a conta. */
    suspend fun pick(activity: Activity): Result = try {
        val req = GetCredentialRequest.Builder().addCredentialOption(GetPasswordOption()).build()
        val c = CredentialManager.create(activity).getCredential(activity, req).credential
        if (c is PasswordCredential) Result.Found(c.id, c.password) else Result.None
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: GetCredentialCancellationException) {
        Result.Cancelled
    } catch (e: NoCredentialException) {
        Log.i(TAG, "sem senha salva: ${e.message}"); Result.None
    } catch (e: Exception) {
        Log.w(TAG, "${e.javaClass.simpleName}: ${e.message}"); Result.Unavailable
    }

    /** Oferece salvar a senha depois de um login que deu certo. Recusar não é erro. */
    suspend fun offerSave(activity: Activity, email: String, password: String) {
        try {
            CredentialManager.create(activity).createCredential(activity, CreatePasswordRequest(email, password))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.i(TAG, "nao salvou: ${e.javaClass.simpleName}")
        }
    }
}
