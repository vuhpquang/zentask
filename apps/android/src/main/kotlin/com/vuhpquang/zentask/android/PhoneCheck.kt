package com.vuhpquang.zentask.android

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.util.Log
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Whoever holds the phone shows it is theirs (fingerprint, face, or the screen lock's PIN) before another device gets in. */
object OwnerCheck {
    private const val KINDS = BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL

    /** False without a screen lock: then there is nothing to check. */
    fun possible(context: Context): Boolean =
        context.getSystemService(BiometricManager::class.java).canAuthenticate(KINDS) == BiometricManager.BIOMETRIC_SUCCESS

    /** [activity]: the prompt belongs to a window. False when it was cancelled. */
    suspend fun ask(activity: Context, title: String): Boolean = suspendCancellableCoroutine { waiting ->
        val cancel = CancellationSignal()
        waiting.invokeOnCancellation { cancel.cancel() }
        BiometricPrompt.Builder(activity).setTitle(title).setAllowedAuthenticators(KINDS).build().authenticate(
            cancel, activity.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { if (waiting.isActive) waiting.resume(true) }
                override fun onAuthenticationError(code: Int, message: CharSequence) { if (waiting.isActive) waiting.resume(false) }
            },
        )
    }
}

/** Google's own scanner: its camera screen, so ZenTask needs no camera permission. */
object CodeScanner {
    sealed interface Result {
        data class Text(val text: String) : Result
        data object Cancelled : Result
        data object Failed : Result
    }

    fun possible(context: Context): Boolean = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS

    suspend fun scan(activity: Context): Result = suspendCancellableCoroutine { waiting ->
        fun done(r: Result) { if (waiting.isActive) waiting.resume(r) }
        fun failed(e: Exception) {
            Log.w("ZenTaskScan", "scan: ${e.javaClass.simpleName}")
            done(Result.Failed)
        }
        try {
            GmsBarcodeScanning.getClient(activity, GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()).startScan()
                .addOnSuccessListener { code -> done(code.rawValue?.let(Result::Text) ?: Result.Failed) }
                .addOnCanceledListener { done(Result.Cancelled) }
                .addOnFailureListener(::failed)
        } catch (e: Exception) {
            failed(e)
        }
    }
}
