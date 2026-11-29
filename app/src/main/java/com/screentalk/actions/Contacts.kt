package com.screentalk.actions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.telephony.TelephonyManager

/** Looks up phone numbers by contact name, and formats numbers for WhatsApp links. */
internal class Contacts(private val context: Context) {
    val canRead: Boolean
        get() = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Name and number for a contact name (or a number said directly), or null if not found. */
    fun lookup(contact: String): Pair<String, String>? {
        val digits = contact.filter { it.isDigit() || it == '+' }
        if (digits.count { it.isDigit() } >= MIN_NUMBER_DIGITS && contact.none { it.isLetter() }) return contact to digits
        if (!canRead) return null
        val all = mutableListOf<Pair<String, String>>()
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null,
            null,
            null
        )?.use { c -> while (c.moveToNext()) all += c.getString(0).orEmpty() to c.getString(1).orEmpty() }
        return NameMatcher.best(contact, all.filter { it.second.isNotBlank() })
    }

    /** Digits with country code (adds the SIM country's code to local numbers). */
    fun international(number: String): String {
        val n = number.filter { it.isDigit() || it == '+' }
        return when {
            n.startsWith("+") -> n.drop(1)

            n.startsWith("00") -> n.drop(2)

            else -> {
                val iso = context.getSystemService(TelephonyManager::class.java)?.simCountryIso?.lowercase().orEmpty()
                COUNTRY_CODES[iso]?.let { it + n.trimStart('0') } ?: n
            }
        }
    }

    private companion object {
        const val MIN_NUMBER_DIGITS = 6
        val COUNTRY_CODES = mapOf(
            "in" to "91", "us" to "1", "ca" to "1", "gb" to "44", "ae" to "971", "sa" to "966", "au" to "61",
            "sg" to "65", "my" to "60", "de" to "49", "fr" to "33", "pk" to "92", "bd" to "880", "lk" to "94",
            "np" to "977"
        )
    }
}
