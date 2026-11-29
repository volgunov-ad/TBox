package vad.dashing.voice.settings

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Stores the cloud LLM API key outside plain DataStore prefs.
 * If encrypted prefs cannot be created (rare OEM / unit-test environments) the key
 * stays in a private file and [isEncrypted] is false so the UI can say so.
 */
class CloudApiKeyStore(context: Context) {
    private val created = createPrefs(context.applicationContext)
    private val prefs: SharedPreferences = created.first

    /** False when the process had to keep the key in ordinary private prefs. */
    val isEncrypted: Boolean = created.second

    fun read(): String =
        AccessTokenNormalizer.normalize(prefs.getString(KEY, "").orEmpty())

    fun write(apiKey: String) {
        prefs.edit()
            .putString(KEY, AccessTokenNormalizer.normalize(apiKey))
            .commit()
    }

    fun clear() {
        prefs.edit().remove(KEY).commit()
    }

    companion object {
        private const val TAG = "CloudApiKeyStore"
        private const val FILE_NAME = "vad_voice_cloud_secrets"
        private const val KEY = "cloud_api_key"

        private fun createPrefs(context: Context): Pair<SharedPreferences, Boolean> =
            runCatching {
                val masterKey = MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    context,
                    FILE_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                ) to true
            }.getOrElse { error ->
                Log.w(TAG, "EncryptedSharedPreferences unavailable; key stays in private prefs", error)
                context.getSharedPreferences(FILE_NAME + "_plain", Context.MODE_PRIVATE) to false
            }
    }
}
