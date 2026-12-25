package app.mpvnova.player

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val KEYSTORE = "AndroidKeyStore"
private const val KEY_ALIAS = "tvplayer-secrets"
private const val CIPHER = "AES/GCM/NoPadding"
private const val TAG_BITS = 128
private const val IV_BYTES = 12

/** A small JSON note outside backups, encrypted with a key that never leaves the Android Keystore. */
internal class SecretFile(private val name: String) {
    private var loaded = false
    private var content: JSONObject? = null

    /** Null when nothing is saved. Treat the result as read-only. */
    @Synchronized
    fun read(context: Context): JSONObject? {
        if (loaded) return content
        val file = file(context)
        content = decrypt(file)
        // Try again next time after a failed decryption, but not after a missing file.
        loaded = content != null || !file.baseFile.exists()
        return content
    }

    @Synchronized
    fun write(context: Context, value: JSONObject) {
        loaded = false
        val file = file(context)
        val bytes = encrypt(value.toString().toByteArray(Charsets.UTF_8))
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (error: IOException) {
            file.failWrite(stream)
            throw error
        }
        // AtomicFile logs some failures instead of throwing them.
        if (!file.readFully().contentEquals(bytes)) throw IOException("Could not save $name")
        content = value
        loaded = true
    }

    @Synchronized
    fun clear(context: Context) {
        val file = file(context)
        file.delete()
        content = null
        loaded = !file.baseFile.exists()
        if (!loaded) throw IOException("Could not remove $name")
    }

    private fun encrypt(plain: ByteArray): ByteArray = try {
        cipher(Cipher.ENCRYPT_MODE, null).run { iv + doFinal(plain) }
    } catch (error: GeneralSecurityException) {
        throw IOException("Could not encrypt $name", error)
    } catch (error: ProviderException) {
        // How the Keystore reports trouble in the TV's secure hardware.
        throw IOException("Could not encrypt $name", error)
    }

    private fun decrypt(file: AtomicFile): JSONObject? = try {
        val bytes = file.readFully()
        if (bytes.size <= IV_BYTES) null else {
            val plain = cipher(Cipher.DECRYPT_MODE, bytes.copyOf(IV_BYTES))
                .doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES)
            JSONObject(plain.toString(Charsets.UTF_8))
        }
    } catch (_: IOException) {
        null
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: ProviderException) {
        null
    } catch (_: JSONException) {
        null
    }

    private fun cipher(mode: Int, iv: ByteArray?): Cipher = Cipher.getInstance(CIPHER).apply {
        if (iv == null) init(mode, secretKey()) else init(mode, secretKey(), GCMParameterSpec(TAG_BITS, iv))
        // Ties the contents to this file, so one secret can't be passed off as another.
        updateAAD(name.toByteArray(Charsets.UTF_8))
    }

    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, name))

    private companion object {
        @Synchronized
        fun secretKey(): SecretKey {
            val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
                init(
                    KeyGenParameterSpec.Builder(
                        KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build(),
                )
                generateKey()
            }
        }
    }
}
