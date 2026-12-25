/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package app.zeno.browser

import android.content.Context
import android.os.StrictMode
import android.util.Base64
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import mozilla.components.lib.dataprotect.SecureAbove22Preferences
import org.json.JSONObject
import org.mozilla.fenix.BuildConfig
import org.mozilla.fenix.R

/**
 * Official Google Account authentication using Android Credential Manager + Google Identity (`googleid`).
 *
 * Authentication only — no browser data synchronization or Firebase dependency.
 */
object ZenoGoogleAuth {
    data class GoogleUserInfo(
        val uid: String,
        val displayName: String,
        val email: String,
        val photoUrl: String? = null,
    )

    private const val PREFS_NAME = "zeno_google_auth_prefs"
    private const val KEY_USER_JSON = "google_user"
    private const val KEY_ACCOUNTS_JSON = "google_accounts"
    private const val KEY_DEFAULT_SEARCH_EMAIL = "default_search_email"
    const val GOOGLE_ACCOUNT_MANAGE_URL = "https://accounts.google.com"
    const val GOOGLE_ADD_ACCOUNT_URL = "https://accounts.google.com/AddSession"

    private val GOOGLE_HOST_REGEX = Regex("^(www\\.)?google\\.[a-z.]{2,}$")

    private val signInMutex = Mutex()
    private val _isSigningIn = MutableStateFlow(false)
    val isSigningIn: StateFlow<Boolean> = _isSigningIn.asStateFlow()

    private val _userState = MutableStateFlow<GoogleUserInfo?>(null)
    val userState: StateFlow<GoogleUserInfo?> = _userState.asStateFlow()

    private val _accountsState = MutableStateFlow<List<GoogleUserInfo>>(emptyList())
    val accountsState: StateFlow<List<GoogleUserInfo>> = _accountsState.asStateFlow()

    @Volatile
    private var defaultSearchEmail: String? = null

    @Volatile
    private var loadedFromDisk = false

    /** Preloads the persisted Google session and added accounts off the main thread during startup. */
    fun preload(context: Context) {
        if (loadedFromDisk) return
        val appContext = context.applicationContext
        val loadedUser = readPersistedUser(appContext)
        val loadedAccounts = readPersistedAccounts(appContext).toMutableList()
        if (loadedUser != null && loadedAccounts.none { it.uid == loadedUser.uid }) {
            loadedAccounts.add(0, loadedUser)
        }
        defaultSearchEmail = readPersistedString(appContext, KEY_DEFAULT_SEARCH_EMAIL)
        _accountsState.value = loadedAccounts
        _userState.value = loadedUser
        loadedFromDisk = true
    }

    /** Returns true when an OAuth Web Client ID is configured via Gradle/BuildConfig or resources. */
    fun isConfigured(context: Context): Boolean = !resolveWebClientId(context).isNullOrBlank()

    fun isSignedIn(context: Context): Boolean = currentUser(context) != null

    fun signedInEmail(context: Context): String? = currentUser(context)?.email

    fun currentUser(context: Context): GoogleUserInfo? {
        ensureLoaded(context)
        return _userState.value
    }

    fun accounts(context: Context): List<GoogleUserInfo> {
        ensureLoaded(context)
        return _accountsState.value
    }

    /** Email of the Google account selected as default for Google Search (`authuser` param). */
    fun defaultSearchAccountEmail(context: Context): String? {
        ensureLoaded(context)
        return defaultSearchEmail?.takeIf { it.isNotBlank() }
    }

    /** Persists the default Google account email for Google Search (`null` to use Google's default). */
    suspend fun setDefaultSearchAccountEmail(
        context: Context,
        email: String?,
    ) {
        val cleaned = email?.trim()?.takeIf { it.isNotBlank() }
        val appContext = context.applicationContext
        withContext(Dispatchers.IO) {
            if (cleaned != null) {
                persistString(appContext, KEY_DEFAULT_SEARCH_EMAIL, cleaned)
            } else {
                removePersistedString(appContext, KEY_DEFAULT_SEARCH_EMAIL)
            }
        }
        loadedFromDisk = true
        defaultSearchEmail = cleaned
    }

    /**
     * Appends Google's standard `authuser=<email>` parameter to Google Search URLs when a default
     * account is chosen and no explicit `authuser` parameter is already present.
     */
    fun applyDefaultAuthUser(
        url: String,
        email: String?,
    ): String? {
        val targetEmail = email?.trim()?.takeIf { it.isNotBlank() } ?: return null
        if (!url.startsWith("https://") ||
            !url.contains("google.", ignoreCase = true) ||
            !url.contains("/search")
        ) {
            return null
        }
        val uri = runCatching { android.net.Uri.parse(url) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val isGoogleHost = host == "google.com" || host == "www.google.com" || host.matches(GOOGLE_HOST_REGEX)
        if (!isGoogleHost) return null
        val path = uri.path ?: return null
        if (path != "/search" && path != "/search/") return null
        if (uri.getQueryParameter("authuser") != null ||
            uri.getQueryParameter("sei") != null ||
            uri.getQueryParameter("sxsrf") != null
        ) {
            return null
        }
        return uri.buildUpon().appendQueryParameter("authuser", targetEmail).build().toString()
    }

    private fun ensureLoaded(context: Context) {
        if (!loadedFromDisk) {
            val policy = StrictMode.allowThreadDiskReads()
            try {
                preload(context)
            } finally {
                StrictMode.setThreadPolicy(policy)
            }
        }
    }

    /** Launches Google Sign-In via Android Credential Manager. */
    suspend fun signIn(
        activityContext: Context,
        forceAccountPicker: Boolean = false,
    ): Result<GoogleUserInfo> {
        val webClientId =
            resolveWebClientId(activityContext)
                ?: return Result.failure(
                    IllegalStateException(activityContext.getString(R.string.zeno_google_not_configured)),
                )

        if (!signInMutex.tryLock()) {
            return Result.failure(IllegalStateException("Sign-in already in progress"))
        }
        _isSigningIn.value = true
        return try {
            runCatching {
                val credentialManager = CredentialManager.create(activityContext)
                if (forceAccountPicker) {
                    runCatching {
                        withTimeoutOrNull(1500L) {
                            credentialManager.clearCredentialState(ClearCredentialStateRequest())
                        }
                    }
                }
                val result = requestWithAccountChooser(credentialManager, activityContext, webClientId)
                val credential = GoogleIdTokenCredential.createFrom(result.credential.data)
                val user = extractUserInfo(credential)
                val updatedAccounts =
                    withContext(Dispatchers.IO) {
                        val next = _accountsState.value.filterNot { it.uid == user.uid } + user
                        persistUser(activityContext.applicationContext, user)
                        persistAccounts(activityContext.applicationContext, next)
                        next
                    }
                loadedFromDisk = true
                _accountsState.value = updatedAccounts
                _userState.value = user
                user
            }
        } finally {
            _isSigningIn.value = false
            signInMutex.unlock()
        }
    }

    private suspend fun requestWithAccountChooser(
        credentialManager: CredentialManager,
        activityContext: Context,
        webClientId: String,
    ): androidx.credentials.GetCredentialResponse {
        val request =
            GetCredentialRequest.Builder()
                .addCredentialOption(GetSignInWithGoogleOption.Builder(webClientId).build())
                .build()
        return try {
            credentialManager.getCredential(activityContext, request)
        } catch (cancel: GetCredentialCancellationException) {
            throw cancel
        } catch (_: NoCredentialException) {
            val googleIdOption =
                GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(webClientId)
                    .setAutoSelectEnabled(false)
                    .build()
            val fallbackRequest =
                GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()
            credentialManager.getCredential(activityContext, fallbackRequest)
        }
    }

    /** Prompts the user to choose another Google account; keeps current session if cancelled. */
    suspend fun switchAccount(activityContext: Context): Result<GoogleUserInfo> =
        signIn(activityContext, forceAccountPicker = true)

    /** Switches the active Zeno Google account to a previously added account (no cookie wipe). */
    suspend fun setActiveAccount(
        context: Context,
        uid: String,
    ): GoogleUserInfo? {
        val target = accounts(context).firstOrNull { it.uid == uid } ?: return null
        withContext(Dispatchers.IO) {
            persistUser(context.applicationContext, target)
        }
        _userState.value = target
        return target
    }

    /** Removes a saved Google account from Zeno's list without clearing browser cookies. */
    suspend fun removeAccount(
        context: Context,
        uid: String,
    ) {
        val appContext = context.applicationContext
        val nextAccounts = accounts(context).filterNot { it.uid == uid }
        val nextActive =
            if (_userState.value?.uid == uid) {
                nextAccounts.firstOrNull()
            } else {
                _userState.value
            }
        withContext(Dispatchers.IO) {
            persistAccounts(appContext, nextAccounts)
            if (nextActive != null) {
                persistUser(appContext, nextActive)
            } else {
                clearPersistedUser(appContext)
            }
        }
        _accountsState.value = nextAccounts
        _userState.value = nextActive
    }

    /** Signs out of Zeno's Google Account state and clears Credential Manager state. */
    suspend fun signOut(context: Context) {
        clearLocalSession(context)
        runCatching {
            withTimeoutOrNull(1500L) {
                CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
            }
        }
    }

    internal suspend fun clearLocalSession(context: Context) {
        val appContext = context.applicationContext
        withContext(Dispatchers.IO) {
            clearPersistedUser(appContext)
            clearPersistedAccounts(appContext)
            removePersistedString(appContext, KEY_DEFAULT_SEARCH_EMAIL)
        }
        loadedFromDisk = true
        defaultSearchEmail = null
        _accountsState.value = emptyList()
        _userState.value = null
    }

    internal suspend fun setSignedInUserForTesting(
        context: Context,
        user: GoogleUserInfo,
    ) {
        val appContext = context.applicationContext
        withContext(Dispatchers.IO) {
            persistUser(appContext, user)
        }
        loadedFromDisk = false
        _userState.value = null
    }

    internal fun extractUserInfo(credential: GoogleIdTokenCredential): GoogleUserInfo {
        val claims = parseIdTokenClaims(credential.idToken)
        val email =
            claims?.optString("email")?.takeIf { it.isNotBlank() }
                ?: credential.id
        val uid =
            claims?.optString("sub")?.takeIf { it.isNotBlank() }
                ?: email
        val displayName =
            credential.displayName?.takeIf { it.isNotBlank() }
                ?: claims?.optString("name")?.takeIf { it.isNotBlank() }
                ?: email
        val photoUrl =
            credential.profilePictureUri?.toString()?.takeIf { it.isNotBlank() }
                ?: claims?.optString("picture")?.takeIf { it.isNotBlank() }
        return GoogleUserInfo(
            uid = uid,
            displayName = displayName,
            email = email,
            photoUrl = photoUrl,
        )
    }

    internal fun parseIdTokenClaims(idToken: String): JSONObject? {
        val parts = idToken.split('.')
        if (parts.size < 2) return null
        return runCatching {
            val payloadBytes =
                Base64.decode(
                    parts[1],
                    Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
                )
            JSONObject(String(payloadBytes, Charsets.UTF_8))
        }.getOrNull()
    }

    internal fun resolveWebClientId(context: Context): String? {
        if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()) {
            return BuildConfig.GOOGLE_WEB_CLIENT_ID
        }
        val zenoRes = runCatching { context.getString(R.string.zeno_google_web_client_id) }.getOrNull()
        if (!zenoRes.isNullOrBlank()) {
            return zenoRes
        }
        val defaultResId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (defaultResId != 0) {
            val fromGs = runCatching { context.getString(defaultResId) }.getOrNull()
            if (!fromGs.isNullOrBlank()) return fromGs
        }
        return null
    }

    private fun readPersistedUser(context: Context): GoogleUserInfo? {
        val raw =
            runCatching {
                SecureAbove22Preferences(context, PREFS_NAME, forceInsecure = false).getString(KEY_USER_JSON)
            }.getOrNull()
                ?: runCatching {
                    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_USER_JSON, null)
                }.getOrNull()
                ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val uid = json.optString("uid")
            val email = json.optString("email")
            if (uid.isBlank() || email.isBlank()) return null
            GoogleUserInfo(
                uid = uid,
                displayName = json.optString("displayName").ifBlank { email },
                email = email,
                photoUrl = json.optString("photoUrl").takeIf { it.isNotBlank() },
            )
        }.getOrNull()
    }

    private fun persistUser(
        context: Context,
        user: GoogleUserInfo,
    ) {
        val payload =
            JSONObject()
                .put("uid", user.uid)
                .put("displayName", user.displayName)
                .put("email", user.email)
                .put("photoUrl", user.photoUrl.orEmpty())
                .toString()
        val storedSecurely =
            runCatching {
                SecureAbove22Preferences(context, PREFS_NAME, forceInsecure = false).putString(KEY_USER_JSON, payload)
                true
            }.getOrDefault(false)
        if (!storedSecurely) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_USER_JSON, payload)
                .apply()
        }
    }

    private fun clearPersistedUser(context: Context) {
        runCatching {
            SecureAbove22Preferences(context, PREFS_NAME, forceInsecure = false).remove(KEY_USER_JSON)
        }
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_USER_JSON)
                .apply()
        }
    }

    private fun readPersistedAccounts(context: Context): List<GoogleUserInfo> {
        val raw =
            runCatching {
                SecureAbove22Preferences(context, PREFS_NAME, forceInsecure = false).getString(KEY_ACCOUNTS_JSON)
            }.getOrNull()
                ?: runCatching {
                    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_ACCOUNTS_JSON, null)
                }.getOrNull()
                ?: return emptyList()
        return runCatching {
            val array = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val json = array.optJSONObject(i) ?: continue
                    val uid = json.optString("uid")
                    val email = json.optString("email")
                    if (uid.isBlank() || email.isBlank()) continue
                    add(
                        GoogleUserInfo(
                            uid = uid,
                            displayName = json.optString("displayName").ifBlank { email },
                            email = email,
                            photoUrl = json.optString("photoUrl").takeIf { it.isNotBlank() },
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persistAccounts(
        context: Context,
        accounts: List<GoogleUserInfo>,
    ) {
        val array = org.json.JSONArray()
        accounts.forEach { user ->
            array.put(
                JSONObject()
                    .put("uid", user.uid)
                    .put("displayName", user.displayName)
                    .put("email", user.email)
                    .put("photoUrl", user.photoUrl.orEmpty()),
            )
        }
        val payload = array.toString()
        val storedSecurely =
            runCatching {
                SecureAbove22Preferences(context, PREFS_NAME, forceInsecure = false).putString(KEY_ACCOUNTS_JSON, payload)
                true
            }.getOrDefault(false)
        if (!storedSecurely) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ACCOUNTS_JSON, payload)
                .apply()
        }
    }

    private fun readPersistedString(
        context: Context,
        key: String,
    ): String? =
        runCatching {
            SecureAbove22Preferences(context, PREFS_NAME, forceInsecure = false).getString(key)
        }.getOrNull()
            ?: runCatching {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(key, null)
            }.getOrNull()

    private fun persistString(
        context: Context,
        key: String,
        value: String,
    ) {
        val storedSecurely =
            runCatching {
                SecureAbove22Preferences(context, PREFS_NAME, forceInsecure = false).putString(key, value)
                true
            }.getOrDefault(false)
        if (!storedSecurely) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(key, value)
                .apply()
        }
    }

    private fun removePersistedString(
        context: Context,
        key: String,
    ) {
        runCatching {
            SecureAbove22Preferences(context, PREFS_NAME, forceInsecure = false).remove(key)
        }
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(key)
                .apply()
        }
    }

    private fun clearPersistedAccounts(context: Context) {
        runCatching {
            SecureAbove22Preferences(context, PREFS_NAME, forceInsecure = false).remove(KEY_ACCOUNTS_JSON)
        }
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_ACCOUNTS_JSON)
                .apply()
        }
    }
}
