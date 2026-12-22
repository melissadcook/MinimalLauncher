package com.example.minimallauncher

import android.Manifest
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun MinimalWeatherScreen(
    tempUnit: TempUnit,
    use24Hour: Boolean,
    hapticFeedback: Boolean,
    reducedMotion: Boolean,
    onToggleTempUnit: () -> Unit,
    onSnapshotUpdated: (WeatherSnapshot) -> Unit,
    onOpenExternalWeather: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val triggerHaptic: (Int) -> Unit = remember(view, hapticFeedback) {
        { constant ->
            if (hapticFeedback) {
                runCatching { view.performHapticFeedback(constant) }
            }
        }
    }

    var savedCities by remember { mutableStateOf<List<WeatherLocation>>(emptyList()) }
    var activeLocation by remember { mutableStateOf<WeatherLocation>(WeatherLocation.CURRENT_LOCATION) }
    var locationsLoaded by remember { mutableStateOf(false) }
    var hasLocationPermission by remember {
        mutableStateOf(WeatherRepository.hasLocationPermission(context))
    }
    var showLocationPicker by rememberSaveable { mutableStateOf(false) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var forceNextRefresh by remember { mutableStateOf(false) }

    var detailState by remember {
        mutableStateOf<WeatherDetailUiState>(WeatherDetailUiState.Loading)
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var onlineSearchResults by remember { mutableStateOf<List<WeatherLocation>>(emptyList()) }
    var isSearchingOnline by remember { mutableStateOf(false) }

    // Load persisted saved cities and active location off the main thread.
    LaunchedEffect(Unit) {
        val (loadedSaved, loadedActive) = withContext(Dispatchers.IO) {
            val cities = WeatherLocationsRepository.loadSavedCities(context)
            cities to WeatherLocationsRepository.loadActiveLocation(context, cities)
        }
        savedCities = loadedSaved
        activeLocation = loadedActive
        locationsLoaded = true
    }

    // Re-check location permission when returning from Android Settings.
    DisposableEffect(context, lifecycleOwner) {
        var hasCompletedInitialResume = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (hasCompletedInitialResume) {
                    val nowHasLocation = WeatherRepository.hasLocationPermission(context)
                    if (nowHasLocation && !hasLocationPermission) {
                        hasLocationPermission = true
                        if (activeLocation.isCurrentLocation) {
                            forceNextRefresh = true
                            refreshNonce += 1
                        }
                    } else {
                        hasLocationPermission = nowHasLocation
                    }
                } else {
                    hasCompletedInitialResume = true
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        WeatherRepository.markLocationPermissionPrompted(context)
        hasLocationPermission = WeatherRepository.hasLocationPermission(context)
        if (hasLocationPermission) {
            activeLocation = WeatherLocation.CURRENT_LOCATION
            WeatherLocationsRepository.saveActiveLocation(context, WeatherLocation.CURRENT_LOCATION)
            forceNextRefresh = true
            refreshNonce += 1
        }
    }

    // Automatically request location once on first Weather open so the app and home widget
    // immediately detect the phone's real city instead of relying on the timezone fallback.
    LaunchedEffect(activeLocation.isCurrentLocation, hasLocationPermission) {
        if (activeLocation.isCurrentLocation &&
            !hasLocationPermission &&
            !WeatherRepository.hasPromptedLocationPermission(context)
        ) {
            WeatherRepository.markLocationPermissionPrompted(context)
            runCatching {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.ACCESS_FINE_LOCATION
                    )
                )
            }
        }
    }

    // Load cached data immediately on location switch, then fetch fresh ECCC data if stale or forced.
    LaunchedEffect(locationsLoaded, activeLocation.cacheKey, refreshNonce) {
        if (!locationsLoaded) return@LaunchedEffect
        val location = activeLocation
        val force = forceNextRefresh
        forceNextRefresh = false

        val cached = withContext(Dispatchers.IO) {
            WeatherRepository.loadCachedDetail(context, location)
        }
        val needsGpsUpgrade = location.isCurrentLocation &&
            hasLocationPermission &&
            cached != null &&
            !cached.usedDeviceGps
        val needsEnrichment = cached != null &&
            cached.sourceName == "Environment Canada" &&
            (cached.aqhi == null || (cached.alerts.isNotEmpty() && cached.alerts.all { it.detailText.isNullOrBlank() }))

        if (cached != null) {
            detailState = WeatherDetailUiState.Ready(
                report = cached,
                isRefreshing = force || needsGpsUpgrade || WeatherRepository.isStale(cached.snapshot) || needsEnrichment,
                isOfflineFallback = false
            )
            onSnapshotUpdated(cached.snapshot)
        } else {
            detailState = WeatherDetailUiState.Loading
        }

        if (!force && !needsGpsUpgrade && cached != null && !WeatherRepository.isStale(cached.snapshot) && !needsEnrichment) {
            return@LaunchedEffect
        }

        val fresh = WeatherRepository.fetchWeatherDetail(
            context = context,
            location = location,
            includeSecondaryFeeds = true
        )
        if (fresh != null) {
            detailState = WeatherDetailUiState.Ready(
                report = fresh,
                isRefreshing = false,
                isOfflineFallback = false
            )
            onSnapshotUpdated(fresh.snapshot)
        } else if (cached != null) {
            detailState = WeatherDetailUiState.Ready(
                report = cached,
                isRefreshing = false,
                isOfflineFallback = true
            )
        } else {
            detailState = WeatherDetailUiState.Unavailable
        }
    }

    // Debounced live Environment Canada community search (covers all 844 forecast locations).
    LaunchedEffect(searchQuery, showLocationPicker) {
        if (!showLocationPicker) return@LaunchedEffect
        val trimmed = searchQuery.trim()
        if (trimmed.length < 2) {
            onlineSearchResults = emptyList()
            isSearchingOnline = false
            return@LaunchedEffect
        }
        delay(320L)
        isSearchingOnline = true
        try {
            onlineSearchResults = WeatherRepository.searchCanadianCitiesOnline(trimmed)
        } finally {
            isSearchingOnline = false
        }
    }

    val isScreenActive = LocalScreenActive.current
    BackHandler(enabled = isScreenActive) {
        triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
        if (showLocationPicker) {
            showLocationPicker = false
            searchQuery = ""
        } else {
            onClose()
        }
    }

    val offlineMatches = remember(searchQuery) {
        CanadianCitiesCatalog.searchOffline(searchQuery)
    }
    val combinedSearchResults = remember(offlineMatches, onlineSearchResults) {
        if (onlineSearchResults.isEmpty()) {
            offlineMatches
        } else {
            val seenIds = HashSet<String>()
            buildList {
                offlineMatches.forEach { city ->
                    val key = city.id?.lowercase(Locale.US) ?: city.name.lowercase(Locale.US)
                    if (seenIds.add(key)) add(city)
                }
                onlineSearchResults.forEach { city ->
                    val key = city.id?.lowercase(Locale.US) ?: city.name.lowercase(Locale.US)
                    if (seenIds.add(key)) add(city)
                }
            }
        }
    }

    MinimalWeatherContent(
        detailState = detailState,
        activeLocation = activeLocation,
        savedCities = savedCities,
        searchResults = combinedSearchResults,
        searchQuery = searchQuery,
        isSearchingOnline = isSearchingOnline,
        showLocationPicker = showLocationPicker,
        hasLocationPermission = hasLocationPermission,
        tempUnit = tempUnit,
        use24Hour = use24Hour,
        hapticFeedback = hapticFeedback,
        reducedMotion = reducedMotion,
        onToggleTempUnit = {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            onToggleTempUnit()
        },
        onRefresh = {
            val alreadyRefreshing = detailState is WeatherDetailUiState.Loading ||
                (detailState as? WeatherDetailUiState.Ready)?.isRefreshing == true
            if (!alreadyRefreshing) {
                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                forceNextRefresh = true
                refreshNonce += 1
            }
        },
        onOpenLocationPicker = {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            showLocationPicker = true
        },
        onCloseLocationPicker = {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            showLocationPicker = false
            searchQuery = ""
        },
        onSearchQueryChange = { searchQuery = it },
        onSelectLocation = { location ->
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            if (!location.isCurrentLocation) {
                val updated = WeatherLocationsRepository.addCity(savedCities, location)
                savedCities = updated
                WeatherLocationsRepository.saveCities(context, updated)
            }
            activeLocation = location
            WeatherLocationsRepository.saveActiveLocation(context, location)
            showLocationPicker = false
            searchQuery = ""
            forceNextRefresh = true
            refreshNonce += 1
        },
        onRemoveSavedCity = { city ->
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            val updated = WeatherLocationsRepository.removeCity(savedCities, city)
            savedCities = updated
            WeatherLocationsRepository.saveCities(context, updated)
            if (WeatherLocationsRepository.isSameLocation(activeLocation, city)) {
                activeLocation = WeatherLocation.CURRENT_LOCATION
                WeatherLocationsRepository.saveActiveLocation(context, WeatherLocation.CURRENT_LOCATION)
                forceNextRefresh = true
                refreshNonce += 1
            }
        },
        onRequestLocationPermission = {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            runCatching {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.ACCESS_FINE_LOCATION
                    )
                )
            }
        },
        onOpenExternalWeather = {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            onOpenExternalWeather()
        },
        onClose = {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            onClose()
        },
        modifier = modifier
    )
}

@Composable
fun MinimalWeatherContent(
    detailState: WeatherDetailUiState,
    activeLocation: WeatherLocation,
    savedCities: List<WeatherLocation>,
    searchResults: List<WeatherLocation>,
    searchQuery: String,
    isSearchingOnline: Boolean,
    showLocationPicker: Boolean,
    hasLocationPermission: Boolean,
    tempUnit: TempUnit,
    use24Hour: Boolean,
    hapticFeedback: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    onToggleTempUnit: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onOpenLocationPicker: () -> Unit = {},
    onCloseLocationPicker: () -> Unit = {},
    onSearchQueryChange: (String) -> Unit = {},
    onSelectLocation: (WeatherLocation) -> Unit = {},
    onRemoveSavedCity: (WeatherLocation) -> Unit = {},
    onRequestLocationPermission: () -> Unit = {},
    onOpenExternalWeather: () -> Unit = {},
    onClose: () -> Unit = {}
) {
    val bgColor = MaterialTheme.colorScheme.background
    val fgColor = MaterialTheme.colorScheme.onBackground
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineColor = MaterialTheme.colorScheme.outline

    val formatTemp: (Int) -> String = remember(tempUnit) {
        { celsius ->
            when (tempUnit) {
                TempUnit.CELSIUS -> "${celsius}°"
                TempUnit.FAHRENHEIT -> "${((celsius * 9.0 / 5.0) + 32.0).roundToInt()}°"
            }
        }
    }

    val isRefreshing = detailState is WeatherDetailUiState.Loading ||
        (detailState as? WeatherDetailUiState.Ready)?.isRefreshing == true

    val headerTitle = when {
        showLocationPicker -> stringResource(id = R.string.weather_locations_title)
        detailState is WeatherDetailUiState.Ready && detailState.report.snapshot.locationName.isNotBlank() ->
            detailState.report.snapshot.locationName
        !activeLocation.isCurrentLocation -> activeLocation.name
        else -> stringResource(id = R.string.app_weather)
    }

    val headerSubtitle = when {
        showLocationPicker -> null
        activeLocation.isCurrentLocation -> {
            val ready = (detailState as? WeatherDetailUiState.Ready)?.report
            val prov = ready?.provinceCode
            val usingGps = hasLocationPermission && (ready?.usedDeviceGps != false)
            when {
                usingGps && !prov.isNullOrBlank() ->
                    stringResource(id = R.string.weather_gps_location_province, prov)
                usingGps ->
                    stringResource(id = R.string.weather_gps_location)
                !prov.isNullOrBlank() ->
                    stringResource(id = R.string.weather_current_location_province, prov)
                else ->
                    stringResource(id = R.string.weather_current_location)
            }
        }
        else -> activeLocation.province.takeIf { it.isNotBlank() }
    }

    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(bgColor)
                // Block stray touches/swipes on margins from leaking to Home underneath.
                .pointerInput(Unit) {}
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            WeatherTopBar(
                title = headerTitle,
                subtitle = headerSubtitle,
                isPickerOpen = showLocationPicker,
                isRefreshing = isRefreshing,
                tempUnit = tempUnit,
                reducedMotion = reducedMotion,
                onBack = if (showLocationPicker) onCloseLocationPicker else onClose,
                onTitleClick = if (showLocationPicker) null else onOpenLocationPicker,
                onToggleTempUnit = onToggleTempUnit,
                onRefresh = onRefresh
            )

            HorizontalDivider(thickness = 1.dp, color = outlineColor)

            AnimatedContent(
                targetState = showLocationPicker,
                transitionSpec = {
                    MotionTokens.sheetRise(
                        entering = targetState,
                        reducedMotion = reducedMotion
                    )
                },
                label = "WeatherPickerTransition",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { pickerOpen ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .blockInputWhenInactive(pickerOpen == showLocationPicker)
                ) {
                    if (pickerOpen) {
                        WeatherLocationPickerView(
                            activeLocation = activeLocation,
                            savedCities = savedCities,
                            searchResults = searchResults,
                            searchQuery = searchQuery,
                            isSearchingOnline = isSearchingOnline,
                            hasLocationPermission = hasLocationPermission,
                            onSearchQueryChange = onSearchQueryChange,
                            onSelectLocation = onSelectLocation,
                            onRemoveSavedCity = onRemoveSavedCity,
                            onRequestLocationPermission = onRequestLocationPermission,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        when (detailState) {
                            WeatherDetailUiState.Loading -> {
                                WeatherLoadingPlaceholder(
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            WeatherDetailUiState.Unavailable -> {
                                WeatherUnavailableView(
                                    onRetry = onRefresh,
                                    onChooseCity = onOpenLocationPicker,
                                    onOpenExternal = onOpenExternalWeather,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            is WeatherDetailUiState.Ready -> {
                                WeatherReportBody(
                                    report = detailState.report,
                                    isOfflineFallback = detailState.isOfflineFallback,
                                    showEnableGpsBanner = activeLocation.isCurrentLocation && !hasLocationPermission,
                                    tempUnit = tempUnit,
                                    use24Hour = use24Hour,
                                    hapticFeedback = hapticFeedback,
                                    reducedMotion = reducedMotion,
                                    formatTemp = formatTemp,
                                    onRequestLocationPermission = onRequestLocationPermission,
                                    onOpenLocationPicker = onOpenLocationPicker,
                                    onOpenExternalWeather = onOpenExternalWeather,
                                    fgColor = fgColor,
                                    bgColor = bgColor,
                                    mutedColor = mutedColor,
                                    outlineColor = outlineColor,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeatherTopBar(
    title: String,
    subtitle: String?,
    isPickerOpen: Boolean,
    isRefreshing: Boolean,
    tempUnit: TempUnit,
    reducedMotion: Boolean,
    onBack: () -> Unit,
    onTitleClick: (() -> Unit)?,
    onToggleTempUnit: () -> Unit,
    onRefresh: () -> Unit
) {
    val fgColor = MaterialTheme.colorScheme.onBackground
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val backDesc = stringResource(
        id = if (isPickerOpen) R.string.contacts_back else R.string.calc_back
    )

    val refreshRotation = if (isRefreshing && !reducedMotion) {
        val infinite = rememberInfiniteTransition(label = "weatherScreenRefreshSpin")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 820, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "refreshSpin"
        ).value
    } else {
        0f
    }
    val backInteraction = remember { MutableInteractionSource() }
    val unitInteraction = remember { MutableInteractionSource() }
    val refreshInteraction = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .tactilePressScale(backInteraction, reducedMotion)
                .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                .clickable(
                    interactionSource = backInteraction,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = onBack
                )
                .semantics { contentDescription = backDesc },
            contentAlignment = Alignment.Center
        ) {
            WeatherBackArrowIcon(color = fgColor, modifier = Modifier.size(20.dp))
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .then(
                    if (onTitleClick != null) {
                        Modifier
                            .clickable(role = Role.Button, onClick = onTitleClick)
                            .padding(vertical = 2.dp)
                    } else {
                        Modifier
                    }
                )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = fgColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (onTitleClick != null) {
                    WeatherChevronIcon(
                        expanded = false,
                        color = mutedColor,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = mutedColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (!isPickerOpen) {
            val unitLabel = if (tempUnit == TempUnit.CELSIUS) "°C" else "°F"
            val unitDesc = stringResource(
                id = if (tempUnit == TempUnit.CELSIUS) {
                    R.string.shortcut_switch_fahrenheit
                } else {
                    R.string.shortcut_switch_celsius
                }
            )
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .tactilePressScale(unitInteraction, reducedMotion)
                    .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                    .clickable(
                        interactionSource = unitInteraction,
                        indication = LocalIndication.current,
                        role = Role.Button,
                        onClick = onToggleTempUnit
                    )
                    .semantics { contentDescription = unitDesc },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = unitLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = fgColor,
                    maxLines = 1
                )
            }

            val refreshDesc = stringResource(id = R.string.weather_refresh_desc)
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .tactilePressScale(refreshInteraction, reducedMotion)
                    .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                    .clickable(
                        interactionSource = refreshInteraction,
                        indication = LocalIndication.current,
                        role = Role.Button,
                        onClick = onRefresh
                    )
                    .semantics { contentDescription = refreshDesc },
                contentAlignment = Alignment.Center
            ) {
                WeatherRefreshIcon(
                    color = fgColor,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = refreshRotation }
                )
            }
        }
    }
}

@Composable
private fun WeatherReportBody(
    report: WeatherDetailReport,
    isOfflineFallback: Boolean,
    showEnableGpsBanner: Boolean,
    tempUnit: TempUnit,
    use24Hour: Boolean,
    hapticFeedback: Boolean,
    reducedMotion: Boolean,
    formatTemp: (Int) -> String,
    onRequestLocationPermission: () -> Unit,
    onOpenLocationPicker: () -> Unit,
    onOpenExternalWeather: () -> Unit,
    fgColor: Color,
    bgColor: Color,
    mutedColor: Color,
    outlineColor: Color,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val triggerTapHaptic: () -> Unit = remember(view, hapticFeedback) {
        {
            if (hapticFeedback) {
                runCatching { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
            }
        }
    }
    var expandedAlertIndices by remember(report.stationId, report.snapshot.fetchedAtMillis) {
        mutableStateOf(emptySet<Int>())
    }
    var expandedPeriodIndices by remember(report.stationId, report.snapshot.fetchedAtMillis) {
        mutableStateOf(emptySet<Int>())
    }

    val detailTiles = remember(report, tempUnit, use24Hour) {
        buildConditionDetailTiles(report, tempUnit, use24Hour)
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        if (showEnableGpsBanner) {
            item(key = "gps_banner") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                        .clickable(role = Role.Button, onClick = onRequestLocationPermission)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(id = R.string.weather_enable_gps_prompt),
                        style = MaterialTheme.typography.bodySmall,
                        color = mutedColor,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(id = R.string.weather_allow_gps),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = fgColor
                    )
                }
            }
        }

        // 1. Official Environment Canada Weather Warnings & Alerts
        if (report.alerts.isNotEmpty()) {
            item(key = "alerts") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    report.alerts.forEachIndexed { index, alert ->
                        val isExpanded = index in expandedAlertIndices
                        WeatherAlertCard(
                            alert = alert,
                            expanded = isExpanded,
                            use24Hour = use24Hour,
                            reducedMotion = reducedMotion,
                            fgColor = fgColor,
                            bgColor = bgColor,
                            mutedColor = mutedColor,
                            onToggle = {
                                triggerTapHaptic()
                                expandedAlertIndices = if (isExpanded) {
                                    expandedAlertIndices - index
                                } else {
                                    expandedAlertIndices + index
                                }
                            }
                        )
                    }
                }
            }
        }

        // 2. Hero Current Conditions
        item(key = "hero") {
            WeatherHeroSection(
                report = report,
                isOfflineFallback = isOfflineFallback,
                formatTemp = formatTemp,
                fgColor = fgColor,
                mutedColor = mutedColor,
                outlineColor = outlineColor
            )
        }

        // 3. 24-Hour Horizontal Strip
        if (report.hourly.isNotEmpty()) {
            item(key = "hourly") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    WeatherSectionHeader(
                        title = stringResource(id = R.string.weather_section_hourly),
                        fgColor = fgColor,
                        outlineColor = outlineColor
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(
                            items = report.hourly,
                            key = { idx, item -> "${idx}_${item.timestampIso}" }
                        ) { idx, hour ->
                            WeatherHourlyTile(
                                item = hour,
                                isFirst = idx == 0,
                                use24Hour = use24Hour,
                                formatTemp = formatTemp,
                                fgColor = fgColor,
                                mutedColor = mutedColor,
                                outlineColor = outlineColor
                            )
                        }
                    }
                }
            }
        }

        // 4. 7-Day / Extended Meteorologist Forecast
        if (report.periods.isNotEmpty()) {
            item(key = "forecast_header") {
                WeatherSectionHeader(
                    title = stringResource(id = R.string.weather_section_forecast),
                    fgColor = fgColor,
                    outlineColor = outlineColor
                )
            }
            itemsIndexed(
                items = report.periods,
                key = { idx, period -> "${idx}_${period.name}" }
            ) { idx, period ->
                val isExpanded = idx in expandedPeriodIndices
                WeatherForecastPeriodRow(
                    period = period,
                    expanded = isExpanded,
                    reducedMotion = reducedMotion,
                    formatTemp = formatTemp,
                    fgColor = fgColor,
                    mutedColor = mutedColor,
                    outlineColor = outlineColor,
                    onToggle = {
                        triggerTapHaptic()
                        expandedPeriodIndices = if (isExpanded) {
                            expandedPeriodIndices - idx
                        } else {
                            expandedPeriodIndices + idx
                        }
                    }
                )
            }
        }

        // 5. Current Conditions Details Grid
        if (detailTiles.isNotEmpty()) {
            item(key = "details") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    WeatherSectionHeader(
                        title = stringResource(id = R.string.weather_section_conditions),
                        fgColor = fgColor,
                        outlineColor = outlineColor
                    )
                    WeatherDetailsGrid(
                        tiles = detailTiles,
                        fgColor = fgColor,
                        mutedColor = mutedColor,
                        outlineColor = outlineColor
                    )
                }
            }
        }

        // 6. Footer & Source Attribution
        item(key = "footer") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HorizontalDivider(thickness = 1.dp, color = outlineColor)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val sourceLine = buildString {
                        append(report.sourceName)
                        if (!report.stationId.isNullOrBlank()) {
                            append(" · ")
                            append(report.stationId.uppercase(Locale.US))
                        }
                    }
                    Text(
                        text = sourceLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = mutedColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                            .clickable(role = Role.Button, onClick = onOpenLocationPicker)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(id = R.string.weather_switch_city),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            color = fgColor
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 42.dp)
                        .border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                        .clickable(role = Role.Button, onClick = onOpenExternalWeather)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(id = R.string.weather_open_external),
                        style = MaterialTheme.typography.bodySmall,
                        color = mutedColor
                    )
                }
            }
        }
    }
}

@Composable
private fun WeatherAlertCard(
    alert: WeatherAlert,
    expanded: Boolean,
    use24Hour: Boolean,
    reducedMotion: Boolean,
    fgColor: Color,
    bgColor: Color,
    mutedColor: Color,
    onToggle: () -> Unit
) {
    val expiryFormatted = remember(alert.expiresAtIso, use24Hour) {
        EnvironmentCanadaWeatherParser.formatIsoClockTime(alert.expiresAtIso, use24Hour)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, fgColor, RoundedCornerShape(0.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(fgColor)
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            WeatherAlertTriangleIcon(
                color = bgColor,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = alert.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = bgColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (expiryFormatted != null) {
                    Text(
                        text = stringResource(id = R.string.weather_alert_until, expiryFormatted),
                        style = MaterialTheme.typography.bodySmall,
                        color = bgColor.copy(alpha = 0.82f),
                        maxLines = 1
                    )
                }
            }
            WeatherChevronIcon(
                expanded = expanded,
                color = bgColor,
                modifier = Modifier.size(12.dp)
            )
        }

        val hasBody = !alert.detailText.isNullOrBlank() ||
            !alert.impact.isNullOrBlank() ||
            !alert.confidence.isNullOrBlank()

        if (reducedMotion) {
            if (expanded) {
                WeatherAlertExpandedBody(
                    alert = alert,
                    hasBody = hasBody,
                    fgColor = fgColor,
                    mutedColor = mutedColor
                )
            }
        } else {
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(180)) + fadeIn(tween(150)),
                exit = shrinkVertically(tween(150)) + fadeOut(tween(120))
            ) {
                WeatherAlertExpandedBody(
                    alert = alert,
                    hasBody = hasBody,
                    fgColor = fgColor,
                    mutedColor = mutedColor
                )
            }
        }
    }
}

@Composable
private fun WeatherAlertExpandedBody(
    alert: WeatherAlert,
    hasBody: Boolean,
    fgColor: Color,
    mutedColor: Color
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!alert.impact.isNullOrBlank() || !alert.confidence.isNullOrBlank()) {
            val meta = listOfNotNull(
                alert.impact?.let { "Impact: $it" },
                alert.confidence?.let { "Confidence: $it" }
            ).joinToString("  ·  ")
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = fgColor
            )
        }
        Text(
            text = if (hasBody) {
                alert.detailText ?: alert.title
            } else {
                stringResource(id = R.string.weather_alert_no_details)
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (hasBody) fgColor else mutedColor
        )
    }
}

@Composable
private fun WeatherHeroSection(
    report: WeatherDetailReport,
    isOfflineFallback: Boolean,
    formatTemp: (Int) -> String,
    fgColor: Color,
    mutedColor: Color,
    outlineColor: Color
) {
    val baseDisplay = MaterialTheme.typography.displayLarge
    val heroTempStyle = remember(baseDisplay) {
        baseDisplay.copy(
            fontSize = 58.sp,
            lineHeight = 66.sp,
            fontWeight = FontWeight.Normal,
            fontFeatureSettings = "tnum"
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                nowMillis = System.currentTimeMillis()
                delay(60_000L)
            }
        }
    }

    val updatedText = remember(report.snapshot.fetchedAtMillis, isOfflineFallback, nowMillis) {
        val rel = EnvironmentCanadaWeatherParser.formatRelativeUpdateAge(
            report.snapshot.fetchedAtMillis,
            nowMillis
        )
        if (isOfflineFallback) "Offline · $rel" else "Updated $rel"
    }
    val reducedMotion = LocalReducedMotion.current
    val accentSweep = remember(report.stationId) {
        Animatable(if (reducedMotion) 1f else 0.15f)
    }
    LaunchedEffect(report.stationId, reducedMotion) {
        if (reducedMotion) {
            accentSweep.snapTo(1f)
        } else {
            accentSweep.snapTo(0.15f)
            accentSweep.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 360, easing = MotionTokens.EmphasizedDecel)
            )
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = formatTemp(report.snapshot.temperatureC),
                    transitionSpec = {
                        if (reducedMotion) {
                            (fadeIn(tween(0)) togetherWith fadeOut(tween(0)))
                                .using(SizeTransform(clip = false))
                        } else {
                            (
                                slideInVertically(
                                    animationSpec = tween(220, easing = MotionTokens.EmphasizedDecel),
                                    initialOffsetY = { h -> (h * 0.28f).toInt() }
                                ) + fadeIn(tween(150, easing = MotionTokens.EmphasizedDecel))
                                ).togetherWith(
                                slideOutVertically(
                                    animationSpec = tween(150, easing = MotionTokens.EmphasizedAccel),
                                    targetOffsetY = { h -> -(h * 0.24f).toInt() }
                                ) + fadeOut(tween(110, easing = MotionTokens.EmphasizedAccel))
                            ).using(SizeTransform(clip = false))
                        }
                    },
                    label = "WeatherHeroTempRoll"
                ) { tempText ->
                    Text(
                        text = tempText,
                        style = heroTempStyle,
                        color = fgColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = report.snapshot.condition,
                    style = MaterialTheme.typography.titleMedium,
                    color = fgColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(6.dp))

                val feelsLine = report.feelsLikeC?.let {
                    val label = report.feelsLikeLabel ?: "Feels like"
                    "$label ${formatTemp(it)}"
                }
                val hi = report.todayHighC
                val lo = report.todayLowC
                val rangeLine = when {
                    hi != null && lo != null -> "H\u00A0${formatTemp(hi)}  ·  L\u00A0${formatTemp(lo)}"
                    hi != null -> "H\u00A0${formatTemp(hi)}"
                    lo != null -> "L\u00A0${formatTemp(lo)}"
                    else -> null
                }
                if (feelsLine != null) {
                    Text(
                        text = feelsLine,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = mutedColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (rangeLine != null) {
                    if (feelsLine != null) Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = rangeLine,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = mutedColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .border(1.5.dp, fgColor, RoundedCornerShape(0.dp))
                        .padding(11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = report.snapshot.conditionType.iconRes),
                        contentDescription = report.snapshot.condition,
                        colorFilter = ColorFilter.tint(fgColor),
                        modifier = Modifier.fillMaxSize()
                    )
                }

                report.aqhi?.let { aqhi ->
                    Box(
                        modifier = Modifier
                            .widthIn(max = 152.dp)
                            .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "AQHI ${aqhi.displayNumber} · ${aqhi.riskLabel}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = fgColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = report.stationName ?: report.regionName ?: report.sourceName,
                style = MaterialTheme.typography.bodySmall,
                color = mutedColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = updatedText,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = mutedColor,
                maxLines = 1
            )
        }

        Box(
            modifier = Modifier
                .width(42.dp)
                .height(2.dp)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    scaleX = accentSweep.value
                }
                .background(fgColor)
        )
    }
}

@Composable
private fun WeatherSectionHeader(
    title: String,
    fgColor: Color,
    outlineColor: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title.uppercase(Locale.getDefault()),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            ),
            color = fgColor,
            maxLines = 1
        )
        HorizontalDivider(thickness = 1.dp, color = outlineColor)
    }
}

@Composable
private fun WeatherHourlyTile(
    item: HourlyForecastItem,
    isFirst: Boolean,
    use24Hour: Boolean,
    formatTemp: (Int) -> String,
    fgColor: Color,
    mutedColor: Color,
    outlineColor: Color
) {
    val timeLabel = remember(item.timestampIso, use24Hour) {
        EnvironmentCanadaWeatherParser.formatIsoHour(item.timestampIso, use24Hour)
    }

    Column(
        modifier = Modifier
            .widthIn(min = 78.dp)
            .border(
                width = if (isFirst) 1.5.dp else 1.dp,
                color = if (isFirst) fgColor else outlineColor,
                shape = RoundedCornerShape(0.dp)
            )
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = timeLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = if (isFirst) fgColor else mutedColor,
            maxLines = 1,
            softWrap = false
        )

        Image(
            painter = painterResource(id = item.conditionType.iconRes),
            contentDescription = item.condition,
            colorFilter = ColorFilter.tint(fgColor),
            modifier = Modifier.size(22.dp)
        )

        Text(
            text = formatTemp(item.temperatureC),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            ),
            color = fgColor,
            maxLines = 1
        )

        val pop = item.precipChancePercent
        Text(
            text = if (pop != null && pop > 0) "${pop}%" else "—",
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = if (pop != null && pop >= 40) fgColor else mutedColor,
            maxLines = 1
        )
    }
}

@Composable
private fun WeatherForecastPeriodRow(
    period: ForecastPeriod,
    expanded: Boolean,
    reducedMotion: Boolean,
    formatTemp: (Int) -> String,
    fgColor: Color,
    mutedColor: Color,
    outlineColor: Color,
    onToggle: () -> Unit
) {
    val tempLabel = remember(period, formatTemp) {
        when {
            period.temperatureC != null && period.lowTemperatureC != null ->
                "${formatTemp(period.temperatureC)} / ${formatTemp(period.lowTemperatureC)}"
            period.temperatureC != null ->
                "${if (period.isHigh) "H" else "L"} ${formatTemp(period.temperatureC)}"
            else -> "—"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onToggle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Image(
                painter = painterResource(id = period.conditionType.iconRes),
                contentDescription = null,
                colorFilter = ColorFilter.tint(fgColor),
                modifier = Modifier.size(22.dp)
            )

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = period.name,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = fgColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    val pop = period.precipChancePercent
                    if (pop != null && pop > 0) {
                        Text(
                            text = "${pop}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = mutedColor,
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = period.shortSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = mutedColor,
                    maxLines = if (expanded) 3 else 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = tempLabel,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = fgColor,
                maxLines = 1
            )

            WeatherChevronIcon(
                expanded = expanded,
                color = mutedColor,
                modifier = Modifier.size(11.dp)
            )
        }

        if (reducedMotion) {
            if (expanded) {
                WeatherPeriodExpandedSummary(period, fgColor, mutedColor)
            }
        } else {
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(170)) + fadeIn(tween(140)),
                exit = shrinkVertically(tween(140)) + fadeOut(tween(110))
            ) {
                WeatherPeriodExpandedSummary(period, fgColor, mutedColor)
            }
        }

        HorizontalDivider(thickness = 1.dp, color = outlineColor)
    }
}

@Composable
private fun WeatherPeriodExpandedSummary(
    period: ForecastPeriod,
    fgColor: Color,
    mutedColor: Color
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 32.dp, end = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = period.fullSummary,
            style = MaterialTheme.typography.bodySmall,
            color = fgColor
        )
        val extra = listOfNotNull(
            period.precipSummary?.takeIf { it.isNotBlank() },
            period.uvIndex?.let { "UV Index $it" }
        ).joinToString("  ·  ")
        if (extra.isNotEmpty() && !period.fullSummary.contains(extra, ignoreCase = true)) {
            Text(
                text = extra,
                style = MaterialTheme.typography.labelSmall,
                color = mutedColor
            )
        }
    }
}

private data class ConditionDetailTile(
    val label: String,
    val primary: String,
    val secondary: String? = null
)

private fun buildConditionDetailTiles(
    report: WeatherDetailReport,
    tempUnit: TempUnit,
    use24Hour: Boolean
): List<ConditionDetailTile> {
    fun fmtTemp(c: Int): String = when (tempUnit) {
        TempUnit.CELSIUS -> "${c}°C"
        TempUnit.FAHRENHEIT -> "${((c * 9.0 / 5.0) + 32.0).roundToInt()}°F"
    }

    return buildList {
        if (report.windSpeedKmh != null) {
            val dir = report.windDirection?.let { " $it" }.orEmpty()
            val gust = report.windGustKmh?.takeIf { it > report.windSpeedKmh }
                ?.let { "Gusts $it km/h" }
            add(
                ConditionDetailTile(
                    label = "WIND",
                    primary = "${report.windSpeedKmh} km/h$dir",
                    secondary = gust
                )
            )
        }

        if (report.humidityPercent != null) {
            val dew = report.dewpointC?.let { "Dew point ${fmtTemp(it.roundToInt())}" }
            add(
                ConditionDetailTile(
                    label = "HUMIDITY",
                    primary = "${report.humidityPercent}%",
                    secondary = dew
                )
            )
        }

        if (report.pressureKpa != null) {
            add(
                ConditionDetailTile(
                    label = "PRESSURE",
                    primary = String.format(Locale.US, "%.1f kPa", report.pressureKpa),
                    secondary = report.pressureTendency
                )
            )
        }

        val sunrise = EnvironmentCanadaWeatherParser.formatIsoClockTime(report.sunriseIso, use24Hour)
        val sunset = EnvironmentCanadaWeatherParser.formatIsoClockTime(report.sunsetIso, use24Hour)
        if (sunrise != null || sunset != null) {
            add(
                ConditionDetailTile(
                    label = "SUN",
                    primary = sunrise?.let { "Rise $it" } ?: "Set $sunset",
                    secondary = if (sunrise != null && sunset != null) "Set $sunset" else null
                )
            )
        }

        if (report.normalHighC != null || report.normalLowC != null) {
            val hi = report.normalHighC?.let { "High ${fmtTemp(it)}" }
            val lo = report.normalLowC?.let { "Low ${fmtTemp(it)}" }
            add(
                ConditionDetailTile(
                    label = "SEASONAL NORMAL",
                    primary = hi ?: lo.orEmpty(),
                    secondary = if (hi != null) lo else null
                )
            )
        }

        report.aqhi?.let { aqhi ->
            add(
                ConditionDetailTile(
                    label = "AIR QUALITY",
                    primary = "AQHI ${aqhi.displayNumber}",
                    secondary = "${aqhi.riskLabel} risk"
                )
            )
        }
    }
}

@Composable
private fun WeatherDetailsGrid(
    tiles: List<ConditionDetailTile>,
    fgColor: Color,
    mutedColor: Color,
    outlineColor: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { rowTiles ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowTiles.forEach { tile ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = tile.label,
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                            color = mutedColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = tile.primary,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = fgColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!tile.secondary.isNullOrBlank()) {
                            Text(
                                text = tile.secondary,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = mutedColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (rowTiles.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun WeatherLocationPickerView(
    activeLocation: WeatherLocation,
    savedCities: List<WeatherLocation>,
    searchResults: List<WeatherLocation>,
    searchQuery: String,
    isSearchingOnline: Boolean,
    hasLocationPermission: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onSelectLocation: (WeatherLocation) -> Unit,
    onRemoveSavedCity: (WeatherLocation) -> Unit,
    onRequestLocationPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fgColor = MaterialTheme.colorScheme.onBackground
    val bgColor = MaterialTheme.colorScheme.background
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineColor = MaterialTheme.colorScheme.outline

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        // Search input (decorationBox ensures TalkBack & Compose UI tests focus the field directly)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            WeatherSearchIcon(color = mutedColor, modifier = Modifier.size(16.dp))
            BasicTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = fgColor),
                cursorBrush = SolidColor(fgColor),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Search
                ),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = stringResource(id = R.string.weather_search_city_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = mutedColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }
                },
                modifier = Modifier.weight(1f)
            )
            if (searchQuery.isNotEmpty()) {
                val clearDesc = stringResource(id = R.string.contacts_clear_search)
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clickable(role = Role.Button) { onSearchQueryChange("") }
                        .semantics { contentDescription = clearDesc },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "×",
                        style = MaterialTheme.typography.titleMedium,
                        color = fgColor
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            if (searchQuery.isBlank()) {
                // Current Location row
                item(key = "current_location") {
                    val isSelected = activeLocation.isCurrentLocation
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(role = Role.Button) {
                                onSelectLocation(WeatherLocation.CURRENT_LOCATION)
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(id = R.string.weather_current_location),
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                ),
                                color = fgColor
                            )
                            Text(
                                text = stringResource(
                                    id = if (hasLocationPermission) {
                                        R.string.weather_gps_active
                                    } else {
                                        R.string.weather_timezone_fallback
                                    }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = mutedColor
                            )
                        }
                        if (!hasLocationPermission) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                                    .clickable(role = Role.Button, onClick = onRequestLocationPermission)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(id = R.string.weather_allow_gps),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = fgColor
                                )
                            }
                        } else if (isSelected) {
                            WeatherSelectedBadge(fgColor = fgColor, bgColor = bgColor)
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = outlineColor)
                }

                // Saved Cities section
                if (savedCities.isNotEmpty()) {
                    item(key = "saved_header") {
                        Spacer(modifier = Modifier.height(16.dp))
                        WeatherSectionHeader(
                            title = stringResource(id = R.string.weather_saved_cities),
                            fgColor = fgColor,
                            outlineColor = outlineColor
                        )
                    }
                    items(
                        items = savedCities,
                        key = { "saved_${it.cacheKey}" }
                    ) { city ->
                        val isSelected = WeatherLocationsRepository.isSameLocation(activeLocation, city)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable(role = Role.Button) { onSelectLocation(city) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = city.name,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    ),
                                    color = fgColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (city.province.isNotBlank()) {
                                    Text(
                                        text = city.province,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mutedColor
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (isSelected) {
                                    WeatherSelectedBadge(fgColor = fgColor, bgColor = bgColor)
                                }
                                val removeDesc = stringResource(id = R.string.weather_remove_city, city.name)
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                                        .clickable(role = Role.Button) { onRemoveSavedCity(city) }
                                        .semantics { contentDescription = removeDesc },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "×",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = mutedColor
                                    )
                                }
                            }
                        }
                        HorizontalDivider(thickness = 1.dp, color = outlineColor)
                    }
                }

                item(key = "catalog_header") {
                    Spacer(modifier = Modifier.height(16.dp))
                    WeatherSectionHeader(
                        title = stringResource(id = R.string.weather_canadian_cities),
                        fgColor = fgColor,
                        outlineColor = outlineColor
                    )
                }
            } else {
                item(key = "search_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(id = R.string.weather_search_results).uppercase(Locale.getDefault()),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            ),
                            color = fgColor
                        )
                        if (isSearchingOnline) {
                            Text(
                                text = stringResource(id = R.string.weather_searching_eccc),
                                style = MaterialTheme.typography.labelSmall,
                                color = mutedColor
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = outlineColor)
                }
            }

            if (searchResults.isEmpty() && !isSearchingOnline) {
                item(key = "empty_search") {
                    Text(
                        text = stringResource(id = R.string.weather_no_matching_cities),
                        style = MaterialTheme.typography.bodyMedium,
                        color = mutedColor,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            } else {
                items(
                    items = searchResults,
                    key = { "result_${it.cacheKey}" }
                ) { city ->
                    val isSelected = WeatherLocationsRepository.isSameLocation(activeLocation, city)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .clickable(role = Role.Button) { onSelectLocation(city) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = city.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = fgColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        if (city.province.isNotBlank()) {
                            Text(
                                text = city.province,
                                style = MaterialTheme.typography.bodySmall,
                                color = mutedColor
                            )
                        }
                        if (isSelected) {
                            Spacer(modifier = Modifier.width(10.dp))
                            WeatherSelectedBadge(fgColor = fgColor, bgColor = bgColor)
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = outlineColor)
                }
            }
        }
    }
}

@Composable
private fun WeatherSelectedBadge(fgColor: Color, bgColor: Color) {
    Box(
        modifier = Modifier
            .background(fgColor)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = "ACTIVE",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = bgColor
        )
    }
}

@Composable
private fun WeatherLoadingPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(id = R.string.weather_fetching_eccc),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = stringResource(id = R.string.weather_source_label),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun WeatherUnavailableView(
    onRetry: () -> Unit,
    onChooseCity: () -> Unit,
    onOpenExternal: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fgColor = MaterialTheme.colorScheme.onBackground
    val bgColor = MaterialTheme.colorScheme.background
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(id = R.string.weather_unavailable_title),
                style = MaterialTheme.typography.titleMedium,
                color = fgColor
            )
            Text(
                text = stringResource(id = R.string.weather_unavailable_body),
                style = MaterialTheme.typography.bodySmall,
                color = mutedColor
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .background(fgColor)
                        .clickable(role = Role.Button, onClick = onRetry)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(id = R.string.weather_retry),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                        color = bgColor,
                        textAlign = TextAlign.Center
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                        .clickable(role = Role.Button, onClick = onChooseCity)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(id = R.string.weather_switch_city),
                        style = MaterialTheme.typography.bodySmall,
                        color = fgColor,
                        textAlign = TextAlign.Center
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 42.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(0.dp))
                    .clickable(role = Role.Button, onClick = onOpenExternal)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(id = R.string.weather_open_external),
                    style = MaterialTheme.typography.bodySmall,
                    color = mutedColor
                )
            }
        }
    }
}

@Composable
private fun WeatherBackArrowIcon(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.drawWithCache {
            val strokeWidth = 1.75.dp.toPx()
            val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Square, join = StrokeJoin.Miter)
            val midY = size.height * 0.5f
            val leftX = size.width * 0.2f
            val rightX = size.width * 0.82f
            val head = Path().apply {
                moveTo(size.width * 0.45f, size.height * 0.24f)
                lineTo(leftX, midY)
                lineTo(size.width * 0.45f, size.height * 0.76f)
            }
            onDrawBehind {
                drawLine(color, Offset(leftX, midY), Offset(rightX, midY), strokeWidth = strokeWidth, cap = StrokeCap.Square)
                drawPath(head, color, style = stroke)
            }
        }
    )
}

@Composable
private fun WeatherRefreshIcon(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.drawWithCache {
            val strokeWidth = 1.75.dp.toPx()
            val inset = strokeWidth
            val arcSize = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2)
            val arcStroke = Stroke(width = strokeWidth, cap = StrokeCap.Square)
            val arrowStroke = Stroke(width = strokeWidth, cap = StrokeCap.Square, join = StrokeJoin.Miter)
            val tipX = size.width * 0.82f
            val tipY = size.height * 0.24f
            val arrow = Path().apply {
                moveTo(tipX - size.width * 0.22f, tipY)
                lineTo(tipX, tipY)
                lineTo(tipX, tipY + size.height * 0.22f)
            }
            onDrawBehind {
                drawArc(
                    color = color,
                    startAngle = -55f,
                    sweepAngle = 295f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = arcStroke
                )
                drawPath(arrow, color, style = arrowStroke)
            }
        }
    )
}

@Composable
private fun WeatherChevronIcon(expanded: Boolean, color: Color, modifier: Modifier = Modifier) {
    val reducedMotion = LocalReducedMotion.current
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (reducedMotion) {
            tween(0)
        } else {
            tween(durationMillis = MotionTokens.MICRO_MS, easing = MotionTokens.EmphasizedDecel)
        },
        label = "weatherChevronRotation"
    )
    Box(
        modifier = modifier
            .graphicsLayer { rotationZ = rotation }
            .drawWithCache {
                val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Square, join = StrokeJoin.Miter)
                val path = Path().apply {
                    moveTo(size.width * 0.16f, size.height * 0.32f)
                    lineTo(size.width * 0.5f, size.height * 0.68f)
                    lineTo(size.width * 0.84f, size.height * 0.32f)
                }
                onDrawBehind {
                    drawPath(path, color, style = stroke)
                }
            }
    )
}

@Composable
private fun WeatherAlertTriangleIcon(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.drawWithCache {
            val strokeWidth = 1.6.dp.toPx()
            val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Square, join = StrokeJoin.Miter)
            val tri = Path().apply {
                moveTo(size.width * 0.5f, size.height * 0.12f)
                lineTo(size.width * 0.9f, size.height * 0.86f)
                lineTo(size.width * 0.1f, size.height * 0.86f)
                close()
            }
            val dotTopLeft = Offset(size.width * 0.5f - strokeWidth * 0.6f, size.height * 0.70f)
            val dotSize = androidx.compose.ui.geometry.Size(strokeWidth * 1.2f, strokeWidth * 1.2f)
            onDrawBehind {
                drawPath(tri, color, style = stroke)
                drawLine(
                    color = color,
                    start = Offset(size.width * 0.5f, size.height * 0.38f),
                    end = Offset(size.width * 0.5f, size.height * 0.62f),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Square
                )
                drawRect(color = color, topLeft = dotTopLeft, size = dotSize)
            }
        }
    )
}

@Composable
private fun WeatherSearchIcon(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.drawWithCache {
            val strokeWidth = 1.6.dp.toPx()
            val stroke = Stroke(width = strokeWidth)
            val radius = size.minDimension * 0.32f
            val center = Offset(size.width * 0.42f, size.height * 0.42f)
            val handleStart = Offset(center.x + radius * 0.72f, center.y + radius * 0.72f)
            val handleEnd = Offset(size.width * 0.88f, size.height * 0.88f)
            onDrawBehind {
                drawCircle(color = color, radius = radius, center = center, style = stroke)
                drawLine(color = color, start = handleStart, end = handleEnd, strokeWidth = strokeWidth, cap = StrokeCap.Square)
            }
        }
    )
}
