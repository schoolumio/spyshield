package io.spyshield.app.security

import java.io.File
import java.security.SecureRandom

/**
 * Generates a random 256-bit database passphrase once and stores it only in encrypted form
 * (wrapped by the Keystore key). The raw passphrase never touches disk or logs.
 */
class DatabaseKeyProvider(private val file: File, private val codec: SecretCodec) {
    @Synchronized
    fun passphrase(): ByteArray {
        if (file.exists()) {
            runCatching { return codec.decrypt(file.readBytes()) }
            // Key was invalidated (e.g. device credential reset). Existing DB is unreadable by design.
            file.delete()
        }
        val fresh = ByteArray(32).also { SecureRandom().nextBytes(it) }
        file.writeBytes(codec.encrypt(fresh))
        return fresh
    }
}
