package com.example.ui.security

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.security.MessageDigest
import java.security.SecureRandom

object AppLockSecurity {
    fun generateSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun hashPassword(password: String, salt: String): String {
        val spec = javax.crypto.spec.PBEKeySpec(
            password.toCharArray(),
            salt.toByteArray(Charsets.UTF_8),
            12_000,
            256
        )
        val factory = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val bytes = factory.generateSecret(spec).encoded
        return "pbkdf2:" + bytes.joinToString("") { "%02x".format(it) }
    }

    private fun legacySha256(password: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest("$salt:$password".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun verifyPassword(input: String, salt: String, storedHash: String): Boolean {
        if (storedHash.isBlank()) return false
        val candidate = if (storedHash.startsWith("pbkdf2:")) {
            hashPassword(input, salt)
        } else {
            legacySha256(input, salt)
        }
        return MessageDigest.isEqual(
            candidate.toByteArray(Charsets.UTF_8),
            storedHash.toByteArray(Charsets.UTF_8)
        )
    }

    fun isBiometricAvailable(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bm = context.getSystemService(BiometricManager::class.java) ?: return false
            val res = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK)
            res == BiometricManager.BIOMETRIC_SUCCESS
        } else {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        }
    }

    /**
     * Launches native Android BiometricPrompt supporting Fingerprint AND Face Recognition.
     */
    fun promptBiometric(
        context: Context,
        title: String = "Unlock Lumina",
        subtitle: String = "Verify with fingerprint or face recognition",
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            onError("Biometric unlock requires Android 9 or newer. Use your password.")
            return
        }
        try {
            val executor = ContextCompat.getMainExecutor(context)
            val builder = BiometricPrompt.Builder(context)
                .setTitle(title)
                .setSubtitle(subtitle)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
            }
            builder.setNegativeButton("Use Password", executor) { _, _ -> }

            val prompt = builder.build()
            val signal = CancellationSignal()
            prompt.authenticate(
                signal,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        val msg = errString?.toString().orEmpty()
                        if (msg.isNotBlank() &&
                            errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                            errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                        ) {
                            onError(msg)
                        }
                    }

                    override fun onAuthenticationFailed() {
                        onError("Not recognized. Try again or enter your password.")
                    }
                }
            )
        } catch (e: Exception) {
            onError(e.localizedMessage ?: "Biometric prompt unavailable.")
        }
    }
}

@Composable
fun AppLockScreen(
    biometricsEnabled: Boolean,
    passwordSalt: String,
    passwordHash: String,
    onUnlocked: () -> Unit,
) {
    val context = LocalContext.current
    var passwordInput by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    val bioAvailable = remember { AppLockSecurity.isBiometricAvailable(context) }
    val hasPassword = passwordHash.isNotBlank()

    // Automatically trigger fingerprint / face prompt when lock screen appears
    LaunchedEffect(biometricsEnabled, bioAvailable) {
        if (biometricsEnabled && bioAvailable) {
            AppLockSecurity.promptBiometric(
                context = context,
                onSuccess = onUnlocked,
                onError = { errorMessage = it }
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (biometricsEnabled && bioAvailable) Icons.Rounded.Fingerprint else Icons.Rounded.Lock,
                            contentDescription = "Lumina locked",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                Text("Lumina is Locked", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    if (biometricsEnabled && bioAvailable) "Use fingerprint, face recognition, or your password to continue."
                    else "Enter your password to open your library.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (hasPassword) {
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = {
                            passwordInput = it
                            errorMessage = ""
                        },
                        label = { Text("App Password") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showPassword) "Hide password" else "Show password"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("app_lock_password_input")
                    )
                }

                if (errorMessage.isNotBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }

                if (hasPassword) {
                    Button(
                        onClick = {
                            if (AppLockSecurity.verifyPassword(passwordInput, passwordSalt, passwordHash)) {
                                passwordInput = ""
                                errorMessage = ""
                                onUnlocked()
                            } else {
                                errorMessage = "Incorrect password. Try again."
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("app_lock_unlock_button")
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Unlock")
                    }
                }

                if (biometricsEnabled && bioAvailable) {
                    OutlinedButton(
                        onClick = {
                            errorMessage = ""
                            AppLockSecurity.promptBiometric(
                                context = context,
                                onSuccess = onUnlocked,
                                onError = { errorMessage = it }
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("app_lock_biometric_button")
                    ) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Fingerprint / Face Unlock")
                    }
                }

                if (!hasPassword && !(biometricsEnabled && bioAvailable)) {
                    Button(onClick = onUnlocked, shape = RoundedCornerShape(14.dp)) {
                        Text("Continue")
                    }
                }
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}
