package com.example.minimallauncher

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.minimallauncher.ui.theme.MinimalLauncherTheme
import com.example.minimallauncher.ui.theme.OpenDyslexicFontFamily
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val ContactDraftSaver = listSaver<ContactDraft?, Any>(
    save = { draft ->
        if (draft == null) {
            emptyList()
        } else {
            listOf(
                draft.contactId ?: -1L,
                draft.name,
                draft.phone,
                draft.phoneType,
                draft.email,
                draft.note,
                draft.pinToHome,
                draft.accountName.orEmpty(),
                draft.accountType.orEmpty()
            )
        }
    },
    restore = { list ->
        if (list.size < 7) {
            null
        } else {
            val rawId = (list[0] as? Number)?.toLong() ?: -1L
            val savedAccName = (list.getOrNull(7) as? String).orEmpty().ifBlank { null }
            val savedAccType = (list.getOrNull(8) as? String).orEmpty().ifBlank { null }
            ContactDraft(
                contactId = if (rawId >= 0L) rawId else null,
                name = list[1] as? String ?: "",
                phone = list[2] as? String ?: "",
                phoneType = (list[3] as? Number)?.toInt()
                    ?: ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
                email = list[4] as? String ?: "",
                note = list[5] as? String ?: "",
                pinToHome = list[6] as? Boolean ?: false,
                accountName = savedAccName,
                accountType = savedAccType
            )
        }
    }
)

private val CONTACT_PHONE_TYPE_OPTIONS = listOf(
    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE to R.string.contacts_phone_mobile,
    ContactsContract.CommonDataKinds.Phone.TYPE_HOME to R.string.contacts_phone_home,
    ContactsContract.CommonDataKinds.Phone.TYPE_WORK to R.string.contacts_phone_work,
    ContactsContract.CommonDataKinds.Phone.TYPE_OTHER to R.string.contacts_phone_other
)

private enum class ContactsScreenMode {
    LIST,
    DETAIL,
    EDITOR
}

private enum class PendingWriteAction {
    NONE,
    CREATE,
    EDIT,
    DELETE,
    STAR
}

@Composable
fun MinimalContactsScreen(
    speedDialContacts: List<SpeedDialContact>,
    hapticFeedback: Boolean,
    reducedMotion: Boolean,
    onCallNumber: (String, String) -> Unit,
    onMessageNumber: (String, String) -> Unit,
    onTogglePinToHome: (String, String) -> Unit,
    onOpenSystemContacts: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    startInNewContact: Boolean = false
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var hasReadPermission by remember {
        mutableStateOf(ContactsRepository.hasReadPermission(context))
    }
    var hasWritePermission by remember {
        mutableStateOf(ContactsRepository.hasWritePermission(context))
    }
    var hasPromptedReadPermission by rememberSaveable { mutableStateOf(false) }

    var contacts by remember { mutableStateOf<List<DeviceContact>>(emptyList()) }
    var writableAccounts by remember {
        mutableStateOf(listOf(ContactAccount.DEVICE))
    }
    var isLoading by remember { mutableStateOf(hasReadPermission) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var statusNoticeNonce by remember { mutableIntStateOf(0) }

    var selectedContactId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editorDraft by rememberSaveable(stateSaver = ContactDraftSaver) {
        mutableStateOf<ContactDraft?>(null)
    }
    var handledStartInNew by rememberSaveable { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    var isTogglingStar by remember { mutableStateOf(false) }
    var pendingWriteActionName by rememberSaveable { mutableStateOf(PendingWriteAction.NONE.name) }
    var pendingStarContactId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingStarValue by rememberSaveable { mutableStateOf(false) }
    var pendingDeleteId by rememberSaveable { mutableStateOf<Long?>(null) }

    val showNotice: (String) -> Unit = remember {
        { message ->
            statusNotice = message
            statusNoticeNonce += 1
        }
    }

    LaunchedEffect(statusNoticeNonce) {
        if (statusNotice != null) {
            delay(1800L)
            statusNotice = null
        }
    }

    val readPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasReadPermission = results[Manifest.permission.READ_CONTACTS] == true ||
            ContactsRepository.hasReadPermission(context)
        hasWritePermission = results[Manifest.permission.WRITE_CONTACTS] == true ||
            ContactsRepository.hasWritePermission(context)
        if (hasReadPermission) {
            isLoading = true
            refreshNonce += 1
        }
    }

    val currentSelectedContact = remember(contacts, selectedContactId) {
        selectedContactId?.let { id -> contacts.firstOrNull { it.contactId == id } }
    }
    val currentSelectedContactState by rememberUpdatedState(currentSelectedContact)
    val currentWritableAccounts by rememberUpdatedState(writableAccounts)

    val newContactDraftForDefaultAccount: () -> ContactDraft = remember {
        {
            val preferred = ContactsRepository.selectPreferredAccount(currentWritableAccounts)
            ContactDraft(
                accountName = preferred.accountName,
                accountType = preferred.accountType
            )
        }
    }

    val writePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasWritePermission = granted || ContactsRepository.hasWritePermission(context)
        val action = PendingWriteAction.entries.firstOrNull { it.name == pendingWriteActionName }
            ?: PendingWriteAction.NONE
        pendingWriteActionName = PendingWriteAction.NONE.name

        if (hasWritePermission) {
            when (action) {
                PendingWriteAction.CREATE -> {
                    editorDraft = newContactDraftForDefaultAccount()
                }
                PendingWriteAction.EDIT -> {
                    val target = currentSelectedContactState
                    if (target != null) {
                        editorDraft = ContactDraft(
                            contactId = target.contactId,
                            name = target.displayName,
                            phone = target.primaryPhone.orEmpty(),
                            phoneType = target.phones.firstOrNull()?.type
                                ?: ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
                            email = target.emails.firstOrNull()?.address.orEmpty(),
                            emailType = target.emails.firstOrNull()?.type
                                ?: ContactsContract.CommonDataKinds.Email.TYPE_HOME,
                            note = target.note
                        )
                    }
                }
                PendingWriteAction.DELETE -> {
                    val id = pendingDeleteId
                    pendingDeleteId = null
                    if (id != null && !isDeleting) {
                        isDeleting = true
                        coroutineScope.launch {
                            try {
                                val deleted = ContactsRepository.deleteContact(context, id)
                                if (deleted) {
                                    selectedContactId = null
                                    showNotice(resources.getString(R.string.contacts_deleted))
                                    refreshNonce += 1
                                } else {
                                    showNotice(resources.getString(R.string.contacts_delete_failed))
                                }
                            } finally {
                                isDeleting = false
                            }
                        }
                    }
                }
                PendingWriteAction.STAR -> {
                    val starId = pendingStarContactId
                    val starVal = pendingStarValue
                    pendingStarContactId = null
                    if (starId != null && !isTogglingStar) {
                        isTogglingStar = true
                        coroutineScope.launch {
                            try {
                                if (ContactsRepository.setStarred(context, starId, starVal)) {
                                    refreshNonce += 1
                                }
                            } finally {
                                isTogglingStar = false
                            }
                        }
                    }
                }
                PendingWriteAction.NONE -> Unit
            }
        } else {
            pendingStarContactId = null
            pendingDeleteId = null
            // Family Link / denied WRITE_CONTACTS fallback: hand off to system Contacts intent.
            when (action) {
                PendingWriteAction.CREATE -> {
                    showNotice(resources.getString(R.string.contacts_write_permission_fallback))
                    AppLauncher.launchNewContact(context)
                }
                PendingWriteAction.EDIT -> {
                    val target = currentSelectedContactState
                    if (target != null) {
                        showNotice(resources.getString(R.string.contacts_write_permission_fallback))
                        ContactsRepository.openSystemEditContact(context, target)
                    }
                }
                PendingWriteAction.DELETE -> {
                    val target = currentSelectedContactState
                    if (target != null) {
                        showNotice(resources.getString(R.string.contacts_write_permission_fallback))
                        ContactsRepository.openSystemContact(context, target)
                    }
                }
                PendingWriteAction.STAR, PendingWriteAction.NONE -> Unit
            }
        }
    }

    // Re-check permissions when returning from Settings or system Contacts (skipping initial attach).
    DisposableEffect(context, lifecycleOwner) {
        var hasCompletedInitialResume = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (hasCompletedInitialResume) {
                    val readNow = ContactsRepository.hasReadPermission(context)
                    val writeNow = ContactsRepository.hasWritePermission(context)
                    hasReadPermission = readNow
                    hasWritePermission = writeNow
                    if (readNow) {
                        refreshNonce += 1
                    }
                } else {
                    hasCompletedInitialResume = true
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Observe external contact database changes while screen is open.
    DisposableEffect(context, hasReadPermission) {
        if (!hasReadPermission) return@DisposableEffect onDispose {}
        val handler = Handler(Looper.getMainLooper())
        val triggerRefresh = Runnable { refreshNonce += 1 }
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                handler.removeCallbacks(triggerRefresh)
                handler.postDelayed(triggerRefresh, 250L)
            }
        }
        val registered = runCatching {
            context.applicationContext.contentResolver.registerContentObserver(
                ContactsContract.Contacts.CONTENT_URI,
                true,
                observer
            )
            true
        }.getOrDefault(false)

        onDispose {
            handler.removeCallbacksAndMessages(null)
            if (registered) {
                runCatching {
                    context.applicationContext.contentResolver.unregisterContentObserver(observer)
                }
            }
        }
    }

    // Load contacts & writable Google/Device accounts whenever permission is available or data refreshes.
    LaunchedEffect(hasReadPermission, refreshNonce) {
        if (!hasReadPermission) {
            contacts = emptyList()
            writableAccounts = listOf(ContactAccount.DEVICE)
            isLoading = false
            return@LaunchedEffect
        }
        if (contacts.isEmpty()) {
            isLoading = true
        }
        val loaded = ContactsRepository.loadContacts(context)
        val accounts = ContactsRepository.loadWritableAccounts(context)
        contacts = loaded
        writableAccounts = accounts
        if (selectedContactId != null && loaded.none { it.contactId == selectedContactId }) {
            selectedContactId = null
        }
        isLoading = false
    }

    // If opened via long-press "New Contact" shortcut, launch once into New Contact flow.
    LaunchedEffect(startInNewContact, handledStartInNew) {
        if (startInNewContact && !handledStartInNew && editorDraft == null) {
            handledStartInNew = true
            if (ContactsRepository.hasWritePermission(context)) {
                editorDraft = newContactDraftForDefaultAccount()
            } else {
                pendingWriteActionName = PendingWriteAction.CREATE.name
                runCatching {
                    writePermissionLauncher.launch(Manifest.permission.WRITE_CONTACTS)
                }.onFailure {
                    pendingWriteActionName = PendingWriteAction.NONE.name
                    AppLauncher.launchNewContact(context)
                }
            }
        }
    }

    val requestStartCreate: () -> Unit = remember(context, writePermissionLauncher, newContactDraftForDefaultAccount) {
        {
            if (ContactsRepository.hasWritePermission(context)) {
                editorDraft = newContactDraftForDefaultAccount()
            } else {
                pendingWriteActionName = PendingWriteAction.CREATE.name
                runCatching {
                    writePermissionLauncher.launch(Manifest.permission.WRITE_CONTACTS)
                }.onFailure {
                    pendingWriteActionName = PendingWriteAction.NONE.name
                    AppLauncher.launchNewContact(context)
                }
            }
        }
    }

    val requestStartEdit: (DeviceContact, String) -> Unit = remember(context, writePermissionLauncher) {
        { contact, note ->
            if (ContactsRepository.hasWritePermission(context)) {
                editorDraft = ContactDraft(
                    contactId = contact.contactId,
                    name = contact.displayName,
                    phone = contact.primaryPhone.orEmpty(),
                    phoneType = contact.phones.firstOrNull()?.type
                        ?: ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
                    email = contact.emails.firstOrNull()?.address.orEmpty(),
                    emailType = contact.emails.firstOrNull()?.type
                        ?: ContactsContract.CommonDataKinds.Email.TYPE_HOME,
                    note = note.ifBlank { contact.note }
                )
            } else {
                pendingWriteActionName = PendingWriteAction.EDIT.name
                runCatching {
                    writePermissionLauncher.launch(Manifest.permission.WRITE_CONTACTS)
                }.onFailure {
                    pendingWriteActionName = PendingWriteAction.NONE.name
                    ContactsRepository.openSystemEditContact(context, contact)
                }
            }
        }
    }

    val requestToggleStar: (DeviceContact) -> Unit = remember(context, coroutineScope, writePermissionLauncher) {
        { contact ->
            if (!isTogglingStar) {
                val targetStarred = !contact.starred
                if (ContactsRepository.hasWritePermission(context)) {
                    isTogglingStar = true
                    coroutineScope.launch {
                        try {
                            if (ContactsRepository.setStarred(context, contact.contactId, targetStarred)) {
                                refreshNonce += 1
                            }
                        } finally {
                            isTogglingStar = false
                        }
                    }
                } else {
                    pendingStarContactId = contact.contactId
                    pendingStarValue = targetStarred
                    pendingWriteActionName = PendingWriteAction.STAR.name
                    runCatching {
                        writePermissionLauncher.launch(Manifest.permission.WRITE_CONTACTS)
                    }.onFailure {
                        pendingStarContactId = null
                        pendingWriteActionName = PendingWriteAction.NONE.name
                    }
                }
            }
        }
    }

    val requestDeleteContact: (DeviceContact) -> Unit = remember(
        context,
        resources,
        coroutineScope,
        writePermissionLauncher,
        showNotice
    ) {
        { contact ->
            if (!isDeleting) {
                if (ContactsRepository.hasWritePermission(context)) {
                    isDeleting = true
                    coroutineScope.launch {
                        try {
                            val deleted = ContactsRepository.deleteContact(context, contact.contactId)
                            if (deleted) {
                                selectedContactId = null
                                showNotice(resources.getString(R.string.contacts_deleted))
                                refreshNonce += 1
                            } else {
                                showNotice(resources.getString(R.string.contacts_delete_failed))
                            }
                        } finally {
                            isDeleting = false
                        }
                    }
                } else {
                    pendingDeleteId = contact.contactId
                    pendingWriteActionName = PendingWriteAction.DELETE.name
                    runCatching {
                        writePermissionLauncher.launch(Manifest.permission.WRITE_CONTACTS)
                    }.onFailure {
                        pendingDeleteId = null
                        pendingWriteActionName = PendingWriteAction.NONE.name
                        ContactsRepository.openSystemContact(context, contact)
                    }
                }
            }
        }
    }

    val currentSpeedDialContacts by rememberUpdatedState(speedDialContacts)

    val handleSaveDraft: (ContactDraft) -> Unit = remember(
        context,
        resources,
        coroutineScope,
        onTogglePinToHome,
        showNotice
    ) {
        { draft ->
            if (!isSaving) {
                isSaving = true
                coroutineScope.launch {
                    try {
                        val isUpdate = draft.contactId != null
                        val saved = if (isUpdate) {
                            ContactsRepository.updateContact(context, draft)
                        } else {
                            ContactsRepository.createContact(context, draft)
                        }
                        if (saved) {
                            val cleanName = ContactsRepository.sanitizeName(draft.name)
                                .ifEmpty { ContactsRepository.sanitizePhone(draft.phone) }
                            val cleanPhone = ContactsRepository.sanitizePhone(draft.phone)
                            val normalizedPhone = SpeedDialRepository.normalizePhoneNumber(cleanPhone)
                            if (!isUpdate && draft.pinToHome && normalizedPhone.isNotEmpty()) {
                                val alreadyPinned = currentSpeedDialContacts.any {
                                    SpeedDialRepository.normalizePhoneNumber(it.phoneNumber) == normalizedPhone
                                }
                                if (!alreadyPinned) {
                                    if (currentSpeedDialContacts.size >= SpeedDialRepository.MAX_CONTACTS) {
                                        showNotice(
                                            resources.getString(
                                                R.string.speed_dial_max_reached,
                                                SpeedDialRepository.MAX_CONTACTS
                                            )
                                        )
                                    } else {
                                        onTogglePinToHome(cleanName, cleanPhone)
                                    }
                                }
                            }
                            editorDraft = null
                            showNotice(resources.getString(R.string.contacts_saved))
                            refreshNonce += 1
                        } else {
                            showNotice(resources.getString(R.string.contacts_save_failed))
                        }
                    } finally {
                        isSaving = false
                    }
                }
            }
        }
    }

    MinimalContactsContent(
        contacts = contacts,
        speedDialContacts = speedDialContacts,
        hasReadPermission = hasReadPermission,
        writableAccounts = writableAccounts,
        hasPromptedPermission = hasPromptedReadPermission,
        isLoading = isLoading,
        selectedContactId = selectedContactId,
        selectedContactNote = currentSelectedContact?.note.orEmpty(),
        editorDraft = editorDraft,
        isSaving = isSaving,
        statusNotice = statusNotice,
        hapticFeedback = hapticFeedback,
        reducedMotion = reducedMotion,
        onRequestPermission = {
            hasPromptedReadPermission = true
            runCatching {
                readPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_CONTACTS,
                        Manifest.permission.WRITE_CONTACTS
                    )
                )
            }
        },
        onOpenAppSettings = {
            if (!ContactsRepository.openAppDetailsSettings(context)) {
                showNotice(resources.getString(R.string.contacts_save_failed))
            }
        },
        onOpenSystemContacts = onOpenSystemContacts,
        onSelectContact = { selectedContactId = it.contactId },
        onClearSelectedContact = {
            if (!isDeleting) selectedContactId = null
        },
        onStartCreateContact = requestStartCreate,
        onStartEditContact = requestStartEdit,
        onDismissEditor = {
            if (!isSaving) editorDraft = null
        },
        onSaveDraft = handleSaveDraft,
        onToggleStar = requestToggleStar,
        onDeleteContact = requestDeleteContact,
        onCallNumber = onCallNumber,
        onMessageNumber = onMessageNumber,
        onEmailAddress = { email ->
            if (!ContactsRepository.openEmail(context, email)) {
                showNotice(resources.getString(R.string.speed_dial_contact_unavailable, email))
            }
        },
        onTogglePinToHome = { name, phone ->
            val normalized = SpeedDialRepository.normalizePhoneNumber(phone)
            val alreadyPinned = speedDialContacts.any {
                SpeedDialRepository.normalizePhoneNumber(it.phoneNumber) == normalized
            }
            if (!alreadyPinned && speedDialContacts.size >= SpeedDialRepository.MAX_CONTACTS) {
                showNotice(
                    resources.getString(
                        R.string.speed_dial_max_reached,
                        SpeedDialRepository.MAX_CONTACTS
                    )
                )
            } else {
                onTogglePinToHome(name, phone)
            }
        },
        onOpenInSystemContact = { contact ->
            if (!ContactsRepository.openSystemContact(context, contact)) {
                showNotice(resources.getString(R.string.speed_dial_contact_unavailable, contact.displayName))
            }
        },
        onCopyText = { text ->
            val copied = runCatching {
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Contact", text))
                    true
                } else {
                    false
                }
            }.getOrDefault(false)
            if (copied) {
                showNotice(resources.getString(R.string.calc_copied))
            }
        },
        onClose = onClose,
        modifier = modifier
    )
}

@Composable
internal fun MinimalContactsContent(
    contacts: List<DeviceContact>,
    speedDialContacts: List<SpeedDialContact>,
    hasReadPermission: Boolean,
    modifier: Modifier = Modifier,
    writableAccounts: List<ContactAccount> = listOf(ContactAccount.DEVICE),
    hasPromptedPermission: Boolean = false,
    isLoading: Boolean = false,
    selectedContactId: Long? = null,
    selectedContactNote: String = "",
    editorDraft: ContactDraft? = null,
    isSaving: Boolean = false,
    statusNotice: String? = null,
    hapticFeedback: Boolean = true,
    reducedMotion: Boolean = false,
    onRequestPermission: () -> Unit = {},
    onOpenAppSettings: () -> Unit = {},
    onOpenSystemContacts: () -> Unit = {},
    onSelectContact: (DeviceContact) -> Unit = {},
    onClearSelectedContact: () -> Unit = {},
    onStartCreateContact: () -> Unit = {},
    onStartEditContact: (DeviceContact, String) -> Unit = { _, _ -> },
    onDismissEditor: () -> Unit = {},
    onSaveDraft: (ContactDraft) -> Unit = {},
    onToggleStar: (DeviceContact) -> Unit = {},
    onDeleteContact: (DeviceContact) -> Unit = {},
    onCallNumber: (String, String) -> Unit = { _, _ -> },
    onMessageNumber: (String, String) -> Unit = { _, _ -> },
    onEmailAddress: (String) -> Unit = {},
    onTogglePinToHome: (String, String) -> Unit = { _, _ -> },
    onOpenInSystemContact: (DeviceContact) -> Unit = {},
    onCopyText: (String) -> Unit = {},
    onClose: () -> Unit = {}
) {
    val view = LocalView.current
    val triggerHaptic: (Int) -> Unit = remember(view, hapticFeedback) {
        { constant ->
            if (hapticFeedback) {
                runCatching { view.performHapticFeedback(constant) }
            }
        }
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(ContactsFilter.ALL) }

    val speedDialNormalized = remember(speedDialContacts) {
        speedDialContacts.map { SpeedDialRepository.normalizePhoneNumber(it.phoneNumber) }.toSet()
    }

    val selectedContact = remember(contacts, selectedContactId) {
        selectedContactId?.let { id -> contacts.firstOrNull { it.contactId == id } }
    }
    var lastSelectedContact by remember { mutableStateOf<DeviceContact?>(null) }
    if (selectedContact != null) lastSelectedContact = selectedContact
    var lastEditorDraft by remember { mutableStateOf<ContactDraft?>(null) }
    if (editorDraft != null) lastEditorDraft = editorDraft

    val screenMode = when {
        editorDraft != null -> ContactsScreenMode.EDITOR
        selectedContact != null -> ContactsScreenMode.DETAIL
        else -> ContactsScreenMode.LIST
    }

    val isScreenActive = LocalScreenActive.current
    BackHandler(enabled = isScreenActive) {
        triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
        when (screenMode) {
            ContactsScreenMode.EDITOR -> onDismissEditor()
            ContactsScreenMode.DETAIL -> onClearSelectedContact()
            ContactsScreenMode.LIST -> {
                if (searchQuery.isNotEmpty()) {
                    searchQuery = ""
                } else {
                    onClose()
                }
            }
        }
    }

    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                // Block horizontal swipes/taps from reaching the launcher underneath.
                .pointerInput(Unit) {},
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 520.dp)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp)
                    .padding(top = 10.dp, bottom = 14.dp)
            ) {
                AnimatedContent(
                    targetState = screenMode,
                    transitionSpec = {
                        when {
                            targetState == ContactsScreenMode.EDITOR ||
                                initialState == ContactsScreenMode.EDITOR -> {
                                MotionTokens.sheetRise(
                                    entering = targetState == ContactsScreenMode.EDITOR,
                                    reducedMotion = reducedMotion
                                )
                            }

                            targetState == ContactsScreenMode.DETAIL -> {
                                MotionTokens.horizontalDrill(
                                    forward = true,
                                    reducedMotion = reducedMotion
                                )
                            }

                            else -> {
                                MotionTokens.horizontalDrill(
                                    forward = false,
                                    reducedMotion = reducedMotion
                                )
                            }
                        }
                    },
                    label = "ContactsScreenTransition",
                    modifier = Modifier.weight(1f)
                ) { mode ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .blockInputWhenInactive(mode == screenMode)
                    ) {
                        when (mode) {
                            ContactsScreenMode.EDITOR -> {
                            val draft = editorDraft ?: lastEditorDraft ?: ContactDraft()
                            ContactEditorView(
                                initialDraft = draft,
                                writableAccounts = writableAccounts,
                                isSaving = isSaving,
                                onCancel = {
                                    triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                    onDismissEditor()
                                },
                                onSave = { updated ->
                                    triggerHaptic(HapticFeedbackConstants.CLOCK_TICK)
                                    onSaveDraft(updated)
                                }
                            )
                        }

                        ContactsScreenMode.DETAIL -> {
                            val contact = selectedContact ?: lastSelectedContact
                            if (contact != null) {
                                ContactDetailView(
                                contact = contact,
                                note = selectedContactNote.ifBlank { contact.note },
                                isPinnedToHome = contact.isPinnedToHome(speedDialNormalized),
                                onBack = {
                                    triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                    onClearSelectedContact()
                                },
                                onEdit = {
                                    triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                    onStartEditContact(contact, selectedContactNote.ifBlank { contact.note })
                                },
                                onToggleStar = {
                                    triggerHaptic(HapticFeedbackConstants.CLOCK_TICK)
                                    onToggleStar(contact)
                                },
                                onCallNumber = { number ->
                                    triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                    onCallNumber(contact.displayName, number)
                                },
                                onMessageNumber = { number ->
                                    triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                    onMessageNumber(contact.displayName, number)
                                },
                                onEmailAddress = { email ->
                                    triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                    onEmailAddress(email)
                                },
                                onCopyText = { text ->
                                    triggerHaptic(HapticFeedbackConstants.CLOCK_TICK)
                                    onCopyText(text)
                                },
                                onTogglePinToHome = {
                                    val targetPhone = contact.phones.firstOrNull {
                                        it.normalizedNumber in speedDialNormalized
                                    }?.number ?: contact.primaryPhone
                                    if (!targetPhone.isNullOrBlank()) {
                                        triggerHaptic(HapticFeedbackConstants.CLOCK_TICK)
                                        onTogglePinToHome(contact.displayName, targetPhone)
                                    }
                                },
                                onOpenInSystem = {
                                    triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                    onOpenInSystemContact(contact)
                                },
                                onDelete = {
                                    triggerHaptic(HapticFeedbackConstants.LONG_PRESS)
                                    onDeleteContact(contact)
                                }
                            )
                        }
                    }

                    ContactsScreenMode.LIST -> {
                        ContactsListView(
                            contacts = contacts,
                            speedDialNormalized = speedDialNormalized,
                            hasReadPermission = hasReadPermission,
                            hasPromptedPermission = hasPromptedPermission,
                            isLoading = isLoading,
                            searchQuery = searchQuery,
                            filter = filter,
                            onSearchQueryChange = { searchQuery = it },
                            onFilterChange = { next ->
                                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                filter = next
                            },
                            onBack = {
                                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                onClose()
                            },
                            onCreateContact = {
                                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                onStartCreateContact()
                            },
                            onRequestPermission = {
                                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                onRequestPermission()
                            },
                            onOpenAppSettings = {
                                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                onOpenAppSettings()
                            },
                            onOpenSystemContacts = {
                                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                onOpenSystemContacts()
                            },
                            onSelectContact = { contact ->
                                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                onSelectContact(contact)
                            },
                            onCallContact = { contact ->
                                val phone = contact.primaryPhone
                                if (!phone.isNullOrBlank()) {
                                    triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                    onCallNumber(contact.displayName, phone)
                                }
                            },
                            onMessageContact = { contact ->
                                val phone = contact.primaryPhone
                                if (!phone.isNullOrBlank()) {
                                    triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                                    onMessageNumber(contact.displayName, phone)
                                }
                            },
                            onIndexTick = {
                                triggerHaptic(HapticFeedbackConstants.CLOCK_TICK)
                            }
                        )
                    }
                }
                }
            }
        }

        // Transient monochrome status pill (Copied / Saved / Deleted)
        if (!statusNotice.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(bottom = 22.dp)
                    .background(MaterialTheme.colorScheme.onBackground)
                    .border(1.dp, MaterialTheme.colorScheme.background, RoundedCornerShape(0.dp))
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = statusNotice,
                    style = TextStyle(
                        fontFamily = OpenDyslexicFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    ),
                    color = MaterialTheme.colorScheme.background
                )
            }
        }
    }
    }
}

@Composable
private fun ContactsListView(
    contacts: List<DeviceContact>,
    speedDialNormalized: Set<String>,
    hasReadPermission: Boolean,
    hasPromptedPermission: Boolean,
    isLoading: Boolean,
    searchQuery: String,
    filter: ContactsFilter,
    onSearchQueryChange: (String) -> Unit,
    onFilterChange: (ContactsFilter) -> Unit,
    onBack: () -> Unit,
    onCreateContact: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenSystemContacts: () -> Unit,
    onSelectContact: (DeviceContact) -> Unit,
    onCallContact: (DeviceContact) -> Unit,
    onMessageContact: (DeviceContact) -> Unit,
    onIndexTick: () -> Unit
) {
    val favoritesCount = remember(contacts, speedDialNormalized) {
        contacts.count { it.starred || it.isPinnedToHome(speedDialNormalized) }
    }
    val filteredContacts = remember(contacts, searchQuery, filter, speedDialNormalized) {
        ContactsRepository.filterContacts(
            contacts = contacts,
            query = searchQuery,
            filter = filter,
            speedDialNormalizedNumbers = speedDialNormalized
        )
    }
    val sections = remember(filteredContacts) {
        ContactsRepository.groupContactsBySection(filteredContacts)
    }
    val sectionIndexMap = remember(sections) {
        val map = LinkedHashMap<String, Int>(sections.size)
        var cursor = 0
        for (section in sections) {
            map[section.letter] = cursor
            cursor += 1 + section.contacts.size
        }
        map
    }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxSize()) {
        // Top Header Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SquareBackButton(
                    contentDesc = stringResource(id = R.string.calc_back),
                    onClick = onBack
                )
                Text(
                    text = stringResource(id = R.string.app_contacts),
                    style = TextStyle(
                        fontFamily = OpenDyslexicFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        letterSpacing = 0.25.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (hasReadPermission) {
                MonoOutlineButton(
                    label = stringResource(id = R.string.contacts_new),
                    inverted = true,
                    onClick = onCreateContact
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)

        if (!hasReadPermission) {
            ContactsPermissionEmptyState(
                hasPromptedPermission = hasPromptedPermission,
                onGrantPermission = onRequestPermission,
                onOpenAppSettings = onOpenAppSettings,
                onOpenSystemContacts = onOpenSystemContacts,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
            return
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Search input
        ContactsSearchBar(
            query = searchQuery,
            onQueryChange = onSearchQueryChange
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Filter row: All / Favorites
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MonoOutlineButton(
                label = stringResource(id = R.string.contacts_filter_all, contacts.size),
                inverted = filter == ContactsFilter.ALL,
                onClick = { onFilterChange(ContactsFilter.ALL) },
                modifier = Modifier.weight(1f)
            )
            MonoOutlineButton(
                label = stringResource(id = R.string.contacts_filter_favorites, favoritesCount),
                inverted = filter == ContactsFilter.FAVORITES,
                onClick = { onFilterChange(ContactsFilter.FAVORITES) },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.onBackground)

        if (isLoading && contacts.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(id = R.string.contacts_loading),
                    style = TextStyle(
                        fontFamily = OpenDyslexicFontFamily,
                        fontSize = 14.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else if (sections.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = when {
                            searchQuery.isNotBlank() -> stringResource(id = R.string.contacts_empty_search)
                            filter == ContactsFilter.FAVORITES ->
                                stringResource(id = R.string.contacts_empty_favorites)
                            else -> stringResource(id = R.string.contacts_empty)
                        },
                        style = TextStyle(
                            fontFamily = OpenDyslexicFontFamily,
                            fontSize = 15.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (searchQuery.isBlank() && filter == ContactsFilter.ALL) {
                        MonoOutlineButton(
                            label = stringResource(id = R.string.contacts_new),
                            inverted = true,
                            onClick = onCreateContact
                        )
                    }
                }
            }
        } else {
            val showIndexRail = sections.size >= 3 &&
                filteredContacts.size >= 8 &&
                searchQuery.isBlank()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(bottom = 16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    sections.forEach { section ->
                        item(key = "section_${section.letter}", contentType = "header") {
                            ContactSectionHeader(letter = section.letter)
                        }
                        items(
                            items = section.contacts,
                            key = { "contact_${it.contactId}" },
                            contentType = { "contact" }
                        ) { contact ->
                            ContactListRow(
                                contact = contact,
                                isPinnedToHome = contact.isPinnedToHome(speedDialNormalized),
                                onClick = { onSelectContact(contact) },
                                onCall = { onCallContact(contact) },
                                onMessage = { onMessageContact(contact) }
                            )
                        }
                    }
                }

                if (showIndexRail) {
                    val sectionLetters = remember(sections) { sections.map { it.letter } }
                    AlphabetIndexRail(
                        letters = sectionLetters,
                        onSelectLetter = { letter ->
                            val targetIndex = sectionIndexMap[letter] ?: return@AlphabetIndexRail
                            onIndexTick()
                            coroutineScope.launch {
                                listState.scrollToItem(targetIndex)
                            }
                        },
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(start = 4.dp, top = 6.dp, bottom = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ContactsSearchBar(
    query: String,
    onQueryChange: (String) -> Unit
) {
    val hint = stringResource(id = R.string.contacts_search_hint)
    val clearDesc = stringResource(id = R.string.contacts_clear_search)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .border(1.dp, MaterialTheme.colorScheme.onBackground, RoundedCornerShape(0.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SearchLensGlyph(
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )

        BasicTextField(
            value = query,
            onValueChange = { onQueryChange(it.take(60)) },
            singleLine = true,
            textStyle = TextStyle(
                fontFamily = OpenDyslexicFontFamily,
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onBackground,
                fontFeatureSettings = "tnum"
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.onBackground),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Search
            ),
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = hint,
                            style = TextStyle(
                                fontFamily = OpenDyslexicFontFamily,
                                fontSize = 14.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    innerTextField()
                }
            },
            modifier = Modifier.weight(1f)
        )

        if (query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(0.dp))
                    .semantics { contentDescription = clearDesc }
                    .clickable(role = Role.Button, onClick = { onQueryChange("") }),
                contentAlignment = Alignment.Center
            ) {
                CloseCrossGlyph(
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
private fun ContactSectionHeader(letter: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = 10.dp)
    ) {
        Text(
            text = letter,
            style = TextStyle(
                fontFamily = OpenDyslexicFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 1.sp
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun ContactListRow(
    contact: DeviceContact,
    isPinnedToHome: Boolean,
    onClick: () -> Unit,
    onCall: () -> Unit,
    onMessage: () -> Unit
) {
    val hasPhone = !contact.primaryPhone.isNullOrBlank()
    val highlightAvatar = contact.starred || isPinnedToHome

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Sharp monochrome monogram avatar
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .border(1.dp, MaterialTheme.colorScheme.onBackground, RoundedCornerShape(0.dp))
                    .background(
                        if (highlightAvatar) MaterialTheme.colorScheme.onBackground else Color.Transparent
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = contact.initials,
                    style = TextStyle(
                        fontFamily = OpenDyslexicFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    ),
                    color = if (highlightAvatar) {
                        MaterialTheme.colorScheme.background
                    } else {
                        MaterialTheme.colorScheme.onBackground
                    },
                    maxLines = 1
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = contact.displayName,
                        style = TextStyle(
                            fontFamily = OpenDyslexicFontFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = 16.sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isPinnedToHome) {
                        Text(
                            text = stringResource(id = R.string.contacts_home_badge),
                            style = TextStyle(
                                fontFamily = OpenDyslexicFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp,
                                letterSpacing = 0.6.sp
                            ),
                            color = MaterialTheme.colorScheme.background,
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.onBackground)
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    } else if (contact.starred) {
                        StarGlyph(
                            color = MaterialTheme.colorScheme.onBackground,
                            filled = true,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }

                val subtitle = contact.primaryPhone
                    ?: contact.emails.firstOrNull()?.address
                    ?: stringResource(id = R.string.contacts_no_phone)
                Text(
                    text = subtitle,
                    style = TextStyle(
                        fontFamily = OpenDyslexicFontFamily,
                        fontSize = 12.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (hasPhone) {
                Spacer(modifier = Modifier.width(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ContactSquareIconButton(
                        iconRes = R.drawable.ic_boring_phone,
                        contentDesc = stringResource(id = R.string.content_desc_call, contact.displayName),
                        onClick = onCall
                    )
                    ContactSquareIconButton(
                        iconRes = R.drawable.ic_boring_messages,
                        contentDesc = stringResource(id = R.string.content_desc_message, contact.displayName),
                        onClick = onMessage
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun AlphabetIndexRail(
    letters: List<String>,
    onSelectLetter: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (letters.isEmpty()) return
    var railHeightPx by remember { mutableIntStateOf(1) }
    var lastLetter by remember { mutableStateOf<String?>(null) }
    val currentOnSelectLetter by rememberUpdatedState(onSelectLetter)

    val dispatchAtY: (Float) -> Unit = { y ->
        if (railHeightPx > 0 && letters.isNotEmpty()) {
            val fraction = (y / railHeightPx.toFloat()).coerceIn(0f, 0.9999f)
            val index = (fraction * letters.size).toInt().coerceIn(0, letters.lastIndex)
            val letter = letters[index]
            if (letter != lastLetter) {
                lastLetter = letter
                currentOnSelectLetter(letter)
            }
        }
    }

    Column(
        modifier = modifier
            .width(28.dp)
            .systemGestureExclusion()
            .onSizeChanged { railHeightPx = it.height.coerceAtLeast(1) }
            .pointerInput(letters) {
                detectTapGestures { offset ->
                    lastLetter = null
                    dispatchAtY(offset.y)
                }
            }
            .pointerInput(letters) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        lastLetter = null
                        dispatchAtY(offset.y)
                    },
                    onVerticalDrag = { change, _ ->
                        dispatchAtY(change.position.y)
                    },
                    onDragEnd = { lastLetter = null },
                    onDragCancel = { lastLetter = null }
                )
            },
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        letters.forEach { letter ->
            Text(
                text = letter,
                style = TextStyle(
                    fontFamily = OpenDyslexicFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ContactDetailView(
    contact: DeviceContact,
    note: String,
    isPinnedToHome: Boolean,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onToggleStar: () -> Unit,
    onCallNumber: (String) -> Unit,
    onMessageNumber: (String) -> Unit,
    onEmailAddress: (String) -> Unit,
    onCopyText: (String) -> Unit,
    onTogglePinToHome: () -> Unit,
    onOpenInSystem: () -> Unit,
    onDelete: () -> Unit
) {
    var confirmDelete by remember(contact.contactId) { mutableStateOf(false) }
    val primaryPhone = contact.primaryPhone
    val hasPhone = !primaryPhone.isNullOrBlank()
    val starDesc = stringResource(
        id = if (contact.starred) R.string.contacts_star_remove else R.string.contacts_star_add
    )
    val reducedMotion = LocalReducedMotion.current
    val starInteraction = remember { MutableInteractionSource() }
    val starBounce = remember(contact.contactId) { Animatable(1f) }
    var previousStarred by remember(contact.contactId) { mutableStateOf(contact.starred) }
    LaunchedEffect(contact.starred, reducedMotion) {
        val wasStarred = previousStarred
        previousStarred = contact.starred
        if (!wasStarred && contact.starred && !reducedMotion) {
            starBounce.animateTo(1.26f, animationSpec = tween(durationMillis = 100))
            starBounce.animateTo(1f, animationSpec = MotionTokens.BouncyAccentSpring)
        } else {
            starBounce.snapTo(1f)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Detail top bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SquareBackButton(
                contentDesc = stringResource(id = R.string.contacts_back),
                onClick = onBack
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .tactilePressScale(starInteraction, reducedMotion)
                        .border(1.dp, MaterialTheme.colorScheme.onBackground, RoundedCornerShape(0.dp))
                        .background(
                            if (contact.starred) MaterialTheme.colorScheme.onBackground else Color.Transparent
                        )
                        .semantics { contentDescription = starDesc }
                        .clickable(
                            interactionSource = starInteraction,
                            indication = LocalIndication.current,
                            role = Role.Button,
                            onClick = onToggleStar
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    StarGlyph(
                        color = if (contact.starred) {
                            MaterialTheme.colorScheme.background
                        } else {
                            MaterialTheme.colorScheme.onBackground
                        },
                        filled = contact.starred,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer {
                                scaleX = starBounce.value
                                scaleY = starBounce.value
                            }
                    )
                }

                MonoOutlineButton(
                    label = stringResource(id = R.string.action_edit),
                    inverted = false,
                    onClick = onEdit
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 20.dp, bottom = 20.dp)
        ) {
            // Identity Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .border(1.5.dp, MaterialTheme.colorScheme.onBackground, RoundedCornerShape(0.dp))
                        .background(
                            if (contact.starred || isPinnedToHome) {
                                MaterialTheme.colorScheme.onBackground
                            } else {
                                Color.Transparent
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = contact.initials,
                        style = TextStyle(
                            fontFamily = OpenDyslexicFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        ),
                        color = if (contact.starred || isPinnedToHome) {
                            MaterialTheme.colorScheme.background
                        } else {
                            MaterialTheme.colorScheme.onBackground
                        }
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = contact.displayName,
                        style = TextStyle(
                            fontFamily = OpenDyslexicFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            lineHeight = 28.sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (hasPhone) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = primaryPhone,
                            style = TextStyle(
                                fontFamily = OpenDyslexicFontFamily,
                                fontSize = 14.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Primary Call / Message Action Buttons
            if (hasPhone) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MonoActionTileButton(
                        label = stringResource(id = R.string.contacts_action_call),
                        iconRes = R.drawable.ic_boring_phone,
                        inverted = true,
                        onClick = { onCallNumber(primaryPhone) },
                        modifier = Modifier.weight(1f)
                    )
                    MonoActionTileButton(
                        label = stringResource(id = R.string.contacts_action_message),
                        iconRes = R.drawable.ic_boring_messages,
                        inverted = false,
                        onClick = { onMessageNumber(primaryPhone) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                MonoOutlineButton(
                    label = stringResource(
                        id = if (isPinnedToHome) R.string.contacts_pinned_home else R.string.contacts_pin_home
                    ),
                    inverted = isPinnedToHome,
                    onClick = onTogglePinToHome,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Phone Numbers Section
            if (contact.phones.isNotEmpty()) {
                Spacer(modifier = Modifier.height(22.dp))
                DetailSectionLabel(text = stringResource(id = R.string.contacts_section_phones))
                Spacer(modifier = Modifier.height(6.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(0.dp))
                ) {
                    contact.phones.forEachIndexed { index, phone ->
                        if (index > 0) {
                            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button, onClick = { onCopyText(phone.number) })
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = phone.number,
                                    style = TextStyle(
                                        fontFamily = OpenDyslexicFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${phone.label} · ${stringResource(id = R.string.contacts_copy_hint)}",
                                    style = TextStyle(
                                        fontFamily = OpenDyslexicFontFamily,
                                        fontSize = 11.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ContactSquareIconButton(
                                    iconRes = R.drawable.ic_boring_phone,
                                    contentDesc = stringResource(id = R.string.content_desc_call, contact.displayName),
                                    onClick = { onCallNumber(phone.number) }
                                )
                                ContactSquareIconButton(
                                    iconRes = R.drawable.ic_boring_messages,
                                    contentDesc = stringResource(id = R.string.content_desc_message, contact.displayName),
                                    onClick = { onMessageNumber(phone.number) }
                                )
                            }
                        }
                    }
                }
            }

            // Emails Section
            if (contact.emails.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                DetailSectionLabel(text = stringResource(id = R.string.contacts_section_emails))
                Spacer(modifier = Modifier.height(6.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(0.dp))
                ) {
                    contact.emails.forEachIndexed { index, email ->
                        if (index > 0) {
                            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button, onClick = { onCopyText(email.address) })
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = email.address,
                                    style = TextStyle(
                                        fontFamily = OpenDyslexicFontFamily,
                                        fontSize = 14.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${email.label} · ${stringResource(id = R.string.contacts_copy_hint)}",
                                    style = TextStyle(
                                        fontFamily = OpenDyslexicFontFamily,
                                        fontSize = 11.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            MonoOutlineButton(
                                label = stringResource(id = R.string.contacts_action_email),
                                inverted = false,
                                onClick = { onEmailAddress(email.address) }
                            )
                        }
                    }
                }
            }

            // Notes Section
            if (note.isNotBlank()) {
                Spacer(modifier = Modifier.height(20.dp))
                DetailSectionLabel(text = stringResource(id = R.string.contacts_section_notes))
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(0.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = note,
                        style = TextStyle(
                            fontFamily = OpenDyslexicFontFamily,
                            fontSize = 14.sp,
                            lineHeight = 20.sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
            Spacer(modifier = Modifier.height(14.dp))

            // Footer management actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MonoOutlineButton(
                    label = stringResource(id = R.string.contacts_open_in_system),
                    inverted = false,
                    onClick = onOpenInSystem,
                    modifier = Modifier.weight(1f)
                )
                MonoOutlineButton(
                    label = stringResource(
                        id = if (confirmDelete) R.string.contacts_confirm_delete else R.string.contacts_delete
                    ),
                    inverted = confirmDelete,
                    onClick = {
                        if (confirmDelete) {
                            confirmDelete = false
                            onDelete()
                        } else {
                            confirmDelete = true
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ContactEditorView(
    initialDraft: ContactDraft,
    writableAccounts: List<ContactAccount>,
    isSaving: Boolean,
    onCancel: () -> Unit,
    onSave: (ContactDraft) -> Unit
) {
    val isEditing = initialDraft.contactId != null
    var name by rememberSaveable(initialDraft) { mutableStateOf(initialDraft.name) }
    var phone by rememberSaveable(initialDraft) { mutableStateOf(initialDraft.phone) }
    var phoneType by rememberSaveable(initialDraft) { mutableIntStateOf(initialDraft.phoneType) }
    var email by rememberSaveable(initialDraft) { mutableStateOf(initialDraft.email) }
    var note by rememberSaveable(initialDraft) { mutableStateOf(initialDraft.note) }
    var pinToHome by rememberSaveable(initialDraft) { mutableStateOf(initialDraft.pinToHome) }
    val initialAccount = remember(initialDraft, writableAccounts) {
        if (initialDraft.targetAccount.isGoogle) {
            initialDraft.targetAccount
        } else {
            ContactsRepository.selectPreferredAccount(writableAccounts)
        }
    }
    var selectedAccountName by rememberSaveable(initialDraft) { mutableStateOf(initialAccount.accountName) }
    var selectedAccountType by rememberSaveable(initialDraft) { mutableStateOf(initialAccount.accountType) }
    val selectedAccount = remember(selectedAccountName, selectedAccountType) {
        if (!selectedAccountName.isNullOrBlank() && !selectedAccountType.isNullOrBlank()) {
            ContactAccount(selectedAccountName, selectedAccountType)
        } else {
            ContactAccount.DEVICE
        }
    }
    var userPickedAccount by rememberSaveable(initialDraft) { mutableStateOf(false) }
    LaunchedEffect(writableAccounts) {
        if (!userPickedAccount && selectedAccount.isDeviceLocal) {
            val preferred = ContactsRepository.selectPreferredAccount(writableAccounts)
            if (preferred.isGoogle) {
                selectedAccountName = preferred.accountName
                selectedAccountType = preferred.accountType
            }
        }
    }
    var validationError by rememberSaveable(initialDraft) { mutableStateOf(false) }

    val submit: () -> Unit = {
        if (!isSaving) {
            val cleanName = ContactsRepository.sanitizeName(name)
            val cleanPhone = ContactsRepository.sanitizePhone(phone)
            if (cleanName.isEmpty() && SpeedDialRepository.normalizePhoneNumber(cleanPhone).isEmpty()) {
                validationError = true
            } else {
                validationError = false
                onSave(
                    ContactDraft(
                        contactId = initialDraft.contactId,
                        name = cleanName,
                        phone = cleanPhone,
                        phoneType = phoneType,
                        email = email.trim(),
                        emailType = initialDraft.emailType,
                        note = note.trim(),
                        pinToHome = pinToHome,
                        accountName = selectedAccount.accountName,
                        accountType = selectedAccount.accountType
                    )
                )
            }
        }
    }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.onBackground,
        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        focusedTextColor = MaterialTheme.colorScheme.onBackground,
        unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
        focusedLabelColor = MaterialTheme.colorScheme.onBackground,
        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        cursorColor = MaterialTheme.colorScheme.onBackground
    )

    Column(modifier = Modifier.fillMaxSize()) {
        // Editor Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SquareBackButton(
                    contentDesc = stringResource(id = R.string.action_cancel),
                    onClick = onCancel
                )
                Text(
                    text = stringResource(
                        id = if (isEditing) R.string.contacts_edit_title else R.string.contacts_new_title
                    ),
                    style = TextStyle(
                        fontFamily = OpenDyslexicFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            MonoOutlineButton(
                label = stringResource(id = R.string.action_done),
                inverted = true,
                enabled = !isSaving,
                onClick = submit
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (validationError) {
                Text(
                    text = stringResource(id = R.string.contacts_name_required),
                    style = TextStyle(
                        fontFamily = OpenDyslexicFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    ),
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.onBackground)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it.take(ContactsRepository.MAX_NAME_LENGTH)
                    if (validationError) validationError = false
                },
                label = {
                    Text(
                        text = stringResource(id = R.string.contacts_field_name),
                        style = TextStyle(fontFamily = OpenDyslexicFontFamily, fontSize = 13.sp)
                    )
                },
                textStyle = TextStyle(
                    fontFamily = OpenDyslexicFontFamily,
                    fontSize = 16.sp
                ),
                singleLine = true,
                shape = RoundedCornerShape(0.dp),
                colors = textFieldColors,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = phone,
                onValueChange = {
                    phone = it.take(ContactsRepository.MAX_PHONE_LENGTH)
                    if (validationError) validationError = false
                },
                label = {
                    Text(
                        text = stringResource(id = R.string.contacts_field_phone),
                        style = TextStyle(fontFamily = OpenDyslexicFontFamily, fontSize = 13.sp)
                    )
                },
                textStyle = TextStyle(
                    fontFamily = OpenDyslexicFontFamily,
                    fontSize = 16.sp,
                    fontFeatureSettings = "tnum"
                ),
                singleLine = true,
                shape = RoundedCornerShape(0.dp),
                colors = textFieldColors,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Phone,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.fillMaxWidth()
            )

            // Phone type selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DetailSectionLabel(text = stringResource(id = R.string.contacts_field_phone_type))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CONTACT_PHONE_TYPE_OPTIONS.forEach { (typeValue, labelRes) ->
                        MonoOutlineButton(
                            label = stringResource(id = labelRes),
                            inverted = phoneType == typeValue,
                            onClick = { phoneType = typeValue },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = email,
                onValueChange = { email = it.take(ContactsRepository.MAX_EMAIL_LENGTH) },
                label = {
                    Text(
                        text = stringResource(id = R.string.contacts_field_email),
                        style = TextStyle(fontFamily = OpenDyslexicFontFamily, fontSize = 13.sp)
                    )
                },
                textStyle = TextStyle(
                    fontFamily = OpenDyslexicFontFamily,
                    fontSize = 15.sp
                ),
                singleLine = true,
                shape = RoundedCornerShape(0.dp),
                colors = textFieldColors,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(ContactsRepository.MAX_NOTE_LENGTH) },
                label = {
                    Text(
                        text = stringResource(id = R.string.contacts_field_notes),
                        style = TextStyle(fontFamily = OpenDyslexicFontFamily, fontSize = 13.sp)
                    )
                },
                textStyle = TextStyle(
                    fontFamily = OpenDyslexicFontFamily,
                    fontSize = 15.sp
                ),
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(0.dp),
                colors = textFieldColors,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth()
            )

            if (!isEditing) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DetailSectionLabel(text = stringResource(id = R.string.contacts_save_to_label))
                    writableAccounts.forEach { account ->
                        val label = if (account.isGoogle) {
                            stringResource(id = R.string.contacts_account_google, account.accountName.orEmpty())
                        } else {
                            stringResource(id = R.string.contacts_account_device)
                        }
                        val isSelected = selectedAccount == account
                        MonoOutlineButton(
                            label = if (isSelected) "✓ $label" else label,
                            inverted = isSelected,
                            onClick = {
                                userPickedAccount = true
                                selectedAccountName = account.accountName
                                selectedAccountType = account.accountType
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            if (!isEditing && SpeedDialRepository.normalizePhoneNumber(phone).isNotEmpty()) {
                MonoOutlineButton(
                    label = if (pinToHome) {
                        "✓ ${stringResource(id = R.string.contacts_pin_after_save)}"
                    } else {
                        stringResource(id = R.string.contacts_pin_after_save)
                    },
                    inverted = pinToHome,
                    onClick = { pinToHome = !pinToHome },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            MonoOutlineButton(
                label = stringResource(id = R.string.action_save),
                inverted = true,
                enabled = !isSaving,
                onClick = submit,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ContactsPermissionEmptyState(
    hasPromptedPermission: Boolean,
    onGrantPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenSystemContacts: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(vertical = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = stringResource(id = R.string.contacts_permission_title),
            style = TextStyle(
                fontFamily = OpenDyslexicFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            ),
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = stringResource(id = R.string.contacts_permission_body),
            style = TextStyle(
                fontFamily = OpenDyslexicFontFamily,
                fontSize = 14.sp,
                lineHeight = 22.sp
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(22.dp))

        MonoOutlineButton(
            label = stringResource(id = R.string.contacts_permission_grant),
            inverted = true,
            onClick = onGrantPermission,
            modifier = Modifier.fillMaxWidth()
        )

        if (hasPromptedPermission) {
            Spacer(modifier = Modifier.height(10.dp))
            MonoOutlineButton(
                label = stringResource(id = R.string.contacts_permission_settings),
                inverted = false,
                onClick = onOpenAppSettings,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        MonoOutlineButton(
            label = stringResource(id = R.string.contacts_open_system),
            inverted = false,
            onClick = onOpenSystemContacts,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun DetailSectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = TextStyle(
            fontFamily = OpenDyslexicFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 1.sp
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun SquareBackButton(
    contentDesc: String,
    onClick: () -> Unit
) {
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(44.dp)
            .tactilePressScale(interactionSource, reducedMotion)
            .border(1.dp, MaterialTheme.colorScheme.onBackground, RoundedCornerShape(0.dp))
            .semantics { contentDescription = contentDesc }
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        ContactsBackArrowGlyph(
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ContactSquareIconButton(
    iconRes: Int,
    contentDesc: String,
    onClick: () -> Unit
) {
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(44.dp)
            .tactilePressScale(interactionSource, reducedMotion)
            .border(1.dp, MaterialTheme.colorScheme.onBackground, RoundedCornerShape(0.dp))
            .semantics { contentDescription = contentDesc }
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .padding(10.dp),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onBackground),
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun MonoActionTileButton(
    label: String,
    iconRes: Int,
    inverted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val contentColor = if (inverted) {
        MaterialTheme.colorScheme.background
    } else {
        MaterialTheme.colorScheme.onBackground
    }
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .tactilePressScale(interactionSource, reducedMotion, pressedScale = 0.96f)
            .border(1.dp, MaterialTheme.colorScheme.onBackground, RoundedCornerShape(0.dp))
            .background(if (inverted) MaterialTheme.colorScheme.onBackground else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(contentColor),
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = TextStyle(
                fontFamily = OpenDyslexicFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            ),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MonoOutlineButton(
    label: String,
    inverted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .border(1.dp, MaterialTheme.colorScheme.onBackground, RoundedCornerShape(0.dp))
            .background(if (inverted) MaterialTheme.colorScheme.onBackground else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontFamily = OpenDyslexicFontFamily,
                fontWeight = if (inverted) FontWeight.Bold else FontWeight.Normal,
                fontSize = 12.sp,
                fontFeatureSettings = "tnum"
            ),
            color = if (inverted) {
                MaterialTheme.colorScheme.background
            } else {
                MaterialTheme.colorScheme.onBackground
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ---- Geometric Monochrome Canvas Glyphs (matching Launcher & Calculator aesthetic) ----

@Composable
private fun ContactsBackArrowGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokePx = 1.75.dp.toPx()
        val cy = size.height / 2f
        val left = size.width * 0.16f
        val right = size.width * 0.84f
        val head = size.width * 0.30f

        drawLine(
            color = color,
            start = Offset(right, cy),
            end = Offset(left, cy),
            strokeWidth = strokePx,
            cap = StrokeCap.Square
        )
        val chevron = Path().apply {
            moveTo(left + head, cy - head)
            lineTo(left, cy)
            lineTo(left + head, cy + head)
        }
        drawPath(
            path = chevron,
            color = color,
            style = Stroke(width = strokePx, cap = StrokeCap.Square, join = StrokeJoin.Miter)
        )
    }
}

@Composable
private fun SearchLensGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokePx = 1.6.dp.toPx()
        val radius = size.minDimension * 0.32f
        val center = Offset(size.width * 0.42f, size.height * 0.42f)
        drawCircle(
            color = color,
            radius = radius,
            center = center,
            style = Stroke(width = strokePx)
        )
        val handleStart = Offset(center.x + radius * 0.72f, center.y + radius * 0.72f)
        val handleEnd = Offset(size.width * 0.90f, size.height * 0.90f)
        drawLine(
            color = color,
            start = handleStart,
            end = handleEnd,
            strokeWidth = strokePx,
            cap = StrokeCap.Square
        )
    }
}

@Composable
private fun CloseCrossGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokePx = 1.6.dp.toPx()
        val inset = size.minDimension * 0.14f
        drawLine(
            color = color,
            start = Offset(inset, inset),
            end = Offset(size.width - inset, size.height - inset),
            strokeWidth = strokePx,
            cap = StrokeCap.Square
        )
        drawLine(
            color = color,
            start = Offset(size.width - inset, inset),
            end = Offset(inset, size.height - inset),
            strokeWidth = strokePx,
            cap = StrokeCap.Square
        )
    }
}

@Composable
private fun StarGlyph(
    color: Color,
    filled: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val outerR = size.minDimension * 0.46f
        val innerR = outerR * 0.44f
        val path = Path()
        for (i in 0 until 10) {
            val angleRad = Math.toRadians((-90.0 + i * 36.0))
            val r = if (i % 2 == 0) outerR else innerR
            val x = cx + (r * cos(angleRad)).toFloat()
            val y = cy + (r * sin(angleRad)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()

        if (filled) {
            drawPath(path = path, color = color, style = Fill)
        } else {
            drawPath(
                path = path,
                color = color,
                style = Stroke(
                    width = 1.5.dp.toPx(),
                    cap = StrokeCap.Square,
                    join = StrokeJoin.Miter
                )
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MinimalContactsPreview() {
    MinimalLauncherTheme(darkTheme = true) {
        MinimalContactsContent(
            contacts = listOf(
                DeviceContact(
                    contactId = 1L,
                    lookupKey = "k1",
                    displayName = "Alex Mercer",
                    phones = listOf(ContactPhone("(306) 555-0142", "3065550142", "Mobile")),
                    starred = true
                ),
                DeviceContact(
                    contactId = 2L,
                    lookupKey = "k2",
                    displayName = "Mom",
                    phones = listOf(ContactPhone("(306) 555-0199", "3065550199", "Mobile"))
                )
            ),
            speedDialContacts = listOf(SpeedDialContact("1", "Mom", "3065550199")),
            hasReadPermission = true
        )
    }
}
