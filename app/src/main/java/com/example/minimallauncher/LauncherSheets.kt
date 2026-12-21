package com.example.minimallauncher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeedDialSheet(
    mode: SpeedDialMode,
    contacts: List<SpeedDialContact>,
    onDismiss: () -> Unit,
    onMessageContact: (SpeedDialContact) -> Unit,
    onCallContact: (SpeedDialContact) -> Unit,
    onPickContact: () -> Unit,
    onAddManualContact: (name: String, phone: String) -> Unit,
    onRemoveContact: (SpeedDialContact) -> Unit,
    onMoveContact: (SpeedDialContact, Int) -> Unit = { _, _ -> }
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isEditing by remember { mutableStateOf(false) }
    var showManualForm by remember { mutableStateOf(false) }
    var draftName by remember { mutableStateOf("") }
    var draftPhone by remember { mutableStateOf("") }

    LaunchedEffect(contacts.size) {
        if (contacts.isEmpty()) {
            isEditing = false
        }
        if (contacts.size >= SpeedDialRepository.MAX_CONTACTS) {
            showManualForm = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(0.dp),
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        dragHandle = { MinimalSheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (mode == SpeedDialMode.MESSAGES) {
                        stringResource(id = R.string.speed_dial_messages_title)
                    } else {
                        stringResource(id = R.string.speed_dial_phone_title)
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (contacts.isNotEmpty()) {
                        MinimalActionPill(
                            label = if (isEditing) {
                                stringResource(id = R.string.action_done)
                            } else {
                                stringResource(id = R.string.action_edit)
                            },
                            selected = isEditing,
                            onClick = { isEditing = !isEditing }
                        )
                    }
                    MinimalActionPill(
                        label = stringResource(id = R.string.action_close),
                        selected = false,
                        onClick = onDismiss
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = if (mode == SpeedDialMode.MESSAGES) {
                    stringResource(id = R.string.speed_dial_messages_hint)
                } else {
                    stringResource(id = R.string.speed_dial_phone_hint)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)

            if (contacts.isEmpty()) {
                Text(
                    text = stringResource(id = R.string.speed_dial_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 20.dp)
                )
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
            } else {
                contacts.forEachIndexed { index, contact ->
                    key(contact.id) {
                        SpeedDialContactRow(
                            contact = contact,
                            mode = mode,
                            isEditing = isEditing,
                            canMoveUp = index > 0,
                            canMoveDown = index < contacts.lastIndex,
                            onPrimaryClick = {
                                if (mode == SpeedDialMode.MESSAGES) {
                                    onMessageContact(contact)
                                } else {
                                    onCallContact(contact)
                                }
                            },
                            onSecondaryClick = {
                                if (mode == SpeedDialMode.MESSAGES) {
                                    onCallContact(contact)
                                } else {
                                    onMessageContact(contact)
                                }
                            },
                            onMoveUp = { onMoveContact(contact, -1) },
                            onMoveDown = { onMoveContact(contact, 1) },
                            onRemove = { onRemoveContact(contact) }
                        )
                        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
                    }
                }
            }

            if (contacts.size < SpeedDialRepository.MAX_CONTACTS) {
                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MinimalOutlineButton(
                        label = stringResource(id = R.string.speed_dial_pick_contact),
                        filled = true,
                        onClick = onPickContact,
                        modifier = Modifier.weight(1f)
                    )
                    MinimalOutlineButton(
                        label = stringResource(id = R.string.speed_dial_add_manual),
                        filled = showManualForm,
                        onClick = { showManualForm = !showManualForm },
                        modifier = Modifier.weight(1f)
                    )
                }

                if (showManualForm) {
                    Spacer(modifier = Modifier.height(14.dp))
                    val canSave = draftName.isNotBlank() &&
                        SpeedDialRepository.normalizePhoneNumber(draftPhone).isNotEmpty()
                    val saveDraft = {
                        if (canSave) {
                            onAddManualContact(draftName, draftPhone)
                            draftName = ""
                            draftPhone = ""
                            showManualForm = false
                        }
                    }
                    val fieldColors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.onBackground,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedTextColor = MaterialTheme.colorScheme.onBackground,
                        unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                        cursorColor = MaterialTheme.colorScheme.onBackground,
                        focusedLabelColor = MaterialTheme.colorScheme.onBackground,
                        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { draftName = it.take(SpeedDialRepository.MAX_NAME_LENGTH) },
                        label = { Text(stringResource(id = R.string.speed_dial_name_label)) },
                        singleLine = true,
                        shape = RoundedCornerShape(0.dp),
                        colors = fieldColors,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Next
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = draftPhone,
                        onValueChange = { draftPhone = it.take(SpeedDialRepository.MAX_PHONE_LENGTH) },
                        label = { Text(stringResource(id = R.string.speed_dial_phone_label)) },
                        singleLine = true,
                        shape = RoundedCornerShape(0.dp),
                        colors = fieldColors,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Phone,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { saveDraft() }),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    MinimalOutlineButton(
                        label = stringResource(id = R.string.action_save),
                        filled = canSave,
                        enabled = canSave,
                        onClick = saveDraft,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(
                        id = R.string.speed_dial_max_reached,
                        SpeedDialRepository.MAX_CONTACTS
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SpeedDialContactRow(
    contact: SpeedDialContact,
    mode: SpeedDialMode,
    isEditing: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onPrimaryClick: () -> Unit,
    onSecondaryClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(enabled = !isEditing, role = Role.Button, onClick = onPrimaryClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = contact.name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = contact.phoneNumber,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (isEditing) {
            MinimalSquareIconButton(
                symbol = "↑",
                description = stringResource(id = R.string.content_desc_move_up, contact.name),
                enabled = canMoveUp,
                onClick = onMoveUp
            )
            MinimalSquareIconButton(
                symbol = "↓",
                description = stringResource(id = R.string.content_desc_move_down, contact.name),
                enabled = canMoveDown,
                onClick = onMoveDown
            )
            MinimalActionPill(
                label = stringResource(id = R.string.action_remove),
                selected = true,
                onClick = onRemove
            )
        } else {
            val secondaryIcon = if (mode == SpeedDialMode.MESSAGES) {
                R.drawable.ic_boring_phone
            } else {
                R.drawable.ic_boring_messages
            }
            val secondaryDescription = if (mode == SpeedDialMode.MESSAGES) {
                stringResource(id = R.string.content_desc_call, contact.name)
            } else {
                stringResource(id = R.string.content_desc_message, contact.name)
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .border(1.dp, MaterialTheme.colorScheme.onBackground, RoundedCornerShape(0.dp))
                    .clickable(role = Role.Button, onClick = onSecondaryClick)
                    .padding(9.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = secondaryIcon),
                    contentDescription = secondaryDescription,
                    colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onBackground),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomizationSheet(
    settings: LauncherSettings,
    speedDialCount: Int,
    onUpdateSettings: (LauncherSettings) -> Unit,
    onOpenSpeedDial: () -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var confirmReset by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(0.dp),
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        dragHandle = { MinimalSheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(id = R.string.customize_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                MinimalActionPill(
                    label = stringResource(id = R.string.action_done),
                    selected = true,
                    onClick = onDismiss
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Theme
            SettingSectionLabel(text = stringResource(id = R.string.setting_theme))
            MinimalSegmentedRow(
                options = listOf(
                    ThemePreference.SYSTEM to stringResource(id = R.string.option_system),
                    ThemePreference.LIGHT to stringResource(id = R.string.option_light),
                    ThemePreference.DARK to stringResource(id = R.string.option_dark)
                ),
                selected = settings.theme,
                onSelect = { onUpdateSettings(settings.copy(theme = it)) }
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Font
            SettingSectionLabel(text = stringResource(id = R.string.setting_font))
            MinimalSegmentedRow(
                options = listOf(
                    FontPreference.OPENDYSLEXIC to stringResource(id = R.string.option_opendyslexic),
                    FontPreference.SYSTEM_SANS to stringResource(id = R.string.option_sans)
                ),
                selected = settings.font,
                onSelect = { onUpdateSettings(settings.copy(font = it)) }
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Text Size
            SettingSectionLabel(text = stringResource(id = R.string.setting_text_size))
            MinimalSegmentedRow(
                options = listOf(
                    TextSizePreference.COMPACT to stringResource(id = R.string.option_compact),
                    TextSizePreference.NORMAL to stringResource(id = R.string.option_normal),
                    TextSizePreference.LARGE to stringResource(id = R.string.option_large)
                ),
                selected = settings.textSize,
                onSelect = { onUpdateSettings(settings.copy(textSize = it)) }
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Clock Customization Section
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
            Spacer(modifier = Modifier.height(14.dp))
            SectionHeading(text = stringResource(id = R.string.setting_clock_section))

            SettingSectionLabel(text = stringResource(id = R.string.setting_clock_format))
            MinimalSegmentedRow(
                options = listOf(
                    ClockFormatPreference.SYSTEM to stringResource(id = R.string.option_system),
                    ClockFormatPreference.HOUR_12 to stringResource(id = R.string.option_12h),
                    ClockFormatPreference.HOUR_24 to stringResource(id = R.string.option_24h)
                ),
                selected = settings.clockFormat,
                onSelect = { onUpdateSettings(settings.copy(clockFormat = it)) }
            )

            Spacer(modifier = Modifier.height(12.dp))

            SettingSectionLabel(text = stringResource(id = R.string.setting_clock_size))
            MinimalSegmentedRow(
                options = listOf(
                    ClockSizePreference.COMPACT to stringResource(id = R.string.option_compact),
                    ClockSizePreference.NORMAL to stringResource(id = R.string.option_normal),
                    ClockSizePreference.LARGE to stringResource(id = R.string.option_large)
                ),
                selected = settings.clockSize,
                onSelect = { onUpdateSettings(settings.copy(clockSize = it)) }
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    SettingSectionLabel(text = stringResource(id = R.string.setting_clock_seconds))
                    MinimalSegmentedRow(
                        options = listOf(
                            false to stringResource(id = R.string.option_off),
                            true to stringResource(id = R.string.option_on)
                        ),
                        selected = settings.showClockSeconds,
                        onSelect = { onUpdateSettings(settings.copy(showClockSeconds = it)) }
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    SettingSectionLabel(text = stringResource(id = R.string.setting_clock_ampm))
                    MinimalSegmentedRow(
                        options = listOf(
                            false to stringResource(id = R.string.option_off),
                            true to stringResource(id = R.string.option_on)
                        ),
                        selected = settings.showAmPm,
                        onSelect = { onUpdateSettings(settings.copy(showAmPm = it)) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            SettingSectionLabel(text = stringResource(id = R.string.setting_date_style))
            MinimalSegmentedRow(
                options = listOf(
                    DateStylePreference.SHORT to stringResource(id = R.string.option_short),
                    DateStylePreference.NUMERIC to stringResource(id = R.string.option_numeric),
                    DateStylePreference.HIDDEN to stringResource(id = R.string.option_hidden)
                ),
                selected = settings.dateStyle,
                onSelect = { onUpdateSettings(settings.copy(dateStyle = it)) }
            )

            Spacer(modifier = Modifier.height(12.dp))

            SettingSectionLabel(text = stringResource(id = R.string.setting_next_alarm))
            MinimalSegmentedRow(
                options = listOf(
                    true to stringResource(id = R.string.option_on),
                    false to stringResource(id = R.string.option_off)
                ),
                selected = settings.showNextAlarm,
                onSelect = { onUpdateSettings(settings.copy(showNextAlarm = it)) }
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Layout & Style Section
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
            Spacer(modifier = Modifier.height(14.dp))
            SectionHeading(text = stringResource(id = R.string.setting_layout_section))

            SettingSectionLabel(text = stringResource(id = R.string.setting_app_layout))
            MinimalSegmentedRow(
                options = listOf(
                    AppLayoutPreference.LIST to stringResource(id = R.string.option_list),
                    AppLayoutPreference.GRID_TWO_COLUMN to stringResource(id = R.string.option_grid)
                ),
                selected = settings.appLayout,
                onSelect = { onUpdateSettings(settings.copy(appLayout = it)) }
            )

            if (settings.appLayout == AppLayoutPreference.LIST) {
                Spacer(modifier = Modifier.height(12.dp))
                SettingSectionLabel(text = stringResource(id = R.string.setting_app_alignment))
                MinimalSegmentedRow(
                    options = listOf(
                        AppAlignmentPreference.LEFT to stringResource(id = R.string.option_left),
                        AppAlignmentPreference.CENTER to stringResource(id = R.string.option_center),
                        AppAlignmentPreference.RIGHT to stringResource(id = R.string.option_right)
                    ),
                    selected = settings.appAlignment,
                    onSelect = { onUpdateSettings(settings.copy(appAlignment = it)) }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            SettingSectionLabel(text = stringResource(id = R.string.setting_text_case))
            MinimalSegmentedRow(
                options = listOf(
                    TextCasePreference.NORMAL to stringResource(id = R.string.option_case_normal),
                    TextCasePreference.UPPERCASE to stringResource(id = R.string.option_case_upper),
                    TextCasePreference.LOWERCASE to stringResource(id = R.string.option_case_lower)
                ),
                selected = settings.textCase,
                onSelect = { onUpdateSettings(settings.copy(textCase = it)) }
            )

            Spacer(modifier = Modifier.height(12.dp))

            SettingSectionLabel(text = stringResource(id = R.string.setting_icon_style))
            MinimalSegmentedRow(
                options = listOf(
                    IconStylePreference.BOXED to stringResource(id = R.string.option_boxed),
                    IconStylePreference.PLAIN to stringResource(id = R.string.option_plain),
                    IconStylePreference.TEXT_ONLY to stringResource(id = R.string.option_text_only)
                ),
                selected = settings.iconStyle,
                onSelect = { onUpdateSettings(settings.copy(iconStyle = it)) }
            )

            Spacer(modifier = Modifier.height(12.dp))

            SettingSectionLabel(text = stringResource(id = R.string.setting_row_spacing))
            MinimalSegmentedRow(
                options = listOf(
                    RowSpacingPreference.COMPACT to stringResource(id = R.string.option_compact),
                    RowSpacingPreference.NORMAL to stringResource(id = R.string.option_normal),
                    RowSpacingPreference.AIRY to stringResource(id = R.string.option_airy)
                ),
                selected = settings.rowSpacing,
                onSelect = { onUpdateSettings(settings.copy(rowSpacing = it)) }
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    SettingSectionLabel(text = stringResource(id = R.string.setting_dividers))
                    MinimalSegmentedRow(
                        options = listOf(
                            true to stringResource(id = R.string.option_on),
                            false to stringResource(id = R.string.option_off)
                        ),
                        selected = settings.showDividers,
                        onSelect = { onUpdateSettings(settings.copy(showDividers = it)) }
                    )
                }
                if (settings.appLayout == AppLayoutPreference.LIST) {
                    Column(modifier = Modifier.weight(1f)) {
                        SettingSectionLabel(text = stringResource(id = R.string.setting_row_arrows))
                        MinimalSegmentedRow(
                            options = listOf(
                                true to stringResource(id = R.string.option_on),
                                false to stringResource(id = R.string.option_off)
                            ),
                            selected = settings.showRowArrows,
                            onSelect = { onUpdateSettings(settings.copy(showRowArrows = it)) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Top Bar & Widgets Section
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
            Spacer(modifier = Modifier.height(14.dp))
            SectionHeading(text = stringResource(id = R.string.setting_widgets_section))

            // Flashlight & Battery
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    SettingSectionLabel(text = stringResource(id = R.string.setting_flashlight))
                    MinimalSegmentedRow(
                        options = listOf(
                            true to stringResource(id = R.string.option_on),
                            false to stringResource(id = R.string.option_off)
                        ),
                        selected = settings.showFlashlightButton,
                        onSelect = { onUpdateSettings(settings.copy(showFlashlightButton = it)) }
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    SettingSectionLabel(text = stringResource(id = R.string.setting_battery))
                    MinimalSegmentedRow(
                        options = listOf(
                            true to stringResource(id = R.string.option_on),
                            false to stringResource(id = R.string.option_off)
                        ),
                        selected = settings.showBatteryIndicator,
                        onSelect = { onUpdateSettings(settings.copy(showBatteryIndicator = it)) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Temperature Unit
            SettingSectionLabel(text = stringResource(id = R.string.setting_temp_unit))
            MinimalSegmentedRow(
                options = listOf(
                    TempUnit.CELSIUS to "°C",
                    TempUnit.FAHRENHEIT to "°F"
                ),
                selected = settings.tempUnit,
                onSelect = { onUpdateSettings(settings.copy(tempUnit = it)) }
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Weather Widget & Contacts Widget
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    SettingSectionLabel(text = stringResource(id = R.string.setting_weather_widget))
                    MinimalSegmentedRow(
                        options = listOf(
                            true to stringResource(id = R.string.option_on),
                            false to stringResource(id = R.string.option_off)
                        ),
                        selected = settings.showWeatherWidget,
                        onSelect = { onUpdateSettings(settings.copy(showWeatherWidget = it)) }
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    SettingSectionLabel(text = stringResource(id = R.string.setting_contacts_widget))
                    MinimalSegmentedRow(
                        options = listOf(
                            true to stringResource(id = R.string.option_on),
                            false to stringResource(id = R.string.option_off)
                        ),
                        selected = settings.showContactsWidget,
                        onSelect = { onUpdateSettings(settings.copy(showContactsWidget = it)) }
                    )
                }
            }

            if (settings.showContactsWidget) {
                Spacer(modifier = Modifier.height(12.dp))
                SettingSectionLabel(text = stringResource(id = R.string.setting_contacts_shown))
                MinimalSegmentedRow(
                    options = listOf(
                        2 to "2",
                        3 to "3",
                        5 to "5"
                    ),
                    selected = settings.maxWidgetContacts,
                    onSelect = { onUpdateSettings(settings.copy(maxWidgetContacts = it)) }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Animations & Haptics
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    SettingSectionLabel(text = stringResource(id = R.string.setting_animations))
                    MinimalSegmentedRow(
                        options = listOf(
                            false to stringResource(id = R.string.option_full),
                            true to stringResource(id = R.string.option_reduced)
                        ),
                        selected = settings.reducedMotion,
                        onSelect = { onUpdateSettings(settings.copy(reducedMotion = it)) }
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    SettingSectionLabel(text = stringResource(id = R.string.setting_haptics))
                    MinimalSegmentedRow(
                        options = listOf(
                            true to stringResource(id = R.string.option_on),
                            false to stringResource(id = R.string.option_off)
                        ),
                        selected = settings.hapticFeedback,
                        onSelect = { onUpdateSettings(settings.copy(hapticFeedback = it)) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Gestures Section
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
            Spacer(modifier = Modifier.height(14.dp))
            SectionHeading(text = stringResource(id = R.string.setting_gestures_section))

            val swipeOptions = listOf(
                SwipeAction.NONE to stringResource(id = R.string.option_swipe_none),
                SwipeAction.CAMERA to stringResource(id = R.string.option_swipe_camera),
                SwipeAction.PHONE to stringResource(id = R.string.option_swipe_phone),
                SwipeAction.TEXT_MESSAGES to stringResource(id = R.string.option_swipe_messages),
                SwipeAction.CONTACTS to stringResource(id = R.string.option_swipe_contacts),
                SwipeAction.FLASHLIGHT to stringResource(id = R.string.option_swipe_flashlight),
                SwipeAction.CUSTOMIZE to stringResource(id = R.string.option_swipe_customize)
            )
            SettingSectionLabel(text = stringResource(id = R.string.setting_swipe_left))
            MinimalOptionGrid(
                options = swipeOptions,
                selected = settings.swipeLeftAction,
                columns = 3,
                onSelect = { onUpdateSettings(settings.copy(swipeLeftAction = it)) }
            )

            Spacer(modifier = Modifier.height(12.dp))

            SettingSectionLabel(text = stringResource(id = R.string.setting_swipe_right))
            MinimalOptionGrid(
                options = swipeOptions,
                selected = settings.swipeRightAction,
                columns = 3,
                onSelect = { onUpdateSettings(settings.copy(swipeRightAction = it)) }
            )

            Spacer(modifier = Modifier.height(18.dp))
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
            Spacer(modifier = Modifier.height(14.dp))

            // Speed Dial shortcut
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onOpenSpeedDial)
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(id = R.string.setting_speed_dial_contacts, speedDialCount),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(id = R.string.action_manage),
                    style = MaterialTheme.typography.bodyMedium,
                    textDecoration = TextDecoration.Underline,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
            Spacer(modifier = Modifier.height(14.dp))

            // Home Screen Apps visibility, renaming & order
            var renamingApp by remember { mutableStateOf<LauncherApp?>(null) }
            var renameDraft by remember { mutableStateOf("") }
            val visibleCount = settings.visibleApps.size
            SettingSectionLabel(text = stringResource(id = R.string.setting_home_apps))
            Spacer(modifier = Modifier.height(4.dp))
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
            settings.appOrder.forEachIndexed { index, app ->
                key(app) {
                    val isVisible = app !in settings.hiddenApps
                    val canToggleVisibility = !isVisible || visibleCount > 1
                    val defaultAppLabel = stringResource(id = app.labelRes)
                    val currentCustomLabel = settings.customAppLabels[app]
                    val shownLabel = currentCustomLabel?.takeIf { it.isNotBlank() } ?: defaultAppLabel
                    val isRenamingThis = renamingApp == app

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MinimalActionPill(
                            label = if (isVisible) {
                                stringResource(id = R.string.option_on)
                            } else {
                                stringResource(id = R.string.option_off)
                            },
                            selected = isVisible,
                            enabled = canToggleVisibility,
                            onClick = { onUpdateSettings(settings.withAppVisibilityToggled(app)) }
                        )

                        Image(
                            painter = painterResource(id = app.iconRes),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(
                                if (isVisible) {
                                    MaterialTheme.colorScheme.onBackground
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            ),
                            modifier = Modifier.size(18.dp)
                        )

                        Text(
                            text = shownLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isVisible) {
                                MaterialTheme.colorScheme.onBackground
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        MinimalSquareIconButton(
                            symbol = "Aa",
                            description = stringResource(id = R.string.content_desc_rename_app, defaultAppLabel),
                            enabled = true,
                            onClick = {
                                if (isRenamingThis) {
                                    renamingApp = null
                                } else {
                                    renamingApp = app
                                    renameDraft = currentCustomLabel.orEmpty()
                                }
                            }
                        )
                        MinimalSquareIconButton(
                            symbol = "↑",
                            description = stringResource(id = R.string.content_desc_move_up, defaultAppLabel),
                            enabled = index > 0,
                            onClick = { onUpdateSettings(settings.withAppMoved(app, -1)) }
                        )
                        MinimalSquareIconButton(
                            symbol = "↓",
                            description = stringResource(id = R.string.content_desc_move_down, defaultAppLabel),
                            enabled = index < settings.appOrder.lastIndex,
                            onClick = { onUpdateSettings(settings.withAppMoved(app, 1)) }
                        )
                    }

                    if (isRenamingThis) {
                        val saveRename = {
                            onUpdateSettings(settings.withCustomAppLabel(app, renameDraft))
                            renamingApp = null
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = renameDraft,
                                onValueChange = {
                                    renameDraft = it.take(LauncherSettings.MAX_CUSTOM_LABEL_LENGTH)
                                },
                                placeholder = {
                                    Text(
                                        text = stringResource(id = R.string.rename_app_hint),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(0.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = MaterialTheme.colorScheme.onBackground,
                                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                                    focusedTextColor = MaterialTheme.colorScheme.onBackground,
                                    unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                                    cursorColor = MaterialTheme.colorScheme.onBackground
                                ),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Words,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = { saveRename() }),
                                modifier = Modifier.weight(1f)
                            )
                            if (currentCustomLabel != null || renameDraft.isNotBlank()) {
                                MinimalActionPill(
                                    label = stringResource(id = R.string.action_clear),
                                    selected = false,
                                    onClick = {
                                        onUpdateSettings(settings.withCustomAppLabel(app, ""))
                                        renamingApp = null
                                    }
                                )
                            }
                            MinimalActionPill(
                                label = stringResource(id = R.string.action_done),
                                selected = true,
                                onClick = saveRename
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (confirmReset) {
                    MinimalActionPill(
                        label = stringResource(id = R.string.action_confirm_reset),
                        selected = true,
                        onClick = {
                            confirmReset = false
                            renamingApp = null
                            renameDraft = ""
                            onResetDefaults()
                        }
                    )
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clickable(role = Role.Button) { confirmReset = false }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = stringResource(id = R.string.action_cancel),
                            style = MaterialTheme.typography.bodySmall,
                            textDecoration = TextDecoration.Underline,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clickable(role = Role.Button) { confirmReset = true }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = stringResource(id = R.string.action_reset_defaults),
                            style = MaterialTheme.typography.bodySmall,
                            textDecoration = TextDecoration.Underline,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalSheetDragHandle() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(36.dp)
                .height(2.dp)
                .background(MaterialTheme.colorScheme.outline)
        )
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(bottom = 10.dp)
    )
}

@Composable
private fun SettingSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

@Composable
private fun <T> MinimalOptionGrid(
    options: List<Pair<T, String>>,
    selected: T,
    columns: Int,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        options.chunked(columns).forEach { rowOptions ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rowOptions.forEach { (value, label) ->
                    val isSelected = value == selected
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 38.dp)
                            .border(
                                width = 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onBackground
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                                shape = RoundedCornerShape(0.dp)
                            )
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.onBackground else Color.Transparent
                            )
                            .semantics { this.selected = isSelected }
                            .clickable(role = Role.Tab) { onSelect(value) }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.background
                            } else {
                                MaterialTheme.colorScheme.onBackground
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                repeat(columns - rowOptions.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun <T> MinimalSegmentedRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .border(1.dp, MaterialTheme.colorScheme.onBackground, RoundedCornerShape(0.dp))
    ) {
        options.forEachIndexed { index, (value, label) ->
            val isSelected = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = 40.dp)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.onBackground else Color.Transparent
                    )
                    .semantics { this.selected = isSelected }
                    .clickable(role = Role.Tab) { onSelect(value) }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.background
                    } else {
                        MaterialTheme.colorScheme.onBackground
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (index < options.lastIndex) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.onBackground)
                )
            }
        }
    }
}

@Composable
private fun MinimalActionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val borderColor = if (enabled) {
        MaterialTheme.colorScheme.onBackground
    } else {
        MaterialTheme.colorScheme.outline
    }
    val bgColor = when {
        !enabled && selected -> MaterialTheme.colorScheme.outline
        selected -> MaterialTheme.colorScheme.onBackground
        else -> Color.Transparent
    }
    val textColor = when {
        !enabled && selected -> MaterialTheme.colorScheme.onSurfaceVariant
        selected -> MaterialTheme.colorScheme.background
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onBackground
    }

    Box(
        modifier = modifier
            .border(1.dp, borderColor, RoundedCornerShape(0.dp))
            .background(bgColor)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = textColor
        )
    }
}

@Composable
private fun MinimalOutlineButton(
    label: String,
    filled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val borderColor = if (enabled) {
        MaterialTheme.colorScheme.onBackground
    } else {
        MaterialTheme.colorScheme.outline
    }
    val bgColor = when {
        !enabled -> Color.Transparent
        filled -> MaterialTheme.colorScheme.onBackground
        else -> Color.Transparent
    }
    val textColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        filled -> MaterialTheme.colorScheme.background
        else -> MaterialTheme.colorScheme.onBackground
    }

    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .border(1.dp, borderColor, RoundedCornerShape(0.dp))
            .background(bgColor)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MinimalSquareIconButton(
    symbol: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val borderColor = if (enabled) {
        MaterialTheme.colorScheme.onBackground
    } else {
        MaterialTheme.colorScheme.outline
    }
    val textColor = if (enabled) {
        MaterialTheme.colorScheme.onBackground
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = Modifier
            .size(36.dp)
            .border(1.dp, borderColor, RoundedCornerShape(0.dp))
            .semantics { contentDescription = description }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = symbol,
            style = MaterialTheme.typography.bodySmall,
            color = textColor
        )
    }
}
