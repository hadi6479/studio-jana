package my.studiojana.data

import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Login admin untuk tetapan sensitif (API key, model, akaun).
 * Kata laluan disimpan sebagai hash PBKDF2 (bukan teks asal) dalam Vault.
 * Sesi admin hanya dalam memori — tamat bila app ditutup atau admin tekan Kunci.
 */
object Admin {
    private const val HASH = "admin_hash"
    private const val SALT = "admin_salt"
    private const val FAILS = "admin_fails"
    private const val LOCK_UNTIL = "admin_lock_until"

    /** True selepas admin berjaya login (sesi semasa sahaja). */
    val unlocked = MutableStateFlow(false)

    val isSetUp: Boolean get() = Vault.get(HASH).isNotBlank()

    fun setPassword(pw: String) {
        val salt = Vault.newSalt()
        Vault.put(SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
        Vault.put(HASH, Vault.hashPassword(pw, salt))
        Vault.put(FAILS, "0")
        unlocked.value = true
    }

    /** Saat lagi sebelum boleh cuba semula (0 = boleh). */
    fun lockSeconds(): Long {
        val until = Vault.get(LOCK_UNTIL).toLongOrNull() ?: 0L
        return ((until - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
    }

    /** Semak kata laluan. Selepas 5 kali salah, kunci 60 saat (bertambah setiap kali). */
    fun login(pw: String): Boolean {
        if (lockSeconds() > 0) return false
        val salt = Base64.decode(Vault.get(SALT).ifBlank { return false }, Base64.NO_WRAP)
        val ok = Vault.same(Vault.hashPassword(pw, salt), Vault.get(HASH))
        if (ok) {
            Vault.put(FAILS, "0")
            unlocked.value = true
        } else {
            val f = (Vault.get(FAILS).toIntOrNull() ?: 0) + 1
            Vault.put(FAILS, f.toString())
            if (f >= 5) {
                val secs = 60L * (f - 4)
                Vault.put(LOCK_UNTIL, (System.currentTimeMillis() + secs * 1000).toString())
            }
        }
        return ok
    }

    fun lock() {
        unlocked.value = false
    }

    /**
     * Reset login (lupa kata laluan): SEMUA API key & akaun dipadam sekali,
     * supaya orang lain yang reset tidak dapat guna / lihat key. Admin set kata laluan baru selepas ini.
     */
    fun resetAll() {
        Vault.wipe()
        unlocked.value = false
    }
}
