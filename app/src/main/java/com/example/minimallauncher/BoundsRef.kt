package com.example.minimallauncher

import androidx.compose.ui.geometry.Rect

/**
 * Non-observable bounds holder so [androidx.compose.ui.layout.onGloballyPositioned]
 * updates never trigger Compose recompositions during scrolling or animations.
 */
internal class BoundsRef(var value: Rect? = null)
