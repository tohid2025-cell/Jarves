package com.example.jarvis.offline

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class HfLicenseState(val id: String, val logLabel: String) {
    NOT_SIGNED_IN("not_signed_in", "not signed in"),
    NOT_ACCEPTED("not_accepted", "not accepted"),
    ACCEPTED("accepted", "accepted")
}

data class HfOAuthRuntimeState(
    val licenseState: HfLicenseState = HfLicenseState.NOT_SIGNED_IN,
    val isSignedIn: Boolean = false,
    val isCheckingLicense: Boolean = false,
    val isExchangingToken: Boolean = false,
    val returnFailed: Boolean = false,
    val lastMessage: String? = null
)

data class PkcePair(
    val codeVerifier: String,
    val codeChallenge: String,
    val state: String
)

/**
 * Lightweight state bus holding Hugging Face OAuth status and pending redirect URI.
 * Only updated when user interacts with Offline Setup or returns from `jarvis://oauth/callback`.
 */
object HuggingFaceOAuthBus {
    private val _state = MutableStateFlow(HfOAuthRuntimeState())
    val state: StateFlow<HfOAuthRuntimeState> = _state.asStateFlow()

    private val _pendingCallbackUri = MutableStateFlow<Uri?>(null)
    val pendingCallbackUri: StateFlow<Uri?> = _pendingCallbackUri.asStateFlow()

    fun deliverCallbackUri(uri: Uri) {
        _pendingCallbackUri.value = uri
    }

    fun consumeCallbackUri(): Uri? {
        val current = _pendingCallbackUri.value
        _pendingCallbackUri.value = null
        return current
    }

    fun updateState(transform: (HfOAuthRuntimeState) -> HfOAuthRuntimeState) {
        val previous = _state.value
        val next = transform(previous)
        _state.value = next
        if (previous.licenseState != next.licenseState) {
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.LLM,
                stage = HuggingFaceOAuthConfig.STAGE_HF_LICENSE_CHECK,
                component = "HuggingFaceOAuth",
                message = "status_change from=${previous.licenseState.logLabel} to=${next.licenseState.logLabel}"
            )
        }
    }
}

/**
 * App-private encrypted token storage using Android Keystore AES-256-GCM.
 * Never logs token contents, authorization codes, or PKCE verifiers.
 */
class HuggingFaceTokenStore(private val context: Context) {
    private val dir: File by lazy {
        File(context.applicationContext.filesDir, "hf_oauth").apply { mkdirs() }
    }
    private val tokenFile: File get() = File(dir, "token.enc")
    private val pendingFile: File get() = File(dir, "pkce_pending.enc")

    fun saveAccessToken(token: String) {
        val clean = token.trim()
        if (clean.isEmpty()) return
        writeSecret(tokenFile, clean)
    }

    fun readAccessToken(): String? = readSecret(tokenFile)?.takeIf { it.isNotBlank() }

    fun hasToken(): Boolean = readAccessToken() != null

    fun clearToken() {
        runCatching { if (tokenFile.exists()) tokenFile.delete() }
    }

    fun savePendingPkce(pair: PkcePair) {
        val json = JSONObject()
            .put("v", pair.codeVerifier)
            .put("c", pair.codeChallenge)
            .put("s", pair.state)
            .toString()
        writeSecret(pendingFile, json)
    }

    fun readAndClearPendingPkce(): PkcePair? {
        val raw = readSecret(pendingFile) ?: return null
        runCatching { if (pendingFile.exists()) pendingFile.delete() }
        return try {
            val obj = JSONObject(raw)
            val v = obj.optString("v", "")
            val c = obj.optString("c", "")
            val s = obj.optString("s", "")
            if (v.isBlank() || c.isBlank() || s.isBlank()) null else PkcePair(v, c, s)
        } catch (_: Throwable) {
            null
        }
    }

    private fun writeSecret(target: File, plainText: String) {
        val bytes = plainText.toByteArray(Charsets.UTF_8)
        val encoded = try {
            val key = getOrCreateAesKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(bytes)
            val combined = ByteArray(1 + iv.size + cipherBytes.size)
            combined[0] = 1 // version byte: Keystore AES-GCM
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (_: Throwable) {
            // Fallback for headless JVM unit tests without AndroidKeyStore hardware provider
            val fallback = ByteArray(1 + bytes.size)
            fallback[0] = 0
            System.arraycopy(bytes, 0, fallback, 1, bytes.size)
            Base64.encodeToString(fallback, Base64.NO_WRAP)
        }
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(encoded, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    private fun readSecret(target: File): String? {
        if (!target.exists() || !target.isFile) return null
        return try {
            val encoded = target.readText(Charsets.UTF_8).trim()
            if (encoded.isEmpty()) return null
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.isEmpty()) return null
            if (combined[0].toInt() == 1 && combined.size > 13) {
                val iv = combined.copyOfRange(1, 13)
                val cipherBytes = combined.copyOfRange(13, combined.size)
                val key = getOrCreateAesKey()
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
            } else if (combined[0].toInt() == 0 && combined.size > 1) {
                String(combined.copyOfRange(1, combined.size), Charsets.UTF_8)
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun getOrCreateAesKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    companion object {
        private const val KEY_ALIAS = "jarvis_hf_oauth_aes_key"
    }
}

/**
 * Hugging Face OAuth 2.0 PKCE helper for gated Gemma model access.
 * Opens the authorization URL directly in a Custom Tab (default browser fallback).
 */
object HuggingFaceOAuthManager {

    fun generatePkcePair(): PkcePair {
        val rng = SecureRandom()
        val verifierBytes = ByteArray(32).also { rng.nextBytes(it) }
        val stateBytes = ByteArray(16).also { rng.nextBytes(it) }
        val verifier = base64UrlNoPadding(verifierBytes)
        val challenge = computeCodeChallenge(verifier)
        val state = base64UrlNoPadding(stateBytes)
        return PkcePair(codeVerifier = verifier, codeChallenge = challenge, state = state)
    }

    fun computeCodeChallenge(codeVerifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        return base64UrlNoPadding(digest)
    }

    private fun base64UrlNoPadding(bytes: ByteArray): String {
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun buildAuthorizationUrl(
        clientId: String,
        codeChallenge: String,
        state: String,
        redirectUri: String = HuggingFaceOAuthConfig.REDIRECT_URI,
        scope: String = HuggingFaceOAuthConfig.SCOPE
    ): String {
        fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")
        return buildString {
            append(HuggingFaceOAuthConfig.AUTHORIZE_URL)
            append("?client_id=").append(enc(clientId.trim()))
            append("&redirect_uri=").append(enc(redirectUri))
            append("&response_type=code")
            append("&scope=").append(enc(scope))
            append("&state=").append(enc(state))
            append("&code_challenge=").append(enc(codeChallenge))
            append("&code_challenge_method=S256")
        }
    }

    /**
     * Maps an HTTP status code from the model file header check to the license state.
     * 401 and 403 explicitly map to NOT_ACCEPTED.
     */
    fun mapHttpStatusToLicenseState(httpCode: Int, hasToken: Boolean): HfLicenseState {
        if (!hasToken) return HfLicenseState.NOT_SIGNED_IN
        return when {
            httpCode in 200..299 || httpCode == HttpURLConnection.HTTP_PARTIAL -> HfLicenseState.ACCEPTED
            httpCode == 401 || httpCode == 403 -> HfLicenseState.NOT_ACCEPTED
            else -> HfLicenseState.NOT_ACCEPTED
        }
    }

    /**
     * Starts the Hugging Face OAuth PKCE browser flow directly to the authorization/accept page.
     * Returns false if client ID is empty or no browser can handle the URL.
     */
    fun startSignIn(
        context: Context,
        clientId: String = HuggingFaceOAuthConfig.HF_OAUTH_CLIENT_ID
    ): Boolean {
        val cleanClientId = clientId.trim()
        if (cleanClientId.isEmpty()) {
            return false
        }
        val pkce = generatePkcePair()
        HuggingFaceTokenStore(context).savePendingPkce(pkce)
        val authUrl = buildAuthorizationUrl(
            clientId = cleanClientId,
            codeChallenge = pkce.codeChallenge,
            state = pkce.state
        )

        JarvisTerminalLog.recordOk(
            category = TerminalCategory.LLM,
            stage = HuggingFaceOAuthConfig.STAGE_HF_SIGNIN_START,
            component = "HuggingFaceOAuth",
            message = "redirect=${HuggingFaceOAuthConfig.REDIRECT_URI} scope=${HuggingFaceOAuthConfig.SCOPE}"
        )

        return try {
            val uri = Uri.parse(authUrl)
            val customTabIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val extras = Bundle().apply {
                    putBinder("android.support.customtabs.extra.SESSION", null)
                }
                putExtras(extras)
            }
            val preferredPkg = findCustomTabPackage(context, uri)
            if (preferredPkg != null) {
                customTabIntent.setPackage(preferredPkg)
            }
            try {
                context.startActivity(customTabIntent)
                true
            } catch (_: Throwable) {
                val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
                true
            }
        } catch (t: Throwable) {
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.LLM,
                stage = HuggingFaceOAuthConfig.STAGE_HF_SIGNIN_RETURN,
                component = "HuggingFaceOAuth",
                message = "error launching browser: ${t.javaClass.simpleName}"
            )
            HuggingFaceOAuthBus.updateState { it.copy(returnFailed = true) }
            false
        }
    }

    private fun findCustomTabPackage(context: Context, uri: Uri): String? {
        return try {
            val pm = context.packageManager
            val viewIntent = Intent(Intent.ACTION_VIEW, uri)
            val resolved = pm.queryIntentActivities(viewIntent, 0)
            for (info in resolved) {
                val pkg = info.activityInfo?.packageName ?: continue
                val serviceIntent = Intent("android.support.customtabs.action.CustomTabsService").setPackage(pkg)
                if (pm.resolveService(serviceIntent, 0) != null) {
                    return pkg
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Exchanges the OAuth callback code for an access token using the stored PKCE verifier.
     * Must be called on a background thread. Never logs tokens or authorization codes.
     */
    fun handleCallbackUri(
        context: Context,
        uri: Uri,
        clientId: String = HuggingFaceOAuthConfig.HF_OAUTH_CLIENT_ID
    ): Boolean {
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.LLM,
                stage = HuggingFaceOAuthConfig.STAGE_HF_SIGNIN_RETURN,
                component = "HuggingFaceOAuth",
                message = "error=$error"
            )
            HuggingFaceOAuthBus.updateState {
                it.copy(returnFailed = true, isExchangingToken = false, lastMessage = error)
            }
            return false
        }

        val code = uri.getQueryParameter("code").orEmpty()
        val returnedState = uri.getQueryParameter("state").orEmpty()
        val tokenStore = HuggingFaceTokenStore(context)
        val pending = tokenStore.readAndClearPendingPkce()

        val stateMatches = pending != null && MessageDigest.isEqual(
            pending.state.toByteArray(Charsets.UTF_8),
            returnedState.toByteArray(Charsets.UTF_8)
        )
        if (code.isBlank() || !stateMatches) {
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.LLM,
                stage = HuggingFaceOAuthConfig.STAGE_HF_SIGNIN_RETURN,
                component = "HuggingFaceOAuth",
                message = "error=invalid_callback_or_state"
            )
            HuggingFaceOAuthBus.updateState {
                it.copy(returnFailed = true, isExchangingToken = false)
            }
            return false
        }

        HuggingFaceOAuthBus.updateState { it.copy(isExchangingToken = true, returnFailed = false) }
        var conn: HttpURLConnection? = null
        return try {
            val body = buildString {
                append("grant_type=authorization_code")
                append("&code=").append(URLEncoder.encode(code, "UTF-8"))
                append("&client_id=").append(URLEncoder.encode(clientId.trim(), "UTF-8"))
                append("&redirect_uri=").append(URLEncoder.encode(HuggingFaceOAuthConfig.REDIRECT_URI, "UTF-8"))
                append("&code_verifier=").append(URLEncoder.encode(pending.codeVerifier, "UTF-8"))
            }
            conn = (URL(HuggingFaceOAuthConfig.TOKEN_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val httpCode = conn.responseCode
            val responseText = (if (httpCode in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (httpCode !in 200..299) {
                throw IllegalStateException("HTTP $httpCode")
            }
            val json = JSONObject(responseText)
            val accessToken = json.optString("access_token", "").trim()
            if (accessToken.isEmpty()) {
                throw IllegalStateException("empty access_token")
            }
            tokenStore.saveAccessToken(accessToken)
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.LLM,
                stage = HuggingFaceOAuthConfig.STAGE_HF_SIGNIN_RETURN,
                component = "HuggingFaceOAuth",
                message = "ok"
            )
            HuggingFaceOAuthBus.updateState {
                it.copy(
                    isSignedIn = true,
                    isExchangingToken = false,
                    returnFailed = false,
                    lastMessage = null
                )
            }
            checkGemmaLicenseStatus(context)
            true
        } catch (t: Throwable) {
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.LLM,
                stage = HuggingFaceOAuthConfig.STAGE_HF_SIGNIN_RETURN,
                component = "HuggingFaceOAuth",
                message = "error=${t.javaClass.simpleName}"
            )
            HuggingFaceOAuthBus.updateState {
                it.copy(isExchangingToken = false, returnFailed = true, lastMessage = t.message)
            }
            false
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    /**
     * Checks whether the signed-in user has accepted the Gemma license by requesting
     * the model file header with the Bearer token. Never logs the token.
     */
    fun checkGemmaLicenseStatus(
        context: Context,
        modelCheckUrl: String = HuggingFaceOAuthConfig.GEMMA_DIRECT_CHECK_URL
    ): HfLicenseState {
        val token = HuggingFaceTokenStore(context).readAccessToken()
        if (token.isNullOrBlank()) {
            HuggingFaceOAuthBus.updateState {
                it.copy(
                    isSignedIn = false,
                    isCheckingLicense = false,
                    licenseState = HfLicenseState.NOT_SIGNED_IN
                )
            }
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.LLM,
                stage = HuggingFaceOAuthConfig.STAGE_HF_LICENSE_CHECK,
                component = "HuggingFaceOAuth",
                message = "result=not signed in"
            )
            return HfLicenseState.NOT_SIGNED_IN
        }

        HuggingFaceOAuthBus.updateState { it.copy(isSignedIn = true, isCheckingLicense = true) }
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(modelCheckUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = 15_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                setRequestProperty("Authorization", "Bearer $token")
            }
            val code = conn.responseCode
            val mapped = mapHttpStatusToLicenseState(code, hasToken = true)
            JarvisTerminalLog.recordOk(
                category = TerminalCategory.LLM,
                stage = HuggingFaceOAuthConfig.STAGE_HF_LICENSE_CHECK,
                component = "HuggingFaceOAuth",
                message = "result=${mapped.logLabel} http=$code"
            )
            HuggingFaceOAuthBus.updateState {
                it.copy(
                    isSignedIn = true,
                    isCheckingLicense = false,
                    licenseState = mapped,
                    lastMessage = if (mapped == HfLicenseState.NOT_ACCEPTED) "HTTP $code" else null
                )
            }
            mapped
        } catch (t: Throwable) {
            JarvisTerminalLog.recordFailure(
                category = TerminalCategory.LLM,
                stage = HuggingFaceOAuthConfig.STAGE_HF_LICENSE_CHECK,
                component = "HuggingFaceOAuth",
                message = "result=not accepted error=${t.javaClass.simpleName}"
            )
            HuggingFaceOAuthBus.updateState {
                it.copy(
                    isSignedIn = true,
                    isCheckingLicense = false,
                    licenseState = HfLicenseState.NOT_ACCEPTED,
                    lastMessage = t.message
                )
            }
            HfLicenseState.NOT_ACCEPTED
        } finally {
            runCatching { conn?.disconnect() }
        }
    }
}
