package com.example.minimallauncher

import android.provider.ContactsContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactsRepositoryTest {

    private val sampleContacts = listOf(
        DeviceContact(
            contactId = 1L,
            lookupKey = "k1",
            displayName = "Zoe Brooks",
            phones = listOf(ContactPhone("(306) 555-0101", "3065550101", "Mobile")),
            emails = listOf(ContactEmail("zoe@example.com", "Home")),
            starred = false
        ),
        DeviceContact(
            contactId = 2L,
            lookupKey = "k2",
            displayName = "Alex Mercer",
            phones = listOf(ContactPhone("+1 306-555-0142", "+13065550142", "Work")),
            note = "Emergency locksmith",
            starred = true
        ),
        DeviceContact(
            contactId = 3L,
            lookupKey = "k3",
            displayName = "Mom",
            phones = listOf(ContactPhone("306-555-0199", "3065550199", "Mobile")),
            starred = false
        ),
        DeviceContact(
            contactId = 4L,
            lookupKey = "k4",
            displayName = "811 HealthLine",
            phones = listOf(ContactPhone("811", "811", "Main")),
            starred = false
        )
    )

    @Test
    fun filtersByNameDigitPhoneEmailAndNote() {
        val byName = ContactsRepository.filterContacts(sampleContacts, "mercer")
        assertEquals(listOf(2L), byName.map { it.contactId })

        // Digit-only search matches formatted phone number
        val byDigits = ContactsRepository.filterContacts(sampleContacts, "3065550101")
        assertEquals(listOf(1L), byDigits.map { it.contactId })

        val byEmail = ContactsRepository.filterContacts(sampleContacts, "zoe@example")
        assertEquals(listOf(1L), byEmail.map { it.contactId })

        val byNote = ContactsRepository.filterContacts(sampleContacts, "locksmith")
        assertEquals(listOf(2L), byNote.map { it.contactId })
    }

    @Test
    fun favoritesFilterIncludesStarredAndPinnedHomeContacts() {
        val pinnedNumbers = setOf("3065550199")
        val favorites = ContactsRepository.filterContacts(
            contacts = sampleContacts,
            query = "",
            filter = ContactsFilter.FAVORITES,
            speedDialNormalizedNumbers = pinnedNumbers
        )

        assertEquals(listOf(2L, 3L), favorites.map { it.contactId })
        assertTrue(sampleContacts[2].isPinnedToHome(pinnedNumbers))
        assertFalse(sampleContacts[0].isPinnedToHome(pinnedNumbers))
    }

    @Test
    fun groupsAlphabeticallyWithNonLettersUnderHashAtEnd() {
        val sections = ContactsRepository.groupContactsBySection(sampleContacts)
        assertEquals(listOf("A", "M", "Z", "#"), sections.map { it.letter })
        assertEquals(listOf("Alex Mercer"), sections[0].contacts.map { it.displayName })
        assertEquals(listOf("811 HealthLine"), sections[3].contacts.map { it.displayName })
    }

    @Test
    fun extractsCleanInitialsAndSectionLetters() {
        assertEquals("AM", ContactsRepository.extractInitials("Alex Mercer"))
        assertEquals("M", ContactsRepository.extractInitials("Mom"))
        assertEquals("JD", ContactsRepository.extractInitials("  Jane   Mary   Doe  "))
        assertEquals("#", ContactsRepository.extractInitials("   "))

        assertEquals("A", ContactsRepository.extractSectionLetter("alex"))
        assertEquals("#", ContactsRepository.extractSectionLetter("811 HealthLine"))
        assertEquals("#", ContactsRepository.extractSectionLetter(""))
    }

    @Test
    fun formatsPhoneAndEmailTypeLabels() {
        assertEquals(
            "Mobile",
            ContactsRepository.formatPhoneTypeLabel(ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
        )
        assertEquals(
            "Pager",
            ContactsRepository.formatPhoneTypeLabel(
                ContactsContract.CommonDataKinds.Phone.TYPE_CUSTOM,
                "Pager"
            )
        )
        assertEquals(
            "Work",
            ContactsRepository.formatEmailTypeLabel(ContactsContract.CommonDataKinds.Email.TYPE_WORK)
        )
    }

    @Test
    fun resolvesPrimaryGoogleAccountFirstAndFallsBackToDevice() {
        val resolved = ContactsRepository.resolveWritableAccounts(
            listOf(
                "other@whatsapp" to "com.whatsapp",
                "secondary@gmail.com" to ContactsRepository.GOOGLE_ACCOUNT_TYPE,
                "primary@gmail.com" to ContactsRepository.GOOGLE_ACCOUNT_TYPE,
                "primary@gmail.com" to ContactsRepository.GOOGLE_ACCOUNT_TYPE,
                null to null
            )
        )

        assertEquals(3, resolved.size)
        assertEquals("primary@gmail.com", resolved[0].accountName)
        assertTrue(resolved[0].isGoogle)
        assertEquals("secondary@gmail.com", resolved[1].accountName)
        assertTrue(resolved[2].isDeviceLocal)
        assertEquals(resolved[0], ContactsRepository.selectPreferredAccount(resolved))

        val offlineOnly = ContactsRepository.resolveWritableAccounts(emptyList())
        assertEquals(listOf(ContactAccount.DEVICE), offlineOnly)
        assertEquals(ContactAccount.DEVICE, ContactsRepository.selectPreferredAccount(offlineOnly))
    }

    @Test
    fun extractsAsciiSectionLetterForAccentedCanadianNames() {
        assertEquals("E", ContactsRepository.extractSectionLetter("Émile Tremblay"))
        assertEquals("C", ContactsRepository.extractSectionLetter("Çetin"))
        assertEquals("A", ContactsRepository.extractSectionLetter("Álex"))
        assertEquals("#", ContactsRepository.extractSectionLetter("411 Info"))
    }
}
