package com.jayveerraj.messages.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.PhoneLookup
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Contact names and photos for numbers, cached; empty when contacts aren't allowed. */
class Contacts(context: Context) {
    private val context = context.applicationContext
    private val cache = ConcurrentHashMap<String, Optional>()

    private class Optional(val info: ContactInfo?)

    val countryIso: String by lazy {
        val telephony = context.getSystemService(TelephonyManager::class.java)
        (telephony?.simCountryIso?.takeIf { it.isNotBlank() } ?: telephony?.networkCountryIso?.takeIf { it.isNotBlank() } ?: Locale.getDefault().country)
            .uppercase(Locale.ROOT)
    }

    /** The calling code of the SIM's country without "+", e.g. "91"; India when unknown. */
    val countryCode: String by lazy { CountryCalling.code(countryIso) ?: "91" }

    fun allowed(): Boolean = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun clear() = cache.clear()

    /** Blocking: the contact saved for [address], or null. Sender names never match a contact. */
    fun lookup(address: String): ContactInfo? {
        if (address.isBlank() || address.any { it.isLetter() } || !allowed()) return null
        val key = Addresses.key(address)
        cache[key]?.let { return it.info }
        val info = runCatching {
            val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address))
            context.contentResolver.query(
                uri, arrayOf(PhoneLookup.DISPLAY_NAME, PhoneLookup.PHOTO_THUMBNAIL_URI, PhoneLookup._ID, PhoneLookup.LOOKUP_KEY), null, null, null,
            )?.use { c ->
                if (!c.moveToFirst()) return@use null
                ContactInfo(
                    name = c.getString(0).orEmpty(),
                    photo = c.getString(1)?.let(Uri::parse),
                    lookupUri = ContactsContract.Contacts.getLookupUri(c.getLong(2), c.getString(3)),
                )
            }
        }.getOrNull()
        cache[key] = Optional(info)
        return info
    }

    /** What to show for [address]: the contact's name, or the number formatted, or the sender name. */
    fun displayName(address: String): String = lookup(address)?.name?.takeIf { it.isNotBlank() } ?: format(address)

    fun format(address: String): String {
        if (address.any { it.isLetter() } || address.isBlank()) return address
        return PhoneNumberUtils.formatNumber(address, countryIso) ?: address
    }

    fun isContact(address: String): Boolean = lookup(address) != null

    /** Every phone number in the contacts, for choosing recipients. */
    fun numbers(): List<ContactNumber> {
        if (!allowed()) return emptyList()
        val list = mutableListOf<ContactNumber>()
        runCatching {
            context.contentResolver.query(
                Phone.CONTENT_URI,
                arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL, Phone.PHOTO_THUMBNAIL_URI),
                null, null, "${Phone.DISPLAY_NAME} COLLATE LOCALIZED ASC",
            )?.use { c ->
                val seen = HashSet<String>()
                while (c.moveToNext()) {
                    val name = c.getString(0).orEmpty()
                    val number = c.getString(1).orEmpty()
                    if (number.isBlank() || !seen.add(name + "|" + Addresses.key(number))) continue
                    val label = Phone.getTypeLabel(context.resources, c.getInt(2), c.getString(3)).toString()
                    list += ContactNumber(name, number, label, c.getString(4)?.let(Uri::parse))
                }
            }
        }
        return list
    }

    fun contactUri(id: Long): Uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id)
}

/** Logic about addresses with no Android dependency, so it can be unit tested on the JVM. */
object Addresses {
    /**
     * A key under which the same number written differently (`+91 98765 43210`, `098765-43210`)
     * compares equal: its last 10 digits. Sender names compare in upper case without the
     * operator prefix, so `AD-HDFCBK-S` and `VM-HDFCBK-S` are the same sender.
     */
    fun key(address: String?): String {
        val a = address.orEmpty().trim()
        if (a.any { it.isLetter() }) {
            val name = a.uppercase(Locale.ROOT).filterNot { it.isWhitespace() }
            return Regex("^[A-Z]{2}-").replace(name, "")
        }
        return a.filter { it.isDigit() }.takeLast(10)
    }

    fun same(a: String?, b: String?): Boolean {
        val keyA = key(a)
        return keyA.isNotEmpty() && keyA == key(b)
    }

    /** Initials for an avatar: "Ann Lee" -> "AL"; a number or empty name -> "". */
    fun initials(name: String): String = name.split(' ')
        .filter { it.firstOrNull()?.isLetter() == true }
        .take(2)
        .joinToString("") { it.first().uppercase() }

    /** Splits what someone typed as recipients: "98765 43210, Ann; +44..." keeps each entry. */
    fun splitRecipients(text: String): List<String> = text.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    /** True when [text] could be sent to: a phone number or short code. */
    fun isDialable(text: String): Boolean {
        val digits = text.count { it.isDigit() }
        return digits >= 3 && text.all { it.isDigit() || it in "+-() ." }
    }
}

/** Calling codes of the countries Messages' users most likely have SIMs from. */
object CountryCalling {
    private val codes = mapOf(
        "IN" to "91", "US" to "1", "CA" to "1", "GB" to "44", "AE" to "971", "SA" to "966", "QA" to "974", "KW" to "965",
        "OM" to "968", "BH" to "973", "SG" to "65", "MY" to "60", "AU" to "61", "NZ" to "64", "DE" to "49", "FR" to "33",
        "NL" to "31", "IT" to "39", "ES" to "34", "IE" to "353", "PK" to "92", "BD" to "880", "NP" to "977", "LK" to "94",
        "KE" to "254", "ZA" to "27", "NG" to "234", "JP" to "81", "CN" to "86", "HK" to "852", "TH" to "66", "ID" to "62",
        "PH" to "63", "VN" to "84", "RU" to "7", "BR" to "55", "MX" to "52",
    )

    fun code(iso: String): String? = codes[iso.uppercase(Locale.ROOT)]
}
