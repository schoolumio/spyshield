package io.spyshield.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.spyshield.app.data.IncidentEntity
import io.spyshield.app.data.SpyShieldDatabase
import io.spyshield.app.security.DatabaseKeyProvider
import io.spyshield.app.security.KeystoreSecretCodec
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Runs on a device/emulator (Android 10, 12, 13, 14, 15+): real Keystore and real SQLCipher. */
@RunWith(AndroidJUnit4::class)
class DeviceSecurityTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    @Test fun keystore_codec_roundtrips_and_is_not_plaintext() {
        val c = KeystoreSecretCodec("spyshield_test_key")
        val blob = c.encrypt("secret".toByteArray())
        assertFalse(String(blob).contains("secret"))
        assertEquals("secret", String(c.decrypt(blob)))
    }

    @Test fun database_file_is_encrypted_at_rest() = runBlocking {
        System.loadLibrary("sqlcipher")
        ctx.deleteDatabase("enc-test.db")
        val key = DatabaseKeyProvider(File(ctx.filesDir, "test.key"), KeystoreSecretCodec("spyshield_test_key")).passphrase()
        val db = Room.databaseBuilder(ctx, SpyShieldDatabase::class.java, "enc-test.db").openHelperFactory(SupportOpenHelperFactory(key)).build()
        db.incidents().insert(IncidentEntity("1", 1L, "ENGINE", "A", null, "CONFIRMED", "RAISED", "HIGH", "needle-evidence", "x", "", "DETECTION"))
        assertEquals(1, db.incidents().count()); db.close()
        val header = ctx.getDatabasePath("enc-test.db").readBytes()
        assertFalse("SQLite magic present: database is NOT encrypted", String(header.copyOf(15)).startsWith("SQLite format 3"))
        assertFalse(String(header).contains("needle-evidence"))
    }
}
