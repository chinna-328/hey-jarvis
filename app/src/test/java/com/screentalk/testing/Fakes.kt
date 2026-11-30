package com.screentalk.testing

import android.content.SharedPreferences
import com.screentalk.core.StringResolver
import com.screentalk.core.crypto.AesGcmCipher
import com.screentalk.core.crypto.EncryptedFiles
import com.screentalk.data.settings.SecretStore
import javax.crypto.KeyGenerator

/** Plain-map [SharedPreferences] for JVM tests. */
class InMemoryPrefs : SharedPreferences {
    private val values = mutableMapOf<String, Any?>()

    override fun getAll(): Map<String, *> = values.toMap()

    override fun getString(key: String, defValue: String?) = values[key] as String? ?: defValue

    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, defValues: Set<String>?) = values[key] as Set<String>? ?: defValues

    override fun getInt(key: String, defValue: Int) = values[key] as Int? ?: defValue

    override fun getLong(key: String, defValue: Long) = values[key] as Long? ?: defValue

    override fun getFloat(key: String, defValue: Float) = values[key] as Float? ?: defValue

    override fun getBoolean(key: String, defValue: Boolean) = values[key] as Boolean? ?: defValue

    override fun contains(key: String) = key in values

    override fun edit(): SharedPreferences.Editor = Editor()

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit

    private inner class Editor : SharedPreferences.Editor {
        private val changes = mutableMapOf<String, Any?>()
        private var clear = false

        override fun putString(key: String, value: String?) = apply { changes[key] = value }

        override fun putStringSet(key: String, values: Set<String>?) = apply { changes[key] = values }

        override fun putInt(key: String, value: Int) = apply { changes[key] = value }

        override fun putLong(key: String, value: Long) = apply { changes[key] = value }

        override fun putFloat(key: String, value: Float) = apply { changes[key] = value }

        override fun putBoolean(key: String, value: Boolean) = apply { changes[key] = value }

        override fun remove(key: String) = apply { changes[key] = null }

        override fun clear() = apply { clear = true }

        override fun commit(): Boolean {
            apply()
            return true
        }

        override fun apply() {
            if (clear) values.clear()
            changes.forEach { (k, v) -> if (v == null) values.remove(k) else values[k] = v }
        }
    }
}

/** Marks values as "encrypted" so tests can see that keys never hit prefs in plain text. */
object FakeSecrets : SecretStore {
    override fun encrypt(plain: String) = "enc:" + plain.reversed()

    override fun decrypt(stored: String) = stored.removePrefix("enc:").reversed()
}

/** Returns "s<id> args" so tests can assert which string was used without Android resources. */
object FakeStrings : StringResolver {
    override fun get(id: Int, vararg args: Any) = listOf("s$id", *args).joinToString(" ")

    override fun plural(id: Int, count: Int, vararg args: Any) = listOf("p$id", count, *args).joinToString(" ")

    fun of(id: Int, vararg args: Any) = get(id, *args)
}

/** Real AES-256-GCM with a software key (the Android Keystore isn't available on the JVM). */
val TestFiles = EncryptedFiles(KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().let { key -> AesGcmCipher { key } })
