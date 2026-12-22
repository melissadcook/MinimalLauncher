package com.example.minimallauncher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppShortcutsSheet(
    app: LauncherApp,
    settings: LauncherSettings,
    contacts: List<SpeedDialContact>,
    flashlightAvailable: Boolean,
    flashlightOn: Boolean,
    onDismiss: () -> Unit,
    onOpenApp: () -> Unit,
    onOpenSystemCalculator: () -> Unit = {},
    onOpenSystemContacts: () -> Unit = {},
    onOpenSystemWeather: () -> Unit = {},
    onOpenSystemCalendar: () -> Unit = {},
    onNewMessage: () -> Unit,
    onOpenKeypad: () -> Unit,
    onNewContact: () -> Unit,
    onMapsSearch: (String) -> Unit,
    onTakePhoto: () -> Unit,
    onRecordVideo: () -> Unit,
    onToggleFlashlight: () -> Unit,
    onNewCalendarEvent: () -> Unit,
    onOpenCalendarToday: () -> Unit,
    onRefreshWeather: () -> Unit,
    onToggleTempUnit: () -> Unit,
    onCallContact: (SpeedDialContact) -> Unit,
    onMessageContact: (SpeedDialContact) -> Unit,
    onOpenSpeedDial: (SpeedDialMode) -> Unit,
    onMoveToTop: () -> Unit,
    onRenameApp: (String) -> Unit,
    onHideApp: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val defaultLabel = stringResource(id = app.labelRes)
    val customLabel = settings.customAppLabels[app]
    val displayTitle = settings.formatAppLabel(app, defaultLabel)
    val canMoveToTop = settings.appOrder.indexOf(app) > 0
    val canHide = settings.visibleApps.size > 1
    val topContacts = contacts.take(3)

    var showRenameForm by remember(app) { mutableStateOf(false) }
    var renameDraft by remember(app, customLabel) { mutableStateOf(customLabel.orEmpty()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(0.dp),
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        dragHandle = {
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.onBackground,
                                shape = RoundedCornerShape(0.dp)
                            )
                            .padding(7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = app.iconRes),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onBackground),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                ShortcutPillButton(
                    label = stringResource(id = R.string.action_close),
                    selected = false,
                    onClick = onDismiss
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)

            when (app) {
                LauncherApp.TEXT_MESSAGES -> {
                    topContacts.forEach { contact ->
                        key(contact.id) {
                            ShortcutActionRow(
                                title = stringResource(id = R.string.shortcut_text_contact, contact.name),
                                subtitle = contact.phoneNumber,
                                onClick = { onMessageContact(contact) }
                            )
                        }
                    }
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_new_message),
                        onClick = onNewMessage
                    )
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_manage_favorites),
                        onClick = { onOpenSpeedDial(SpeedDialMode.MESSAGES) }
                    )
                }

                LauncherApp.PHONE -> {
                    topContacts.forEach { contact ->
                        key(contact.id) {
                            ShortcutActionRow(
                                title = stringResource(id = R.string.shortcut_call_contact, contact.name),
                                subtitle = contact.phoneNumber,
                                onClick = { onCallContact(contact) }
                            )
                        }
                    }
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_open_keypad),
                        onClick = onOpenKeypad
                    )
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_manage_favorites),
                        onClick = { onOpenSpeedDial(SpeedDialMode.PHONE) }
                    )
                }

                LauncherApp.CONTACTS -> {
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_open_app, defaultLabel),
                        onClick = onOpenApp
                    )
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_new_contact),
                        onClick = onNewContact
                    )
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_manage_favorites),
                        onClick = { onOpenSpeedDial(SpeedDialMode.PHONE) }
                    )
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_open_system_contacts),
                        onClick = onOpenSystemContacts
                    )
                }

                LauncherApp.MAPS -> {
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_maps_search),
                        onClick = { onMapsSearch("") }
                    )
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_maps_transit),
                        onClick = { onMapsSearch("transit") }
                    )
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_maps_food),
                        onClick = { onMapsSearch("restaurants") }
                    )
                }

                LauncherApp.CALCULATOR -> {
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_open_app, defaultLabel),
                        onClick = onOpenApp
                    )
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_open_system_calculator),
                        onClick = onOpenSystemCalculator
                    )
                }

                LauncherApp.CAMERA -> {
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_take_photo),
                        onClick = onOpenApp
                    )
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_record_video),
                        onClick = onRecordVideo
                    )
                    if (flashlightAvailable) {
                        ShortcutActionRow(
                            title = stringResource(
                                id = if (flashlightOn) R.string.flashlight_on else R.string.flashlight_off
                            ),
                            onClick = onToggleFlashlight
                        )
                    }
                }

                LauncherApp.PHOTOS -> {
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_open_app, defaultLabel),
                        onClick = onOpenApp
                    )
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_take_photo),
                        onClick = onTakePhoto
                    )
                }

                LauncherApp.CALENDAR -> {
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_calendar_today),
                        onClick = onOpenCalendarToday
                    )
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_new_event),
                        onClick = onNewCalendarEvent
                    )
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_open_system_calendar),
                        onClick = onOpenSystemCalendar
                    )
                }

                LauncherApp.WEATHER -> {
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_open_app, defaultLabel),
                        onClick = onOpenApp
                    )
                    if (settings.showWeatherWidget) {
                        ShortcutActionRow(
                            title = stringResource(id = R.string.shortcut_refresh_weather),
                            onClick = onRefreshWeather
                        )
                    }
                    ShortcutActionRow(
                        title = stringResource(
                            id = if (settings.tempUnit == TempUnit.CELSIUS) {
                                R.string.shortcut_switch_fahrenheit
                            } else {
                                R.string.shortcut_switch_celsius
                            }
                        ),
                        onClick = onToggleTempUnit
                    )
                    ShortcutActionRow(
                        title = stringResource(id = R.string.shortcut_open_system_weather),
                        onClick = onOpenSystemWeather
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (canMoveToTop) {
                    ShortcutPillButton(
                        label = stringResource(id = R.string.shortcut_move_to_top),
                        selected = false,
                        onClick = onMoveToTop,
                        modifier = Modifier.weight(1f)
                    )
                }
                ShortcutPillButton(
                    label = stringResource(id = R.string.shortcut_rename),
                    selected = showRenameForm,
                    onClick = { showRenameForm = !showRenameForm },
                    modifier = Modifier.weight(1f)
                )
                if (canHide) {
                    ShortcutPillButton(
                        label = stringResource(id = R.string.shortcut_hide_from_home),
                        selected = false,
                        onClick = onHideApp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (showRenameForm) {
                Spacer(modifier = Modifier.height(12.dp))
                val saveRename = {
                    onRenameApp(renameDraft)
                    showRenameForm = false
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (customLabel != null || renameDraft.isNotBlank()) {
                            ShortcutPillButton(
                                label = stringResource(id = R.string.action_clear),
                                selected = false,
                                onClick = {
                                    renameDraft = ""
                                    onRenameApp("")
                                    showRenameForm = false
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        ShortcutPillButton(
                            label = stringResource(id = R.string.action_done),
                            selected = true,
                            onClick = saveRename,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortcutActionRow(
    title: String,
    onClick: () -> Unit,
    subtitle: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Text(
            text = "→",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
}

@Composable
private fun ShortcutPillButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .border(1.dp, MaterialTheme.colorScheme.onBackground, RoundedCornerShape(0.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.onBackground else Color.Transparent
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (selected) {
                MaterialTheme.colorScheme.background
            } else {
                MaterialTheme.colorScheme.onBackground
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
