package com.example.minimallauncher

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun MainContactsWidget(
    contacts: List<SpeedDialContact>,
    maxDisplayed: Int,
    reducedMotion: Boolean,
    entranceProgressProvider: () -> Float,
    onCallContact: (SpeedDialContact) -> Unit,
    onMessageContact: (SpeedDialContact) -> Unit,
    onManageContacts: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 6.dp.toPx() }
    val displayedContacts = remember(contacts, maxDisplayed) { contacts.take(maxDisplayed) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = entranceProgressProvider()
                alpha = 0.88f + 0.12f * p
                translationY = (1f - p) * slideOffsetPx
            }
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(0.dp)
            )
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(id = R.string.contacts_widget_title),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val headerActionLabel = when {
                contacts.isEmpty() -> stringResource(id = R.string.contacts_widget_add)
                contacts.size > maxDisplayed -> stringResource(id = R.string.contacts_widget_all, contacts.size)
                else -> stringResource(id = R.string.action_edit)
            }
            Text(
                text = headerActionLabel,
                style = MaterialTheme.typography.bodySmall,
                textDecoration = TextDecoration.Underline,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = onManageContacts)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        if (displayedContacts.isEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onManageContacts)
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(id = R.string.contacts_widget_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Spacer(modifier = Modifier.height(6.dp))
            displayedContacts.forEachIndexed { index, contact ->
                key(contact.id) {
                    if (index > 0) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outline
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = contact.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        ContactWidgetActionButton(
                            contact = contact,
                            iconRes = R.drawable.ic_boring_phone,
                            contentDescription = stringResource(id = R.string.content_desc_call, contact.name),
                            reducedMotion = reducedMotion,
                            onAction = onCallContact
                        )

                        ContactWidgetActionButton(
                            contact = contact,
                            iconRes = R.drawable.ic_boring_messages,
                            contentDescription = stringResource(id = R.string.content_desc_message, contact.name),
                            reducedMotion = reducedMotion,
                            onAction = onMessageContact
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactWidgetActionButton(
    contact: SpeedDialContact,
    iconRes: Int,
    contentDescription: String,
    reducedMotion: Boolean,
    onAction: (SpeedDialContact) -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressState = animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = if (reducedMotion) {
            tween(durationMillis = 0)
        } else {
            tween(durationMillis = 100, easing = FastOutSlowInEasing)
        },
        label = "contactActionPress"
    )

    val bgColor = MaterialTheme.colorScheme.background
    val fgColor = MaterialTheme.colorScheme.onBackground

    Box(
        modifier = modifier
            .size(40.dp)
            .graphicsLayer {
                val s = 1f - 0.10f * pressState.value
                scaleX = s
                scaleY = s
            }
            .drawBehind {
                drawRect(color = lerp(bgColor, fgColor, pressState.value))
            }
            .border(
                width = 1.dp,
                color = fgColor,
                shape = RoundedCornerShape(0.dp)
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = { onAction(contact) }
            )
            .padding(9.dp),
        contentAlignment = Alignment.Center
    ) {
        ContactActionIcon(
            iconRes = iconRes,
            contentDescription = contentDescription,
            fgColor = fgColor,
            bgColor = bgColor,
            pressState = pressState
        )
    }
}

@Composable
private fun ContactActionIcon(
    iconRes: Int,
    contentDescription: String,
    fgColor: androidx.compose.ui.graphics.Color,
    bgColor: androidx.compose.ui.graphics.Color,
    pressState: State<Float>
) {
    Image(
        painter = painterResource(id = iconRes),
        contentDescription = contentDescription,
        colorFilter = ColorFilter.tint(lerp(fgColor, bgColor, pressState.value)),
        modifier = Modifier.fillMaxSize()
    )
}
