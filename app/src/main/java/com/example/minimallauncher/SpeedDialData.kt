package com.example.minimallauncher

import android.content.ActivityNotFoundException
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

    fun load(context: Context): List<SpeedDialContact> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CONTACTS_JSON, null)
            ?: return emptyList()
        return deserialize(raw)
    }

    fun save(context: Context, contacts: List<SpeedDialContact>) {
        val trimmed = contacts.take(MAX_CONTACTS)
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit {
                putString(KEY_CONTACTS_JSON, serialize(trimmed))
            }
    }

    fun addContact(
        existing: List<SpeedDialContact>,
        name: String,
        phoneNumber: String
    ): List<SpeedDialContact> {
        val cleanName = name.trim()
        val cleanPhone = phoneNumber.trim()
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
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
                    val name = obj.optString("name").trim()
                    val phone = obj.optString("phone").trim()
                    if (name.isNotEmpty() && phone.isNotEmpty()) {
                        add(SpeedDialContact(id = id, name = name, phoneNumber = phone))
                    }
                }
            }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    fun resolvePickedPhoneContact(context: Context, contactPhoneUri: Uri): Pair<String, String>? {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        return try {
            context.contentResolver.query(contactPhoneUri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                val number = if (numIdx >= 0) cursor.getString(numIdx).orEmpty().trim() else ""
                if (number.isEmpty()) null else name.ifBlank { number } to number
            }
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

object SpeedDialLauncher {

    fun openMessages(
        context: Context,
        phoneNumber: String,
        launchOptions: Bundle? = null
    ): Boolean {
        val target = SpeedDialRepository.normalizePhoneNumber(phoneNumber).ifBlank { phoneNumber.trim() }
        if (target.isEmpty()) return false
        val candidates = listOf(
            Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", target, null)),
            Intent(Intent.ACTION_VIEW, Uri.fromParts("sms", target, null))
        )
        return launchFirst(context, candidates, launchOptions)
    }

    fun openDialer(
        context: Context,
        phoneNumber: String,
        launchOptions: Bundle? = null
    ): Boolean {
        val target = SpeedDialRepository.normalizePhoneNumber(phoneNumber).ifBlank { phoneNumber.trim() }
        if (target.isEmpty()) return false
        val candidates = listOf(
            Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", target, null))
        )
        return launchFirst(context, candidates, launchOptions)
    }

    private fun launchFirst(
        context: Context,
        intents: List<Intent>,
        launchOptions: Bundle?
    ): Boolean {
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent, launchOptions)
                return true
            } catch (_: ActivityNotFoundException) {
                // Try next candidate.
            } catch (_: SecurityException) {
                // Try next candidate.
            }
        }
        return false
    }
}
