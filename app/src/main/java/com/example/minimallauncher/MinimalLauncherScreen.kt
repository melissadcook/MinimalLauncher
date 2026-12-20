package com.example.minimallauncher

import android.Manifest
import android.app.Activity
import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Bundle
import android.os.SystemClock
import android.provider.ContactsContract
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.minimallauncher.ui.theme.MinimalLauncherTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MinimalLauncherScreen(
    modifier: Modifier = Modifier,
    settings: LauncherSettings = LauncherSettings(),
    homePressSignal: Int = 0,
    onUpdateSettings: (LauncherSettings) -> Unit = {},
    onLaunchApp: (LauncherApp, Bundle?) -> Boolean
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    val systemClock = rememberSystemClockState(showSeconds = settings.showClockSeconds)
    val clockDisplay = remember(
        systemClock,
        settings.clockFormat,
        settings.showClockSeconds,
        settings.showAmPm,
        settings.dateStyle
    ) {
        formatClockDisplay(
            timeMillis = systemClock.timeMillis,
            use24Hour = settings.resolve24HourFormat(systemClock.is24HourFormat),
            showSeconds = settings.showClockSeconds,
            showAmPm = settings.showAmPm,
            dateStyle = settings.dateStyle
        )
    }

    val triggerHaptic: (Int) -> Unit = remember(view, settings.hapticFeedback) {
        { constant ->
            if (settings.hapticFeedback) {
                view.performHapticFeedback(constant)
            }
        }
    }
    val showSnackbar: (String) -> Unit = remember(coroutineScope, snackbarHostState) {
        { message ->
            coroutineScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(message)
            }
        }
    }

    var isDefaultHome by remember { mutableStateOf(DefaultHomeManager.isDefaultHome(context)) }
    var systemReducedMotion by remember {
        mutableStateOf(LauncherSettingsRepository.isSystemReducedMotion(context))
    }
    var hasAutoPrompted by rememberSaveable { mutableStateOf(false) }
    var manualPromptStartedAt by remember { mutableLongStateOf(0L) }
    var entranceTrigger by remember { mutableIntStateOf(0) }
    var launchingApp by remember { mutableStateOf<LauncherApp?>(null) }
    var shakeCounter by remember { mutableIntStateOf(0) }
    var shakeEvent by remember { mutableStateOf<Pair<LauncherApp, Int>?>(null) }

    var weatherCheckTrigger by remember { mutableIntStateOf(0) }
    var pendingForceWeatherRefresh by remember { mutableStateOf(false) }
    var lastFetchFailed by remember { mutableStateOf(false) }
    var weatherState by remember {
        mutableStateOf<WeatherUiState>(
            WeatherRepository.loadCached(context)?.let { WeatherUiState.Ready(it) }
                ?: WeatherUiState.Loading
        )
    }
    var hasPromptedLocation by rememberSaveable { mutableStateOf(false) }
    var speedDialContacts by remember {
        mutableStateOf(SpeedDialRepository.load(context))
    }
    var speedDialSheetMode by remember { mutableStateOf<SpeedDialMode?>(null) }
    var showCustomizationSheet by remember { mutableStateOf(false) }

    val effectiveDarkTheme = settings.resolveDarkTheme(isSystemInDarkTheme())
    val effectiveReducedMotion = settings.reducedMotion || systemReducedMotion

    val currentWeatherState by rememberUpdatedState(weatherState)
    val currentLastFetchFailed by rememberUpdatedState(lastFetchFailed)
    val currentShowWeather by rememberUpdatedState(settings.showWeatherWidget)

    val requestForceWeatherRefresh: () -> Unit = remember {
        {
            pendingForceWeatherRefresh = true
            weatherCheckTrigger += 1
        }
    }

    val callContact: (SpeedDialContact) -> Unit = remember(context, resources, triggerHaptic, showSnackbar) {
        { contact ->
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            if (!SpeedDialLauncher.openDialer(context, contact.phoneNumber)) {
                showSnackbar(resources.getString(R.string.speed_dial_contact_unavailable, contact.name))
            }
        }
    }

    val messageContact: (SpeedDialContact) -> Unit = remember(context, resources, triggerHaptic, showSnackbar) {
        { contact ->
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            if (!SpeedDialLauncher.openMessages(context, contact.phoneNumber)) {
                showSnackbar(resources.getString(R.string.speed_dial_contact_unavailable, contact.name))
            }
        }
    }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        val resolved = SpeedDialRepository.resolvePickedPhoneContact(context, uri)
            ?: return@rememberLauncherForActivityResult
        val updated = SpeedDialRepository.addContact(
            existing = speedDialContacts,
            name = resolved.first,
            phoneNumber = resolved.second
        )
        speedDialContacts = updated
        SpeedDialRepository.save(context, updated)
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            requestForceWeatherRefresh()
        }
    }

    val homeRoleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isDefaultHome = DefaultHomeManager.isDefaultHome(context)
        val wasManualPrompt = manualPromptStartedAt > 0L
        val elapsedMs = SystemClock.elapsedRealtime() - manualPromptStartedAt
        manualPromptStartedAt = 0L

        // On some Android builds, ROLE_HOME silently returns RESULT_CANCELED without showing UI
        // after a prior dismissal. Fall back to Home app settings when the user tapped manually.
        if (!isDefaultHome && wasManualPrompt && result.resultCode != Activity.RESULT_OK && elapsedMs < 350L) {
            try {
                context.startActivity(DefaultHomeManager.createHomeSettingsIntent())
            } catch (_: ActivityNotFoundException) {
                // Ignore if device has no Home settings screen.
            }
        }
    }

    val requestDefaultHome: (Boolean) -> Unit = remember(context, homeRoleLauncher) {
        { isManual ->
            manualPromptStartedAt = if (isManual) SystemClock.elapsedRealtime() else 0L
            try {
                homeRoleLauncher.launch(DefaultHomeManager.createRequestDefaultHomeIntent(context))
            } catch (_: ActivityNotFoundException) {
                manualPromptStartedAt = 0L
                try {
                    context.startActivity(DefaultHomeManager.createHomeSettingsIntent())
                } catch (_: ActivityNotFoundException) {
                    // Ignore if neither role prompt nor settings activity is available.
                }
            }
        }
    }

    LaunchedEffect(homePressSignal) {
        if (homePressSignal > 0) {
            speedDialSheetMode = null
            showCustomizationSheet = false
        }
    }

    DisposableEffect(context, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isDefaultHome = DefaultHomeManager.isDefaultHome(context)
                systemReducedMotion = LauncherSettingsRepository.isSystemReducedMotion(context)
                launchingApp = null
                entranceTrigger += 1
                if (currentShowWeather) {
                    weatherCheckTrigger += 1
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(context, view, lifecycleOwner, settings.showWeatherWidget) {
        if (!settings.showWeatherWidget) {
            return@DisposableEffect onDispose {}
        }

        var disposed = false

        val wakeReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (!disposed &&
                    lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                ) {
                    weatherCheckTrigger += 1
                }
            }
        }
        val wakeFilter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(
            context,
            wakeReceiver,
            wakeFilter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                view.post {
                    if (disposed ||
                        !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                    ) {
                        return@post
                    }
                    if (currentLastFetchFailed ||
                        WeatherRepository.isStale((currentWeatherState as? WeatherUiState.Ready)?.snapshot)
                    ) {
                        weatherCheckTrigger += 1
                    }
                }
            }
        }
        val networkRegistered = try {
            if (connectivityManager != null) {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                connectivityManager.registerNetworkCallback(request, networkCallback)
                true
            } else {
                false
            }
        } catch (_: SecurityException) {
            false
        } catch (_: RuntimeException) {
            false
        }

        onDispose {
            disposed = true
            try {
                context.unregisterReceiver(wakeReceiver)
            } catch (_: IllegalArgumentException) {
                // Receiver already unregistered.
            }
            if (networkRegistered) {
                try {
                    connectivityManager?.unregisterNetworkCallback(networkCallback)
                } catch (_: IllegalArgumentException) {
                    // Callback already unregistered.
                }
            }
        }
    }

    LaunchedEffect(lifecycleOwner, settings.showWeatherWidget) {
        if (!settings.showWeatherWidget) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(WeatherRepository.STALE_MS)
                weatherCheckTrigger += 1
            }
        }
    }

    LaunchedEffect(isDefaultHome, hasAutoPrompted) {
        if (!isDefaultHome && !hasAutoPrompted) {
            hasAutoPrompted = true
            requestDefaultHome(false)
        }
    }

    LaunchedEffect(isDefaultHome, effectiveDarkTheme) {
        if (isDefaultHome) {
            LauncherWallpaperSync.syncIfNeeded(context, effectiveDarkTheme)
        }
    }

    LaunchedEffect(launchingApp) {
        if (launchingApp != null) {
            delay(650L)
            launchingApp = null
        }
    }

    LaunchedEffect(settings.showWeatherWidget, weatherCheckTrigger) {
        if (!settings.showWeatherWidget) return@LaunchedEffect

        val currentCached = (weatherState as? WeatherUiState.Ready)?.snapshot
            ?: WeatherRepository.loadCached(context)
        val forceRefresh = pendingForceWeatherRefresh

        if (!forceRefresh &&
            !lastFetchFailed &&
            currentCached != null &&
            !WeatherRepository.isStale(currentCached)
        ) {
            weatherState = WeatherUiState.Ready(currentCached, isRefreshing = false)
            return@LaunchedEffect
        }

        weatherState = if (currentCached != null) {
            WeatherUiState.Ready(currentCached, isRefreshing = true)
        } else {
            WeatherUiState.Loading
        }

        val fresh = WeatherRepository.fetchLiveWeather(context)
        // Clear pendingForceWeatherRefresh only after fetch finishes so a concurrent
        // trigger that cancels this coroutine never drops a user-requested force refresh.
        pendingForceWeatherRefresh = false

        if (fresh != null) {
            lastFetchFailed = false
            weatherState = WeatherUiState.Ready(fresh, isRefreshing = false)
        } else {
            lastFetchFailed = true
            weatherState = if (currentCached != null) {
                WeatherUiState.Ready(currentCached, isRefreshing = false)
            } else {
                WeatherUiState.Unavailable
            }
        }
    }

    MinimalLauncherContent(
        timeText = clockDisplay.timeText,
        dateText = clockDisplay.dateText,
        amPmText = clockDisplay.amPmText,
        clockSize = settings.clockSize,
        animateClockColon = !effectiveReducedMotion && !settings.showClockSeconds && entranceTrigger > 0,
        reducedMotion = effectiveReducedMotion,
        apps = settings.visibleApps,
        iconStyle = settings.iconStyle,
        rowSpacing = settings.rowSpacing,
        showDividers = settings.showDividers,
        showRowArrows = settings.showRowArrows,
        isDefaultHome = isDefaultHome,
        onRequestDefaultHome = { requestDefaultHome(true) },
        snackbarHostState = snackbarHostState,
        entranceTrigger = if (effectiveReducedMotion) 0 else entranceTrigger,
        launchingApp = launchingApp,
        shakeEvent = shakeEvent,
        weatherState = if (settings.showWeatherWidget) weatherState else null,
        formatTemperature = settings::formatTemperature,
        onClockClick = { bounds ->
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            val launched = AppLauncher.launchClock(context, buildClipRevealOptions(view, bounds))
            if (!launched) {
                showSnackbar(
                    resources.getString(R.string.app_not_available, resources.getString(R.string.app_clock))
                )
            }
        },
        onWeatherWidgetClick = { bounds ->
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            if (!WeatherRepository.hasLocationPermission(context) && !hasPromptedLocation) {
                hasPromptedLocation = true
                locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                return@MinimalLauncherContent
            }
            if (weatherState is WeatherUiState.Unavailable) {
                requestForceWeatherRefresh()
                return@MinimalLauncherContent
            }
            val launched = onLaunchApp(LauncherApp.WEATHER, buildClipRevealOptions(view, bounds))
            if (!launched) {
                requestForceWeatherRefresh()
            }
        },
        onWeatherWidgetLongClick = {
            triggerHaptic(HapticFeedbackConstants.LONG_PRESS)
            requestForceWeatherRefresh()
        },
        onAppLongClick = { app ->
            when (app) {
                LauncherApp.TEXT_MESSAGES -> {
                    triggerHaptic(HapticFeedbackConstants.LONG_PRESS)
                    speedDialSheetMode = SpeedDialMode.MESSAGES
                }
                LauncherApp.PHONE,
                LauncherApp.CONTACTS -> {
                    triggerHaptic(HapticFeedbackConstants.LONG_PRESS)
                    speedDialSheetMode = SpeedDialMode.PHONE
                }
                else -> Unit
            }
        },
        onOpenCustomize = {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            showCustomizationSheet = true
        },
        showContactsWidget = settings.showContactsWidget,
        maxWidgetContacts = settings.maxWidgetContacts,
        contacts = speedDialContacts,
        onCallContact = callContact,
        onMessageContact = messageContact,
        onManageContacts = {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            speedDialSheetMode = SpeedDialMode.MESSAGES
        },
        onAppClick = {},
        onAppClickWithBounds = { app, bounds ->
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            launchingApp = app
            val launched = onLaunchApp(app, buildClipRevealOptions(view, bounds))
            if (!launched) {
                launchingApp = null
                shakeCounter += 1
                shakeEvent = app to shakeCounter
                val appLabel = resources.getString(app.labelRes)
                showSnackbar(resources.getString(R.string.app_not_available, appLabel))
            }
        },
        modifier = modifier
    )

    val activeSpeedDialMode = speedDialSheetMode
    if (activeSpeedDialMode != null) {
        SpeedDialSheet(
            mode = activeSpeedDialMode,
            contacts = speedDialContacts,
            onDismiss = { speedDialSheetMode = null },
            onMessageContact = { contact ->
                speedDialSheetMode = null
                messageContact(contact)
            },
            onCallContact = { contact ->
                speedDialSheetMode = null
                callContact(contact)
            },
            onPickContact = {
                try {
                    val pickIntent = Intent(
                        Intent.ACTION_PICK,
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI
                    )
                    contactPickerLauncher.launch(pickIntent)
                } catch (_: ActivityNotFoundException) {
                    showSnackbar(
                        resources.getString(R.string.speed_dial_contact_unavailable, "Contacts")
                    )
                }
            },
            onAddManualContact = { name, phone ->
                val updated = SpeedDialRepository.addContact(speedDialContacts, name, phone)
                speedDialContacts = updated
                SpeedDialRepository.save(context, updated)
            },
            onRemoveContact = { contact ->
                val updated = SpeedDialRepository.removeContact(speedDialContacts, contact.id)
                speedDialContacts = updated
                SpeedDialRepository.save(context, updated)
            }
        )
    }

    if (showCustomizationSheet) {
        CustomizationSheet(
            settings = settings,
            speedDialCount = speedDialContacts.size,
            onUpdateSettings = onUpdateSettings,
            onOpenSpeedDial = {
                showCustomizationSheet = false
                speedDialSheetMode = SpeedDialMode.MESSAGES
            },
            onResetDefaults = {
                onUpdateSettings(LauncherSettings())
            },
            onDismiss = { showCustomizationSheet = false }
        )
    }
}

private fun buildClipRevealOptions(view: View, bounds: Rect?): Bundle? {
    val rect = bounds ?: return null
    return ActivityOptions.makeClipRevealAnimation(
        view,
        rect.left.roundToInt(),
        rect.top.roundToInt(),
        rect.width.roundToInt().coerceAtLeast(1),
        rect.height.roundToInt().coerceAtLeast(1)
    ).toBundle()
}

@Composable
fun MinimalLauncherContent(
    timeText: String,
    dateText: String,
    apps: List<LauncherApp>,
    onAppClick: (LauncherApp) -> Unit,
    modifier: Modifier = Modifier,
    amPmText: String? = null,
    clockSize: ClockSizePreference = ClockSizePreference.NORMAL,
    animateClockColon: Boolean = false,
    reducedMotion: Boolean = false,
    iconStyle: IconStylePreference = IconStylePreference.BOXED,
    rowSpacing: RowSpacingPreference = RowSpacingPreference.NORMAL,
    showDividers: Boolean = true,
    showRowArrows: Boolean = true,
    isDefaultHome: Boolean = true,
    onRequestDefaultHome: () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    entranceTrigger: Int = 0,
    launchingApp: LauncherApp? = null,
    shakeEvent: Pair<LauncherApp, Int>? = null,
    weatherState: WeatherUiState? = null,
    formatTemperature: (Int) -> String = { "${it}°" },
    onClockClick: ((Rect?) -> Unit)? = null,
    onWeatherWidgetClick: (Rect?) -> Unit = {},
    onWeatherWidgetLongClick: () -> Unit = {},
    showContactsWidget: Boolean = false,
    maxWidgetContacts: Int = 3,
    contacts: List<SpeedDialContact> = emptyList(),
    onCallContact: (SpeedDialContact) -> Unit = {},
    onMessageContact: (SpeedDialContact) -> Unit = {},
    onManageContacts: () -> Unit = {},
    onAppLongClick: ((LauncherApp) -> Unit)? = null,
    onOpenCustomize: (() -> Unit)? = null,
    onAppClickWithBounds: ((LauncherApp, Rect?) -> Unit)? = null
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = RoundedCornerShape(0.dp),
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface
                )
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            val viewportHeight = maxHeight
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = viewportHeight)
                    .padding(horizontal = 28.dp)
                    .padding(top = 8.dp, bottom = 16.dp)
            ) {
                if (!isDefaultHome || onOpenCustomize != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!isDefaultHome) {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .clickable(onClick = onRequestDefaultHome)
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = stringResource(id = R.string.set_default_home),
                                    style = MaterialTheme.typography.bodyMedium,
                                    textDecoration = TextDecoration.Underline,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.width(1.dp))
                        }

                        if (onOpenCustomize != null) {
                            CustomizeGearButton(onClick = onOpenCustomize)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                } else {
                    Spacer(modifier = Modifier.height(12.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    ClockHeader(
                        timeText = timeText,
                        dateText = dateText,
                        amPmText = amPmText,
                        clockSize = clockSize,
                        animateColon = animateClockColon,
                        reducedMotion = reducedMotion,
                        entranceTrigger = entranceTrigger,
                        onClick = onClockClick,
                        onLongClick = onOpenCustomize
                    )

                    if (weatherState != null) {
                        Spacer(modifier = Modifier.width(12.dp))
                        WeatherHeaderWidget(
                            weatherState = weatherState,
                            reducedMotion = reducedMotion,
                            entranceTrigger = entranceTrigger,
                            formatTemperature = formatTemperature,
                            onClick = onWeatherWidgetClick,
                            onLongClick = onWeatherWidgetLongClick,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }

                if (showContactsWidget) {
                    Spacer(modifier = Modifier.height(14.dp))
                    MainContactsWidget(
                        contacts = contacts,
                        maxDisplayed = maxWidgetContacts,
                        entranceTrigger = entranceTrigger,
                        onCallContact = onCallContact,
                        onMessageContact = onMessageContact,
                        onManageContacts = onManageContacts
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (showDividers) {
                        AnimatedHairlineDivider(
                            index = 0,
                            entranceTrigger = entranceTrigger
                        )
                    }
                    apps.forEachIndexed { index, app ->
                        val isLaunchingThis = launchingApp == app
                        val isOtherLaunching = launchingApp != null && !isLaunchingThis
                        val rowShakeTrigger = if (shakeEvent?.first == app) shakeEvent.second else 0

                        LauncherAppRow(
                            app = app,
                            index = index,
                            iconStyle = iconStyle,
                            rowSpacing = rowSpacing,
                            showRowArrow = showRowArrows,
                            entranceTrigger = entranceTrigger,
                            isLaunching = isLaunchingThis,
                            isReceded = isOtherLaunching,
                            shakeTrigger = rowShakeTrigger,
                            onClick = { bounds ->
                                if (onAppClickWithBounds != null) {
                                    onAppClickWithBounds(app, bounds)
                                } else {
                                    onAppClick(app)
                                }
                            },
                            onLongClick = onAppLongClick?.let { handler -> { handler(app) } }
                        )
                        if (showDividers) {
                            AnimatedHairlineDivider(
                                index = index + 1,
                                entranceTrigger = entranceTrigger
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomizeGearButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "customizeGearScale"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isPressed) {
            MaterialTheme.colorScheme.onBackground
        } else {
            MaterialTheme.colorScheme.background
        },
        animationSpec = tween(durationMillis = 120),
        label = "customizeGearBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isPressed) {
            MaterialTheme.colorScheme.onBackground
        } else {
            MaterialTheme.colorScheme.outline
        },
        animationSpec = tween(durationMillis = 120),
        label = "customizeGearBorder"
    )
    val iconTint by animateColorAsState(
        targetValue = if (isPressed) {
            MaterialTheme.colorScheme.background
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(durationMillis = 120),
        label = "customizeGearTint"
    )

    Box(
        modifier = modifier
            .size(36.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .background(bgColor)
            .border(
                width = 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(0.dp)
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_boring_settings),
            contentDescription = stringResource(id = R.string.customize_button),
            colorFilter = ColorFilter.tint(iconTint),
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun AnimatedHairlineDivider(
    index: Int,
    entranceTrigger: Int,
    modifier: Modifier = Modifier
) {
    val sweep = remember { Animatable(if (entranceTrigger > 0) 0f else 1f) }

    LaunchedEffect(entranceTrigger) {
        if (entranceTrigger == 0) {
            sweep.snapTo(1f)
        } else {
            sweep.snapTo(0f)
            delay(index * 28L)
            sweep.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 300, easing = ExpoOutEasing)
            )
        }
    }

    HorizontalDivider(
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outline,
        modifier = modifier.graphicsLayer {
            scaleX = sweep.value
            transformOrigin = TransformOrigin(0f, 0.5f)
        }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LauncherAppRow(
    app: LauncherApp,
    index: Int,
    iconStyle: IconStylePreference,
    rowSpacing: RowSpacingPreference,
    showRowArrow: Boolean,
    entranceTrigger: Int,
    isLaunching: Boolean,
    isReceded: Boolean,
    shakeTrigger: Int,
    onClick: (Rect?) -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null
) {
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 20.dp.toPx() }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHighlighted = isPressed || isLaunching

    var rowBounds by remember { mutableStateOf<Rect?>(null) }

    val entrance = remember { Animatable(if (entranceTrigger > 0) 0f else 1f) }
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(entranceTrigger) {
        if (entranceTrigger == 0) {
            entrance.snapTo(1f)
        } else {
            entrance.snapTo(0f)
            delay(40L + index * 36L)
            entrance.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 340, easing = ExpoOutEasing)
            )
        }
    }

    LaunchedEffect(shakeTrigger) {
        if (shakeTrigger > 0) {
            val offsets = listOf(-10f, 9f, -6f, 4f, -2f, 0f)
            for (target in offsets) {
                shakeOffset.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = 42, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    val iconScale by animateFloatAsState(
        targetValue = if (isHighlighted) 0.90f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "iconScale"
    )
    val labelOffsetX by animateDpAsState(
        targetValue = if (isHighlighted) 8.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "labelOffsetX"
    )
    val arrowOffsetX by animateDpAsState(
        targetValue = if (isHighlighted) 4.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = 0.68f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "arrowOffsetX"
    )
    val arrowAlpha by animateFloatAsState(
        targetValue = if (isHighlighted) 1f else 0.25f,
        animationSpec = tween(durationMillis = 150),
        label = "arrowAlpha"
    )
    val rowAlpha by animateFloatAsState(
        targetValue = if (isReceded) 0.35f else 1f,
        animationSpec = tween(durationMillis = 160),
        label = "rowAlpha"
    )
    val rowScale by animateFloatAsState(
        targetValue = if (isReceded) 0.985f else 1f,
        animationSpec = tween(durationMillis = 160),
        label = "rowScale"
    )
    val rowContainerColor by animateColorAsState(
        targetValue = if (isHighlighted) {
            MaterialTheme.colorScheme.surfaceVariant
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = 140),
        label = "rowContainerColor"
    )
    val iconContainerColor by animateColorAsState(
        targetValue = if (isHighlighted) {
            MaterialTheme.colorScheme.onBackground
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = 140),
        label = "iconContainerColor"
    )
    val iconTintColor by animateColorAsState(
        targetValue = if (isHighlighted) {
            MaterialTheme.colorScheme.background
        } else {
            MaterialTheme.colorScheme.onBackground
        },
        animationSpec = tween(durationMillis = 140),
        label = "iconTintColor"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                rowBounds = coords.boundsInRoot()
            }
            .graphicsLayer {
                val e = entrance.value
                val combinedScale = (0.97f + 0.03f * e) * rowScale
                alpha = e * rowAlpha
                translationY = (1f - e) * slideOffsetPx
                translationX = with(density) { shakeOffset.value.dp.toPx() }
                scaleX = combinedScale
                scaleY = combinedScale
            }
            .background(rowContainerColor)
            .heightIn(min = rowSpacing.minHeightDp.dp)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { onClick(rowBounds) },
                onLongClick = onLongClick
            )
            .padding(horizontal = 4.dp, vertical = rowSpacing.verticalPaddingDp.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        when (iconStyle) {
            IconStylePreference.BOXED -> {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        }
                        .background(iconContainerColor)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.onBackground,
                            shape = RoundedCornerShape(0.dp)
                        )
                        .padding(9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = app.iconRes),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(iconTintColor),
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            IconStylePreference.PLAIN -> {
                Image(
                    painter = painterResource(id = app.iconRes),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onBackground),
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        }
                )
            }

            IconStylePreference.TEXT_ONLY -> Unit
        }

        Text(
            text = stringResource(id = app.labelRes),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .weight(1f)
                .graphicsLayer {
                    translationX = with(density) { labelOffsetX.toPx() }
                }
        )

        if (showRowArrow) {
            MinimalArrowIndicator(
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(16.dp)
                    .graphicsLayer {
                        alpha = arrowAlpha
                        translationX = with(density) { arrowOffsetX.toPx() }
                    }
            )
        }
    }
}

@Composable
private fun MinimalArrowIndicator(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val stroke = 1.5.dp.toPx()
        val cy = size.height / 2f
        val startX = size.width * 0.15f
        val endX = size.width * 0.85f
        val headSize = size.height * 0.28f

        drawLine(
            color = color,
            start = Offset(startX, cy),
            end = Offset(endX, cy),
            strokeWidth = stroke,
            cap = StrokeCap.Square
        )
        drawLine(
            color = color,
            start = Offset(endX - headSize, cy - headSize),
            end = Offset(endX, cy),
            strokeWidth = stroke,
            cap = StrokeCap.Square
        )
        drawLine(
            color = color,
            start = Offset(endX - headSize, cy + headSize),
            end = Offset(endX, cy),
            strokeWidth = stroke,
            cap = StrokeCap.Square
        )
    }
}

@Preview(
    name = "Minimal Launcher (Dark)",
    showSystemUi = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
private fun MinimalLauncherDarkPreview() {
    MinimalLauncherTheme(darkTheme = true) {
        MinimalLauncherContent(
            timeText = "10:00",
            dateText = "Sat, Dec 19",
            apps = LauncherApp.entries,
            weatherState = WeatherUiState.Ready(
                WeatherSnapshot(
                    temperatureC = -4,
                    condition = "Mainly Clear",
                    locationName = "Regina",
                    conditionType = WeatherConditionType.CLEAR,
                    fetchedAtMillis = 0L
                )
            ),
            onAppClick = {}
        )
    }
}

@Preview(
    name = "Minimal Launcher (Light)",
    showSystemUi = true,
    uiMode = Configuration.UI_MODE_NIGHT_NO
)
@Composable
private fun MinimalLauncherLightPreview() {
    MinimalLauncherTheme(darkTheme = false) {
        MinimalLauncherContent(
            timeText = "10:00",
            dateText = "Sat, Dec 19",
            apps = LauncherApp.entries,
            weatherState = WeatherUiState.Ready(
                WeatherSnapshot(
                    temperatureC = -4,
                    condition = "Mainly Clear",
                    locationName = "Regina",
                    conditionType = WeatherConditionType.CLEAR,
                    fetchedAtMillis = 0L
                )
            ),
            onAppClick = {}
        )
    }
}
