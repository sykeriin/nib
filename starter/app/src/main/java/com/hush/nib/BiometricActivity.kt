package com.hush.nib

import android.os.Bundle
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/** The fingerprint prompt needs its own small screen. "Continue" on the red page ends up here. */
class BiometricActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                NibService.instance?.onFingerprint(true); finish()
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                NibService.instance?.onFingerprint(false); finish()
            }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(R.string.stop_continue_finger))
                .setAllowedAuthenticators(AUTH)
                .setNegativeButtonText(getString(R.string.memory_cancel))
                .build()
        )
    }

    companion object {
        const val AUTH = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.BIOMETRIC_STRONG
        fun available(context: android.content.Context) =
            BiometricManager.from(context).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS
    }
}
