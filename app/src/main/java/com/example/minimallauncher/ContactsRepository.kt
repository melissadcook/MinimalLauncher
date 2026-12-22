package com.example.minimallauncher

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import java.text.Normalizer
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

@Immutable
data class ContactPhone(
    val number: String,
    val normalizedNumber: String,
    val label: String,
    val type: Int = ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
) {
    val digitsOnly: String = normalizedNumber.filter { it.isDigit() }
}

@Immutable
data class ContactEmail(
    val address: String,
    val label: String,
    val type: Int = ContactsContract.CommonDataKinds.Email.TYPE_HOME
)

@Immutable
data class DeviceContact(
    val contactId: Long,
    val lookupKey: String,
    val displayName: String,
    val phones: List<ContactPhone>,
    val emails: List<ContactEmail> = emptyList(),
    val note: String = "",
    val starred: Boolean = false
) {
    val primaryPhone: String?
        get() = phones.firstOrNull()?.number

    val primaryNormalizedPhone: String?
        get() = phones.firstOrNull()?.normalizedNumber

    val sectionLetter: String = ContactsRepository.extractSectionLetter(displayName)

    val initials: String = ContactsRepository.extractInitials(displayName)

    internal val displayNameLower: String = displayName.lowercase()

    fun isPinnedToHome(speedDialNormalizedNumbers: Set<String>): Boolean {
        if (speedDialNormalizedNumbers.isEmpty()) return false
        return phones.any { it.normalizedNumber in speedDialNormalizedNumbers }
    }
}

@Immutable
data class ContactSection(
    val letter: String,
    val contacts: List<DeviceContact>
)

@Immutable
data class ContactAccount(
    val accountName: String?,
    val accountType: String?
) {
    val isGoogle: Boolean
        get() = accountType == ContactsRepository.GOOGLE_ACCOUNT_TYPE && !accountName.isNullOrBlank()

    val isDeviceLocal: Boolean
        get() = accountType.isNullOrBlank() || accountName.isNullOrBlank()

    companion object {
        val DEVICE = ContactAccount(accountName = null, accountType = null)
    }
}

@Immutable
data class ContactDraft(
    val contactId: Long? = null,
    val name: String = "",
    val phone: String = "",
    val phoneType: Int = ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
    val email: String = "",
    val emailType: Int = ContactsContract.CommonDataKinds.Email.TYPE_HOME,
    val note: String = "",
    val pinToHome: Boolean = false,
    val accountName: String? = null,
    val accountType: String? = null
) {
    val targetAccount: ContactAccount
        get() = if (!accountName.isNullOrBlank() && !accountType.isNullOrBlank()) {
            ContactAccount(accountName = accountName, accountType = accountType)
        } else {
            ContactAccount.DEVICE
        }
}

enum class ContactsFilter {
    ALL,
    FAVORITES
}

/**
 * Crash-safe, zero-dependency wrapper over Android's [ContactsContract].
 * Uses 3 flat batch queries instead of N+1 per-contact queries so even large
 * address books load quickly on low-end hardware.
 */
object ContactsRepository {

    const val GOOGLE_ACCOUNT_TYPE = "com.google"
    const val MAX_NAME_LENGTH = 80
    const val MAX_PHONE_LENGTH = 36
    const val MAX_EMAIL_LENGTH = 100
    const val MAX_NOTE_LENGTH = 500

    private val WHITESPACE_REGEX = Regex("\\s+")
    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

    fun hasReadPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

    fun hasWritePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

    suspend fun loadContacts(context: Context): List<DeviceContact> = withContext(Dispatchers.IO) {
        if (!hasReadPermission(context)) return@withContext emptyList()
        val resolver = context.applicationContext.contentResolver

        val phonesByContactId = HashMap<Long, MutableList<ContactPhone>>()
        val seenPhoneKeys = HashMap<Long, MutableSet<String>>()

        // 1. Load all phone numbers in a single pass.
        runCatching {
            val phoneProjection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL,
                ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY,
                ContactsContract.CommonDataKinds.Phone.IS_PRIMARY
            )
            resolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                phoneProjection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY} DESC, " +
                    "${ContactsContract.CommonDataKinds.Phone.IS_PRIMARY} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val typeIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                val labelIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)
                if (idIdx < 0 || numIdx < 0) return@use

                while (cursor.moveToNext()) {
                    coroutineContext.ensureActive()
                    val contactId = cursor.getLong(idIdx)
                    val rawNumber = sanitizePhone(cursor.getString(numIdx).orEmpty())
                    val normalized = SpeedDialRepository.normalizePhoneNumber(rawNumber)
                    if (normalized.isEmpty()) continue

                    val seen = seenPhoneKeys.getOrPut(contactId) { HashSet(2) }
                    if (!seen.add(normalized)) continue

                    val type = if (typeIdx >= 0) {
                        cursor.getInt(typeIdx)
                    } else {
                        ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                    }
                    val customLabel = if (labelIdx >= 0) cursor.getString(labelIdx) else null
                    val label = formatPhoneTypeLabel(type, customLabel)

                    phonesByContactId.getOrPut(contactId) { ArrayList(2) }.add(
                        ContactPhone(
                            number = rawNumber,
                            normalizedNumber = normalized,
                            label = label,
                            type = type
                        )
                    )
                }
            }
        }

        // 2. Load all email addresses in a single pass.
        val emailsByContactId = HashMap<Long, MutableList<ContactEmail>>()
        val seenEmailKeys = HashMap<Long, MutableSet<String>>()
        runCatching {
            val emailProjection = arrayOf(
                ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                ContactsContract.CommonDataKinds.Email.ADDRESS,
                ContactsContract.CommonDataKinds.Email.TYPE,
                ContactsContract.CommonDataKinds.Email.LABEL
            )
            resolver.query(
                ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                emailProjection,
                null,
                null,
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.CONTACT_ID)
                val addrIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS)
                val typeIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.TYPE)
                val labelIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.LABEL)
                if (idIdx < 0 || addrIdx < 0) return@use

                while (cursor.moveToNext()) {
                    coroutineContext.ensureActive()
                    val contactId = cursor.getLong(idIdx)
                    val address = cursor.getString(addrIdx).orEmpty().trim().take(MAX_EMAIL_LENGTH)
                    if (address.isEmpty()) continue
                    val key = address.lowercase()
                    val seen = seenEmailKeys.getOrPut(contactId) { HashSet(1) }
                    if (!seen.add(key)) continue

                    val type = if (typeIdx >= 0) {
                        cursor.getInt(typeIdx)
                    } else {
                        ContactsContract.CommonDataKinds.Email.TYPE_HOME
                    }
                    val customLabel = if (labelIdx >= 0) cursor.getString(labelIdx) else null
                    val label = formatEmailTypeLabel(type, customLabel)
                    emailsByContactId.getOrPut(contactId) { ArrayList(1) }.add(
                        ContactEmail(address = address, label = label, type = type)
                    )
                }
            }
        }

        // 3. Load all notes in a single batch query (eliminates edit-race note loss & enables note search).
        val notesByContactId = HashMap<Long, String>()
        runCatching {
            val noteProjection = arrayOf(
                ContactsContract.Data.CONTACT_ID,
                ContactsContract.CommonDataKinds.Note.NOTE
            )
            resolver.query(
                ContactsContract.Data.CONTENT_URI,
                noteProjection,
                "${ContactsContract.Data.MIMETYPE} = ?",
                arrayOf(ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE),
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
                val noteIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Note.NOTE)
                if (idIdx < 0 || noteIdx < 0) return@use
                while (cursor.moveToNext()) {
                    coroutineContext.ensureActive()
                    val contactId = cursor.getLong(idIdx)
                    if (notesByContactId.containsKey(contactId)) continue
                    val noteText = cursor.getString(noteIdx).orEmpty().trim().take(MAX_NOTE_LENGTH)
                    if (noteText.isNotEmpty()) {
                        notesByContactId[contactId] = noteText
                    }
                }
            }
        }

        // 4. Load contacts header table in a single pass.
        val result = ArrayList<DeviceContact>()
        runCatching {
            val contactProjection = arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.LOOKUP_KEY,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                ContactsContract.Contacts.STARRED
            )
            resolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                contactProjection,
                null,
                null,
                "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
                val lookupIdx = cursor.getColumnIndex(ContactsContract.Contacts.LOOKUP_KEY)
                val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                val starredIdx = cursor.getColumnIndex(ContactsContract.Contacts.STARRED)
                if (idIdx < 0) return@use

                while (cursor.moveToNext()) {
                    coroutineContext.ensureActive()
                    val contactId = cursor.getLong(idIdx)
                    val lookupKey = if (lookupIdx >= 0) cursor.getString(lookupIdx).orEmpty() else ""
                    val rawName = if (nameIdx >= 0) sanitizeName(cursor.getString(nameIdx).orEmpty()) else ""
                    val phones = phonesByContactId[contactId].orEmpty()
                    val emails = emailsByContactId[contactId].orEmpty()
                    val displayName = rawName.ifBlank {
                        phones.firstOrNull()?.number
                            ?: emails.firstOrNull()?.address
                            ?: continue
                    }
                    val starred = starredIdx >= 0 && cursor.getInt(starredIdx) == 1
                    result.add(
                        DeviceContact(
                            contactId = contactId,
                            lookupKey = lookupKey,
                            displayName = displayName,
                            phones = phones,
                            emails = emails,
                            note = notesByContactId[contactId].orEmpty(),
                            starred = starred
                        )
                    )
                }
            }
        }

        result.sortWith(
            compareBy<DeviceContact> { it.sectionLetter == "#" }
                .thenBy { it.sectionLetter }
                .thenBy { it.displayNameLower }
                .thenBy { it.contactId }
        )
        result
    }

    suspend fun loadContactNote(context: Context, contactId: Long): String = withContext(Dispatchers.IO) {
        if (!hasReadPermission(context)) return@withContext ""
        runCatching {
            val projection = arrayOf(ContactsContract.CommonDataKinds.Note.NOTE)
            val selection = "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?"
            val args = arrayOf(
                contactId.toString(),
                ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE
            )
            context.applicationContext.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                projection,
                selection,
                args,
                null
            )?.use { cursor ->
                val noteIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Note.NOTE)
                if (noteIdx < 0) return@use ""
                while (cursor.moveToNext()) {
                    val value = cursor.getString(noteIdx).orEmpty().trim().take(MAX_NOTE_LENGTH)
                    if (value.isNotEmpty()) return@use value
                }
                ""
            }.orEmpty()
        }.getOrDefault("")
    }

    /**
     * Discovers writable Google accounts already synced with ContactsProvider (no GET_ACCOUNTS
     * permission needed), ordered by most contacts first, plus local [ContactAccount.DEVICE].
     */
    suspend fun loadWritableAccounts(context: Context): List<ContactAccount> =
        withContext(Dispatchers.IO) {
            if (!hasReadPermission(context)) return@withContext listOf(ContactAccount.DEVICE)
            val resolver = context.applicationContext.contentResolver
            val discovered = ArrayList<Pair<String?, String?>>()

            // 1. Existing writable RawContacts (frequency reflects the user's primary account).
            runCatching {
                val projection = arrayOf(
                    ContactsContract.RawContacts.ACCOUNT_NAME,
                    ContactsContract.RawContacts.ACCOUNT_TYPE
                )
                resolver.query(
                    ContactsContract.RawContacts.CONTENT_URI,
                    projection,
                    "${ContactsContract.RawContacts.DELETED} = 0 AND " +
                        "${ContactsContract.RawContacts.RAW_CONTACT_IS_READ_ONLY} = 0",
                    null,
                    null
                )?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_NAME)
                    val typeIdx = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)
                    if (nameIdx < 0 || typeIdx < 0) return@use
                    while (cursor.moveToNext()) {
                        discovered.add(cursor.getString(nameIdx) to cursor.getString(typeIdx))
                    }
                }
            }

            // 2. ContactsContract.Settings also lists configured Google sync accounts even if empty.
            runCatching {
                val projection = arrayOf(
                    ContactsContract.Settings.ACCOUNT_NAME,
                    ContactsContract.Settings.ACCOUNT_TYPE
                )
                resolver.query(
                    ContactsContract.Settings.CONTENT_URI,
                    projection,
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(ContactsContract.Settings.ACCOUNT_NAME)
                    val typeIdx = cursor.getColumnIndex(ContactsContract.Settings.ACCOUNT_TYPE)
                    if (nameIdx < 0 || typeIdx < 0) return@use
                    while (cursor.moveToNext()) {
                        discovered.add(cursor.getString(nameIdx) to cursor.getString(typeIdx))
                    }
                }
            }

            resolveWritableAccounts(discovered)
        }

    suspend fun createContact(context: Context, draft: ContactDraft): Boolean = withContext(Dispatchers.IO) {
        if (!hasWritePermission(context)) return@withContext false
        val cleanName = sanitizeName(draft.name)
        val cleanPhone = sanitizePhone(draft.phone)
        val cleanEmail = draft.email.trim().take(MAX_EMAIL_LENGTH)
        val cleanNote = draft.note.trim().take(MAX_NOTE_LENGTH)
        if (cleanName.isEmpty() && SpeedDialRepository.normalizePhoneNumber(cleanPhone).isEmpty()) {
            return@withContext false
        }

        val targetAccount = draft.targetAccount
        val inserted = insertRawContact(
            context = context,
            account = targetAccount,
            name = cleanName.ifEmpty { cleanPhone },
            phone = cleanPhone,
            phoneType = draft.phoneType,
            email = cleanEmail,
            note = cleanNote
        )
        if (inserted) return@withContext true

        // Fallback to Device-local if inserting into a synced account was blocked by policy.
        if (!targetAccount.isDeviceLocal) {
            return@withContext insertRawContact(
                context = context,
                account = ContactAccount.DEVICE,
                name = cleanName.ifEmpty { cleanPhone },
                phone = cleanPhone,
                phoneType = draft.phoneType,
                email = cleanEmail,
                note = cleanNote
            )
        }
        false
    }

    private fun insertRawContact(
        context: Context,
        account: ContactAccount,
        name: String,
        phone: String,
        phoneType: Int,
        email: String,
        note: String
    ): Boolean {
        return runCatching {
            val ops = ArrayList<ContentProviderOperation>(5)
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, account.accountType)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, account.accountName)
                    .build()
            )
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
                    )
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name)
                    .build()
            )
            if (phone.isNotEmpty()) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                        )
                        .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone)
                        .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, phoneType)
                        .build()
                )
            }
            if (email.isNotEmpty()) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE
                        )
                        .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email)
                        .withValue(
                            ContactsContract.CommonDataKinds.Email.TYPE,
                            ContactsContract.CommonDataKinds.Email.TYPE_HOME
                        )
                        .build()
                )
            }
            if (note.isNotEmpty()) {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(
                            ContactsContract.Data.MIMETYPE,
                            ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE
                        )
                        .withValue(ContactsContract.CommonDataKinds.Note.NOTE, note)
                        .build()
                )
            }
            context.applicationContext.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            true
        }.getOrDefault(false)
    }

    suspend fun updateContact(context: Context, draft: ContactDraft): Boolean = withContext(Dispatchers.IO) {
        val contactId = draft.contactId ?: return@withContext false
        if (!hasWritePermission(context)) return@withContext false

        val cleanName = sanitizeName(draft.name)
        val cleanPhone = sanitizePhone(draft.phone)
        val cleanEmail = draft.email.trim().take(MAX_EMAIL_LENGTH)
        val cleanNote = draft.note.trim().take(MAX_NOTE_LENGTH)
        if (cleanName.isEmpty() && SpeedDialRepository.normalizePhoneNumber(cleanPhone).isEmpty()) {
            return@withContext false
        }

        val resolver = context.applicationContext.contentResolver
        runCatching {
            val rawContactId = findWritableRawContactId(resolver, contactId) ?: return@runCatching false
            val ops = ArrayList<ContentProviderOperation>(6)
            val finalName = cleanName.ifEmpty { cleanPhone }

            upsertDataRow(
                resolver = resolver,
                ops = ops,
                rawContactId = rawContactId,
                mimeType = ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
                values = mapOf(
                    ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME to finalName,
                    ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME to null,
                    ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME to null,
                    ContactsContract.CommonDataKinds.StructuredName.MIDDLE_NAME to null
                ),
                shouldKeep = true
            )

            upsertDataRow(
                resolver = resolver,
                ops = ops,
                rawContactId = rawContactId,
                mimeType = ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
                values = mapOf(
                    ContactsContract.CommonDataKinds.Phone.NUMBER to cleanPhone,
                    ContactsContract.CommonDataKinds.Phone.TYPE to draft.phoneType
                ),
                shouldKeep = cleanPhone.isNotEmpty()
            )

            upsertDataRow(
                resolver = resolver,
                ops = ops,
                rawContactId = rawContactId,
                mimeType = ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
                values = mapOf(
                    ContactsContract.CommonDataKinds.Email.ADDRESS to cleanEmail,
                    ContactsContract.CommonDataKinds.Email.TYPE to draft.emailType
                ),
                shouldKeep = cleanEmail.isNotEmpty()
            )

            upsertDataRow(
                resolver = resolver,
                ops = ops,
                rawContactId = rawContactId,
                mimeType = ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE,
                values = mapOf(
                    ContactsContract.CommonDataKinds.Note.NOTE to cleanNote
                ),
                shouldKeep = cleanNote.isNotEmpty()
            )

            if (ops.isNotEmpty()) {
                resolver.applyBatch(ContactsContract.AUTHORITY, ops)
            }
            true
        }.getOrDefault(false)
    }

    suspend fun setStarred(context: Context, contactId: Long, starred: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            if (!hasWritePermission(context)) return@withContext false
            runCatching {
                val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
                val values = ContentValues().apply {
                    put(ContactsContract.Contacts.STARRED, if (starred) 1 else 0)
                }
                context.applicationContext.contentResolver.update(uri, values, null, null) > 0
            }.getOrDefault(false)
        }

    suspend fun deleteContact(context: Context, contactId: Long): Boolean =
        withContext(Dispatchers.IO) {
            if (!hasWritePermission(context)) return@withContext false
            runCatching {
                val deleted = context.applicationContext.contentResolver.delete(
                    ContactsContract.RawContacts.CONTENT_URI,
                    "${ContactsContract.RawContacts.CONTACT_ID} = ?",
                    arrayOf(contactId.toString())
                )
                deleted > 0
            }.getOrDefault(false)
        }

    fun openSystemContact(context: Context, contact: DeviceContact): Boolean {
        val fallbackUri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contact.contactId)
        val lookupUri = if (contact.lookupKey.isNotBlank()) {
            ContactsContract.Contacts.getLookupUri(contact.contactId, contact.lookupKey) ?: fallbackUri
        } else {
            fallbackUri
        }
        val candidates = listOf(
            Intent(Intent.ACTION_VIEW, lookupUri),
            Intent(Intent.ACTION_EDIT, lookupUri)
        )
        return AppLauncher.launchCandidates(context, candidates, null)
    }

    fun openSystemEditContact(context: Context, contact: DeviceContact): Boolean {
        val fallbackUri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contact.contactId)
        val lookupUri = if (contact.lookupKey.isNotBlank()) {
            ContactsContract.Contacts.getLookupUri(contact.contactId, contact.lookupKey) ?: fallbackUri
        } else {
            fallbackUri
        }
        val candidates = listOf(
            Intent(Intent.ACTION_EDIT, lookupUri),
            Intent(Intent.ACTION_VIEW, lookupUri)
        )
        return AppLauncher.launchCandidates(context, candidates, null)
    }

    fun openEmail(context: Context, emailAddress: String): Boolean {
        val clean = emailAddress.trim()
        if (clean.isEmpty()) return false
        val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", clean, null))
        return AppLauncher.launchCandidates(context, listOf(intent), null)
    }

    fun openAppDetailsSettings(context: Context): Boolean {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        )
        return AppLauncher.launchCandidates(context, listOf(intent), null)
    }

    private fun findWritableRawContactId(
        resolver: android.content.ContentResolver,
        contactId: Long
    ): Long? {
        val projection = arrayOf(
            ContactsContract.RawContacts._ID,
            ContactsContract.RawContacts.RAW_CONTACT_IS_READ_ONLY
        )
        return resolver.query(
            ContactsContract.RawContacts.CONTENT_URI,
            projection,
            "${ContactsContract.RawContacts.CONTACT_ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
            arrayOf(contactId.toString()),
            null
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(ContactsContract.RawContacts._ID)
            val roIdx = cursor.getColumnIndex(ContactsContract.RawContacts.RAW_CONTACT_IS_READ_ONLY)
            if (idIdx < 0) return@use null
            while (cursor.moveToNext()) {
                val rawId = cursor.getLong(idIdx)
                val isReadOnly = roIdx >= 0 && cursor.getInt(roIdx) == 1
                if (!isReadOnly) return@use rawId
            }
            null
        }
    }

    private fun upsertDataRow(
        resolver: android.content.ContentResolver,
        ops: MutableList<ContentProviderOperation>,
        rawContactId: Long,
        mimeType: String,
        values: Map<String, Any?>,
        shouldKeep: Boolean
    ) {
        val existingDataId = resolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data._ID),
            "${ContactsContract.Data.RAW_CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
            arrayOf(rawContactId.toString(), mimeType),
            "${ContactsContract.Data.IS_SUPER_PRIMARY} DESC, ${ContactsContract.Data.IS_PRIMARY} DESC"
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else null
        }

        if (!shouldKeep) {
            if (existingDataId != null) {
                ops.add(
                    ContentProviderOperation.newDelete(ContactsContract.Data.CONTENT_URI)
                        .withSelection("${ContactsContract.Data._ID} = ?", arrayOf(existingDataId.toString()))
                        .build()
                )
            }
            return
        }

        val builder = if (existingDataId != null) {
            ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                .withSelection("${ContactsContract.Data._ID} = ?", arrayOf(existingDataId.toString()))
        } else {
            ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
                .withValue(ContactsContract.Data.MIMETYPE, mimeType)
        }
        values.forEach { (key, value) ->
            builder.withValue(key, value)
        }
        ops.add(builder.build())
    }

    // ---- Pure, unit-testable helpers ----

    fun resolveWritableAccounts(
        rawAccountPairs: List<Pair<String?, String?>>
    ): List<ContactAccount> {
        val countsByEmail = LinkedHashMap<String, Int>()
        for ((rawName, rawType) in rawAccountPairs) {
            val type = rawType?.trim().orEmpty()
            val name = rawName?.trim().orEmpty()
            if (type == GOOGLE_ACCOUNT_TYPE && name.isNotEmpty()) {
                countsByEmail[name] = (countsByEmail[name] ?: 0) + 1
            }
        }
        val googleAccounts = countsByEmail.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            .map { ContactAccount(accountName = it.key, accountType = GOOGLE_ACCOUNT_TYPE) }

        return googleAccounts + ContactAccount.DEVICE
    }

    fun selectPreferredAccount(accounts: List<ContactAccount>): ContactAccount =
        accounts.firstOrNull { it.isGoogle } ?: ContactAccount.DEVICE

    fun filterContacts(
        contacts: List<DeviceContact>,
        query: String,
        filter: ContactsFilter = ContactsFilter.ALL,
        speedDialNormalizedNumbers: Set<String> = emptySet()
    ): List<DeviceContact> {
        val trimmedQuery = query.trim()
        val lowerQuery = trimmedQuery.lowercase()
        val digitQuery = trimmedQuery.filter { it.isDigit() }

        return contacts.filter { contact ->
            if (filter == ContactsFilter.FAVORITES &&
                !contact.starred &&
                !contact.isPinnedToHome(speedDialNormalizedNumbers)
            ) {
                return@filter false
            }
            if (trimmedQuery.isEmpty()) return@filter true

            if (contact.displayNameLower.contains(lowerQuery)) return@filter true
            if (contact.emails.any { it.address.contains(trimmedQuery, ignoreCase = true) }) return@filter true
            if (contact.note.isNotEmpty() && contact.note.contains(trimmedQuery, ignoreCase = true)) {
                return@filter true
            }
            if (contact.phones.any { phone ->
                    phone.number.contains(trimmedQuery, ignoreCase = true) ||
                        (digitQuery.isNotEmpty() && phone.digitsOnly.contains(digitQuery))
                }
            ) {
                return@filter true
            }
            false
        }
    }

    fun groupContactsBySection(contacts: List<DeviceContact>): List<ContactSection> {
        if (contacts.isEmpty()) return emptyList()
        val sorted = contacts.sortedWith(
            compareBy<DeviceContact> { it.sectionLetter == "#" }
                .thenBy { it.sectionLetter }
                .thenBy { it.displayNameLower }
                .thenBy { it.contactId }
        )
        val grouped = LinkedHashMap<String, MutableList<DeviceContact>>()
        for (contact in sorted) {
            grouped.getOrPut(contact.sectionLetter) { ArrayList() }.add(contact)
        }
        return grouped.entries.map { (letter, list) ->
            ContactSection(letter = letter, contacts = list)
        }
    }

    fun extractSectionLetter(displayName: String): String {
        val trimmed = displayName.trim()
        if (trimmed.isEmpty()) return "#"
        val normalized = Normalizer.normalize(trimmed.substring(0, 1), Normalizer.Form.NFD)
            .replace(DIACRITICS_REGEX, "")
        val first = normalized.firstOrNull() ?: return "#"
        val upper = first.uppercaseChar()
        return if (upper in 'A'..'Z') upper.toString() else "#"
    }

    fun extractInitials(displayName: String): String {
        val parts = displayName.trim()
            .split(WHITESPACE_REGEX)
            .filter { it.isNotEmpty() }
        if (parts.isEmpty()) return "#"
        val firstChar = parts[0].firstOrNull { it.isLetterOrDigit() } ?: parts[0].first()
        if (parts.size == 1) {
            return firstChar.uppercaseChar().toString()
        }
        val secondChar = parts.last().firstOrNull { it.isLetterOrDigit() } ?: parts.last().first()
        return "${firstChar.uppercaseChar()}${secondChar.uppercaseChar()}"
    }

    fun formatPhoneTypeLabel(type: Int, customLabel: String? = null): String {
        if (type == ContactsContract.CommonDataKinds.Phone.TYPE_CUSTOM && !customLabel.isNullOrBlank()) {
            return customLabel.trim().take(20)
        }
        return when (type) {
            ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE -> "Mobile"
            ContactsContract.CommonDataKinds.Phone.TYPE_HOME -> "Home"
            ContactsContract.CommonDataKinds.Phone.TYPE_WORK -> "Work"
            ContactsContract.CommonDataKinds.Phone.TYPE_MAIN -> "Main"
            else -> "Other"
        }
    }

    fun formatEmailTypeLabel(type: Int, customLabel: String? = null): String {
        if (type == ContactsContract.CommonDataKinds.Email.TYPE_CUSTOM && !customLabel.isNullOrBlank()) {
            return customLabel.trim().take(20)
        }
        return when (type) {
            ContactsContract.CommonDataKinds.Email.TYPE_HOME -> "Home"
            ContactsContract.CommonDataKinds.Email.TYPE_WORK -> "Work"
            ContactsContract.CommonDataKinds.Email.TYPE_MOBILE -> "Mobile"
            else -> "Other"
        }
    }

    internal fun sanitizeName(raw: String): String =
        raw.trim().replace(WHITESPACE_REGEX, " ").take(MAX_NAME_LENGTH)

    internal fun sanitizePhone(raw: String): String =
        raw.trim().replace(WHITESPACE_REGEX, " ").take(MAX_PHONE_LENGTH)
}
