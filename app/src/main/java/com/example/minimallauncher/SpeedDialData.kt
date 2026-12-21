package com.example.minimallauncher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import java.util.UUID
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

@Immutable
data class SpeedDialContact(
    val id: String,
    val name: String,
    val phoneNumber: String
)

enum class SpeedDialMode {
    MESSAGES,
    PHONE
}

object SpeedDialRepository {

    private const val PREFS_NAME = "minimal_launcher_speed_dial"
    private const val KEY_CONTACTS_JSON = "contacts_json"
    const val MAX_CONTACTS = 12
    const val MAX_NAME_LENGTH = 60
    const val MAX_PHONE_LENGTH = 32

    private val WHITESPACE_REGEX = Regex("\\s+")

    fun load(context: Context): List<SpeedDialContact> {
        return runCatching {
            val raw = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_CONTACTS_JSON, null)
                ?: return emptyList()
            deserialize(raw)
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, contacts: List<SpeedDialContact>) {
        val trimmed = contacts.take(MAX_CONTACTS)
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit {
                    putString(KEY_CONTACTS_JSON, serialize(trimmed))
                }
        }
    }

    fun addContact(
        existing: List<SpeedDialContact>,
        name: String,
        phoneNumber: String
    ): List<SpeedDialContact> {
        val cleanName = sanitizeName(name)
        val cleanPhone = sanitizePhone(phoneNumber)
        val normalized = normalizePhoneNumber(cleanPhone)
        if (cleanName.isEmpty() || normalized.isEmpty()) return existing

        val existingIndex = existing.indexOfFirst {
            normalizePhoneNumber(it.phoneNumber) == normalized
        }
        if (existingIndex >= 0) {
            val existingContact = existing[existingIndex]
            return existing.mapIndexed { index, contact ->
                if (index == existingIndex) {
                    existingContact.copy(name = cleanName, phoneNumber = cleanPhone)
                } else {
                    contact
                }
            }
        }

        if (existing.size >= MAX_CONTACTS) return existing
        val added = SpeedDialContact(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            phoneNumber = cleanPhone
        )
        return existing + added
    }

    fun removeContact(
        existing: List<SpeedDialContact>,
        id: String
    ): List<SpeedDialContact> = existing.filterNot { it.id == id }

    fun moveContact(
        existing: List<SpeedDialContact>,
        id: String,
        delta: Int
    ): List<SpeedDialContact> {
        val currentIndex = existing.indexOfFirst { it.id == id }
        if (currentIndex < 0) return existing
        val targetIndex = (currentIndex + delta).coerceIn(0, existing.lastIndex)
        if (targetIndex == currentIndex) return existing
        val updated = existing.toMutableList()
        val item = updated.removeAt(currentIndex)
        updated.add(targetIndex, item)
        return updated
    }

    internal fun sanitizeName(raw: String): String =
        raw.trim().replace(WHITESPACE_REGEX, " ").take(MAX_NAME_LENGTH)

    internal fun sanitizePhone(raw: String): String =
        raw.trim().replace(WHITESPACE_REGEX, " ").take(MAX_PHONE_LENGTH)

    internal fun normalizePhoneNumber(raw: String): String {
        val trimmed = raw.trim()
        val hasLeadingPlus = trimmed.startsWith("+")
        val digits = trimmed.filter { it.isDigit() }
        return if (hasLeadingPlus && digits.isNotEmpty()) "+$digits" else digits
    }

    internal fun serialize(contacts: List<SpeedDialContact>): String {
        val array = JSONArray()
        for (contact in contacts) {
            val obj = JSONObject()
            obj.put("id", contact.id)
            obj.put("name", contact.name)
            obj.put("phone", contact.phoneNumber)
            array.put(obj)
        }
        return array.toString()
    }

    internal fun deserialize(json: String): List<SpeedDialContact> {
        return try {
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    if (size >= MAX_CONTACTS) break
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
                    val name = sanitizeName(obj.optString("name"))
                    val phone = sanitizePhone(obj.optString("phone"))
                    if (name.isNotEmpty() && normalizePhoneNumber(phone).isNotEmpty()) {
                        add(SpeedDialContact(id = id, name = name, phoneNumber = phone))
                    }
                }
            }
        } catch (_: JSONException) {
            emptyList()
        } catch (_: RuntimeException) {
            emptyList()
        }
    }

    fun resolvePickedPhoneContact(context: Context, contactPhoneUri: Uri): Pair<String, String>? {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        return runCatching {
            context.contentResolver.query(contactPhoneUri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val name = if (nameIdx >= 0) sanitizeName(cursor.getString(nameIdx).orEmpty()) else ""
                val number = if (numIdx >= 0) sanitizePhone(cursor.getString(numIdx).orEmpty()) else ""
                if (normalizePhoneNumber(number).isEmpty()) {
                    null
                } else {
                    name.ifBlank { number } to number
                }
            }
        }.getOrNull()
    }
}

object SpeedDialLauncher {

    fun openMessages(
        context: Context,
        phoneNumber: String,
        launchOptions: Bundle? = null
    ): Boolean {
        val target = SpeedDialRepository.normalizePhoneNumber(phoneNumber)
        if (target.isEmpty()) return false
        val candidates = listOf(
            Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", target, null)),
            Intent(Intent.ACTION_VIEW, Uri.fromParts("sms", target, null))
        )
        return AppLauncher.launchCandidates(context, candidates, launchOptions)
    }

    fun openDialer(
        context: Context,
        phoneNumber: String,
        launchOptions: Bundle? = null
    ): Boolean {
        val target = SpeedDialRepository.normalizePhoneNumber(phoneNumber)
        if (target.isEmpty()) return false
        val candidates = listOf(
            Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", target, null))
        )
        return AppLauncher.launchCandidates(context, candidates, launchOptions)
    }
}
