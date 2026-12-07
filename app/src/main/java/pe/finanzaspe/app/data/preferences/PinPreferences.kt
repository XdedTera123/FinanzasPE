package pe.finanzaspe.app.data.preferences

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Guarda el PIN como huella con sal (PBKDF2), nunca el PIN en texto.
 * Tras 5 intentos fallidos obliga a esperar 30 segundos.
 */
class PinPreferences(context: Context, private val clock: () -> Long = System::currentTimeMillis) {
    private val preferences = context.getSharedPreferences("finanzaspe_security", Context.MODE_PRIVATE)

    fun hasPin(): Boolean = preferences.contains(KEY_HASH)

    fun setPin(pin: String) {
        require(isValidFormat(pin)) { "El PIN debe tener 4 a 6 números" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        preferences.edit()
            .putString(KEY_SALT, salt.encode())
            .putString(KEY_HASH, hash(pin, salt).encode())
            .putInt(KEY_FAILS, 0)
            .putLong(KEY_LOCKED_UNTIL, 0)
            .apply()
    }

    /** Milisegundos que faltan para poder intentar de nuevo. */
    fun waitMillis(): Long = (preferences.getLong(KEY_LOCKED_UNTIL, 0) - clock()).coerceAtLeast(0)

    fun verify(pin: String): Boolean {
        if (waitMillis() > 0) return false
        val salt = preferences.getString(KEY_SALT, null)?.decode() ?: return false
        val expected = preferences.getString(KEY_HASH, null)?.decode() ?: return false
        val ok = MessageDigest.isEqual(expected, hash(pin, salt))
        val fails = if (ok) 0 else preferences.getInt(KEY_FAILS, 0) + 1
        preferences.edit()
            .putInt(KEY_FAILS, if (fails >= MAX_FAILS) 0 else fails)
            .putLong(KEY_LOCKED_UNTIL, if (fails >= MAX_FAILS) clock() + WAIT_MILLIS else 0)
            .apply()
        return ok
    }

    companion object {
        private const val KEY_HASH = "pin_hash"
        private const val KEY_SALT = "pin_salt"
        private const val KEY_FAILS = "pin_fails"
        private const val KEY_LOCKED_UNTIL = "pin_locked_until"
        private const val MAX_FAILS = 5
        private const val WAIT_MILLIS = 30_000L
        private const val ITERATIONS = 120_000

        fun isValidFormat(pin: String): Boolean = pin.length in 4..6 && pin.all(Char::isDigit)

        private fun hash(pin: String, salt: ByteArray): ByteArray {
            val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256)
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        }

        private fun ByteArray.encode() = Base64.encodeToString(this, Base64.NO_WRAP)
        private fun String.decode() = Base64.decode(this, Base64.NO_WRAP)
    }
}
