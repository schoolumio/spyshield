package io.spyshield.app.network

import android.content.Context
import android.util.Base64
import io.spyshield.app.security.SecretCodec

data class Tokens(val access: String, val refresh: String)

/** Stores session tokens encrypted with the Keystore-backed key. Cleared on logout and account deletion. */
class AuthStore(context: Context, private val codec: SecretCodec) {
    private val prefs = context.getSharedPreferences("auth_secure", Context.MODE_PRIVATE)

    @Synchronized fun tokens(): Tokens? {
        val a = read("a") ?: return null
        val r = read("r") ?: return null
        return Tokens(a, r)
    }

    @Synchronized fun save(t: Tokens) {
        prefs.edit().putString("a", enc(t.access)).putString("r", enc(t.refresh)).apply()
    }

    @Synchronized fun clear() { prefs.edit().clear().apply() }

    private fun enc(s: String) = Base64.encodeToString(codec.encrypt(s.toByteArray()), Base64.NO_WRAP)
    private fun read(k: String) = prefs.getString(k, null)?.let { runCatching { String(codec.decrypt(Base64.decode(it, Base64.NO_WRAP))) }.getOrNull() }
}
