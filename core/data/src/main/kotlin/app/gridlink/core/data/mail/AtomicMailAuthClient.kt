package app.gridlink.core.data.mail

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.bouncycastle.crypto.generators.SCrypt
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Client for Atomic Mail's documented PoW + JWT authentication flow (`auth.atomicmail.ai`).
 *
 * Flow:
 * 1. `POST /api/v1/challenge` -> challenge JWT (`jti`, `difficulty`)
 * 2. Local `scrypt` PoW (`N=16384, r=8, p=1, dkLen=64`)
 * 3. `POST /api/v1/session` -> session JWT (1h TTL) + `apiKey` (on signup)
 * 4. `POST /api/v1/capability` -> capability JWT (2m TTL) used as Bearer for JMAP
 */
object AtomicMailAuthClient {
    const val AUTH_BASE_URL = "https://auth.atomicmail.ai"
    const val API_BASE_URL = "https://api.atomicmail.ai"
    const val ATOMIC_TOKEN_ENDPOINT = "atomicmail://auth.atomicmail.ai"
    private const val UTM_SOURCE = "atomicmailmenu"

    private const val POW_SCRYPT_SALT =
        "0b980734412c292d6549110276b604ab1dea4883bd460d77d1b984adf8bca083"
    private const val SCRYPT_N = 16384
    private const val SCRYPT_R = 8
    private const val SCRYPT_P = 1
    private const val POW_HASH_BYTES = 64

    // Session JWT lasts 1 hour; refresh proactively at 50 minutes.
    private const val SESSION_TTL_MILLIS = 50 * 60_000L
    // Capability JWT lasts 2 minutes; OAuthTokenRefresher refreshes 60s before expiry.
    private const val CAPABILITY_TTL_SECONDS = 120L

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val random = SecureRandom()

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private data class CachedSession(
        val sessionJwt: String,
        val expiresAtMillis: Long,
    )

    private val sessionCache = ConcurrentHashMap<String, CachedSession>()

    data class AtomicAccountSession(
        val email: String,
        val apiKey: String,
        val capabilityJwt: String,
        val capabilityExpiresAtMillis: Long,
    )

    data class AtomicCapability(
        val capabilityJwt: String,
        val expiresInSeconds: Long,
    )

    /** Generate a random valid Atomic Mail username (5-21 lowercase alphanumeric chars). */
    fun generateUsername(): String {
        val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
        val suffix = buildString(8) {
            repeat(8) { append(alphabet[random.nextInt(alphabet.length)]) }
        }
        return "atom$suffix"
    }

    /**
     * Register a new `@atomicmail.ai` inbox in one step, returning its address, permanent
     * [apiKey], and an initial JMAP capability JWT.
     */
    suspend fun createAccount(
        username: String = generateUsername(),
        onPowProgress: ((Long) -> Unit)? = null,
    ): AtomicAccountSession {
        val cleanUsername = username.trim().lowercase()
        val challenge = fetchChallenge()
        val (powHex, nonce) = solvePow(challenge.challenge, challenge.difficulty, onPowProgress)

        val payload = buildJsonObject {
            put("powHex", powHex)
            put("nonce", nonce)
            put("username", cleanUsername)
            put("utm_source", UTM_SOURCE)
        }
        val sessionResult = exchangeSession(challenge.challengeJwt, payload)
        val apiKey = sessionResult.apiKey
            ?: throw IllegalStateException("Atomic Mail registration did not return an apiKey")
        val email = sessionResult.inbox?.takeIf { it.contains("@") }
            ?: "$cleanUsername@atomicmail.ai"

        sessionCache[apiKey] = CachedSession(
            sessionJwt = sessionResult.sessionJwt,
            expiresAtMillis = System.currentTimeMillis() + SESSION_TTL_MILLIS,
        )
        val cap = fetchCapability(sessionResult.sessionJwt)
        return AtomicAccountSession(
            email = email,
            apiKey = apiKey,
            capabilityJwt = cap,
            capabilityExpiresAtMillis = System.currentTimeMillis() + CAPABILITY_TTL_SECONDS * 1000L,
        )
    }

    /**
     * Mint a fresh JMAP capability JWT for an existing Atomic Mail [apiKey]. Uses the cached
     * 1-hour session JWT when available to avoid re-running PoW on every 2-minute refresh.
     */
    suspend fun mintCapability(apiKey: String): AtomicCapability {
        val cached = sessionCache[apiKey]
        if (cached != null && System.currentTimeMillis() < cached.expiresAtMillis) {
            try {
                val cap = fetchCapability(cached.sessionJwt)
                return AtomicCapability(cap, CAPABILITY_TTL_SECONDS)
            } catch (e: HttpStatusException) {
                if (e.code != 401 && e.code != 403) throw e
                sessionCache.remove(apiKey)
            }
        }
        val challenge = fetchChallenge()
        val (powHex, nonce) = solvePow(challenge.challenge, challenge.difficulty, null)
        val payload = buildJsonObject {
            put("powHex", powHex)
            put("nonce", nonce)
            put("apiKey", apiKey.trim())
        }
        val sessionResult = exchangeSession(challenge.challengeJwt, payload)
        sessionCache[apiKey] = CachedSession(
            sessionJwt = sessionResult.sessionJwt,
            expiresAtMillis = System.currentTimeMillis() + SESSION_TTL_MILLIS,
        )
        val cap = fetchCapability(sessionResult.sessionJwt)
        return AtomicCapability(cap, CAPABILITY_TTL_SECONDS)
    }

    private data class Challenge(
        val challengeJwt: String,
        val challenge: String,
        val difficulty: Int,
    )

    private data class SessionResult(
        val sessionJwt: String,
        val apiKey: String?,
        val inbox: String?,
    )

    private class HttpStatusException(val code: Int, message: String) : Exception(message)

    private suspend fun fetchChallenge(): Challenge = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$AUTH_BASE_URL/api/v1/challenge")
            .post("".toRequestBody(null))
            .build()
        http.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) {
                throw HttpStatusException(
                    response.code,
                    parseErrorMessage(body) ?: "Challenge failed (HTTP ${response.code})",
                )
            }
            val token = parseBearer(response.header("Authorization"))
                ?: throw IllegalStateException("Challenge response missing Authorization header")
            val payload = decodeJwtPayload(token)
            val jti = payload["jti"]?.jsonPrimitive?.content
                ?: throw IllegalStateException("Challenge JWT missing jti")
            val difficulty = payload["difficulty"]?.jsonPrimitive?.int
                ?: throw IllegalStateException("Challenge JWT missing difficulty")
            Challenge(token, jti, difficulty)
        }
    }

    private suspend fun exchangeSession(
        challengeJwt: String,
        payload: JsonObject,
    ): SessionResult = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$AUTH_BASE_URL/api/v1/session")
            .header("Authorization", "Bearer $challengeJwt")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        http.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) {
                throw HttpStatusException(
                    response.code,
                    parseErrorMessage(body) ?: "Session failed (HTTP ${response.code})",
                )
            }
            val sessionJwt = parseBearer(response.header("Authorization"))
                ?: throw IllegalStateException("Session response missing Authorization header")
            val obj = if (body.isNotBlank()) {
                runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            } else {
                null
            }
            val apiKey = obj?.get("apiKey")?.jsonPrimitive?.content
            val inbox = obj?.get("inbox")?.jsonPrimitive?.content
            SessionResult(sessionJwt, apiKey, inbox)
        }
    }

    private suspend fun fetchCapability(sessionJwt: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$AUTH_BASE_URL/api/v1/capability")
            .header("Authorization", "Bearer $sessionJwt")
            .post("".toRequestBody(null))
            .build()
        http.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) {
                throw HttpStatusException(
                    response.code,
                    parseErrorMessage(body) ?: "Capability failed (HTTP ${response.code})",
                )
            }
            parseBearer(response.header("Authorization"))
                ?: throw IllegalStateException("Capability response missing Authorization header")
        }
    }

    private suspend fun solvePow(
        challenge: String,
        difficulty: Int,
        onProgress: ((Long) -> Unit)?,
    ): Pair<String, String> = withContext(Dispatchers.Default) {
        // UTF-8 bytes of the hex text, matching Atomic Mail's auth-service and TS client.
        val saltBytes = POW_SCRYPT_SALT.toByteArray(Charsets.UTF_8)
        var nonce = 0L
        while (true) {
            coroutineContext.ensureActive()
            val data = "$challenge:$nonce".toByteArray(Charsets.UTF_8)
            val digest = SCrypt.generate(data, saltBytes, SCRYPT_N, SCRYPT_R, SCRYPT_P, POW_HASH_BYTES)
            if (hasLeadingZeroBits(digest, difficulty)) {
                return@withContext bytesToHex(digest) to nonce.toString()
            }
            nonce++
            if (onProgress != null && nonce % 64L == 0L) {
                onProgress(nonce)
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    private fun hasLeadingZeroBits(hash: ByteArray, bits: Int): Boolean {
        if (bits > hash.size * 8) return false
        val fullBytes = bits / 8
        val remainingBits = bits % 8
        for (i in 0 until fullBytes) {
            if (hash[i].toInt() != 0) return false
        }
        if (remainingBits > 0) {
            val mask = (0xff shl (8 - remainingBits)) and 0xff
            if ((hash[fullBytes].toInt() and mask) != 0) return false
        }
        return true
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val hexChars = "0123456789abcdef"
        val out = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xff
            out.append(hexChars[v ushr 4])
            out.append(hexChars[v and 0x0f])
        }
        return out.toString()
    }

    private fun parseBearer(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val parts = header.split(" ", limit = 2)
        if (parts.size != 2 || !parts[0].equals("Bearer", ignoreCase = true)) return null
        return parts[1].trim().takeIf { it.isNotEmpty() }
    }

    private fun decodeJwtPayload(jwt: String): JsonObject {
        val parts = jwt.split(".")
        require(parts.size >= 2) { "Malformed JWT" }
        val decoded = Base64.getUrlDecoder().decode(parts[1])
        return json.parseToJsonElement(String(decoded, Charsets.UTF_8)).jsonObject
    }

    private fun parseErrorMessage(body: String): String? = runCatching {
        val obj = json.parseToJsonElement(body).jsonObject
        obj["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
            ?: obj["message"]?.jsonPrimitive?.content
    }.getOrNull()
}
