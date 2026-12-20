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
import android.text.format.DateFormat
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.minimallauncher.ui.theme.MinimalLauncherTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val ExpoOutEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

@Composable
fun MinimalLauncherScreen(
    modifier: Modifier = Modifier,
    settings: LauncherSettings = LauncherSettings(),
    onUpdateSettings: (LauncherSettings) -> Unit = {},
    onLaunchApp: (LauncherApp, Bundle?) -> Boolean
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val currentTimeMillis = rememberSystemClockMillis(showSeconds = settings.showClockSeconds)
    val clockDisplay = remember(
        currentTimeMillis,
        context,
        settings.clockFormat,
        settings.showClockSeconds,
        settings.showAmPm,
        settings.dateStyle
    ) {
        formatClockDisplay(
            timeMillis = currentTimeMillis,
            use24Hour = settings.resolve24HourFormat(DateFormat.is24HourFormat(context)),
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

    var isDefaultHome by remember { mutableStateOf(DefaultHomeManager.isDefaultHome(context)) }
    var hasAutoPrompted by rememberSaveable { mutableStateOf(false) }
    var manualPromptStartedAt by remember { mutableLongStateOf(0L) }
    var entranceTrigger by remember { mutableIntStateOf(0) }
    var launchingApp by remember { mutableStateOf<LauncherApp?>(null) }
    var shakeCounter by remember { mutableIntStateOf(0) }
    var shakeEvent by remember { mutableStateOf<Pair<LauncherApp, Int>?>(null) }
    var weatherCheckTrigger by remember { mutableIntStateOf(0) }
    var weatherForceRefreshTrigger by remember { mutableIntStateOf(0) }
    var lastHandledForceRefresh by remember { mutableIntStateOf(0) }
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
    val effectiveReducedMotion = settings.reducedMotion ||
        LauncherSettingsRepository.isSystemReducedMotion(context)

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
            weatherForceRefreshTrigger += 1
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

    DisposableEffect(context, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isDefaultHome = DefaultHomeManager.isDefaultHome(context)
                launchingApp = null
                entranceTrigger += 1
                weatherCheckTrigger += 1
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        val wakeReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                weatherCheckTrigger += 1
            }
        }
        val wakeFilter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        context.registerReceiver(wakeReceiver, wakeFilter)

        val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                view.post {
                    if (lastFetchFailed ||
                        WeatherRepository.isStale((weatherState as? WeatherUiState.Ready)?.snapshot)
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
            lifecycleOwner.lifecycle.removeObserver(observer)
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

    LaunchedEffect(lifecycleOwner) {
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

    LaunchedEffect(weatherCheckTrigger, weatherForceRefreshTrigger) {
        val currentCached = (weatherState as? WeatherUiState.Ready)?.snapshot
            ?: WeatherRepository.loadCached(context)
        val forceRefresh = weatherForceRefreshTrigger != lastHandledForceRefresh
        lastHandledForceRefresh = weatherForceRefreshTrigger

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
            val options = bounds?.let { rect ->
                ActivityOptions.makeClipRevealAnimation(
                    view,
                    rect.left.roundToInt(),
                    rect.top.roundToInt(),
                    rect.width.roundToInt().coerceAtLeast(1),
                    rect.height.roundToInt().coerceAtLeast(1)
                ).toBundle()
            }
            AppLauncher.launchClock(context, options)
        },
        onWeatherWidgetClick = { bounds ->
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            if (!WeatherRepository.hasLocationPermission(context) && !hasPromptedLocation) {
                hasPromptedLocation = true
                locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                return@MinimalLauncherContent
            }
            if (weatherState is WeatherUiState.Unavailable) {
                weatherForceRefreshTrigger += 1
                return@MinimalLauncherContent
            }
            val options = bounds?.let { rect ->
                ActivityOptions.makeClipRevealAnimation(
                    view,
                    rect.left.roundToInt(),
                    rect.top.roundToInt(),
                    rect.width.roundToInt().coerceAtLeast(1),
                    rect.height.roundToInt().coerceAtLeast(1)
                ).toBundle()
            }
            val launched = onLaunchApp(LauncherApp.WEATHER, options)
            if (!launched) {
                weatherForceRefreshTrigger += 1
            }
        },
        onWeatherWidgetLongClick = {
            triggerHaptic(HapticFeedbackConstants.LONG_PRESS)
            weatherForceRefreshTrigger += 1
        },
        onAppLongClick = { app ->
            when (app) {
                LauncherApp.TEXT_MESSAGES -> {
                    triggerHaptic(HapticFeedbackConstants.LONG_PRESS)
                    speedDialSheetMode = SpeedDialMode.MESSAGES
                }
                LauncherApp.PHONE -> {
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
        onCallContact = { contact ->
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            val ok = SpeedDialLauncher.openDialer(context, contact.phoneNumber)
            if (!ok) {
                val msg = context.getString(R.string.speed_dial_contact_unavailable, contact.name)
                coroutineScope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(msg)
                }
            }
        },
        onMessageContact = { contact ->
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            val ok = SpeedDialLauncher.openMessages(context, contact.phoneNumber)
            if (!ok) {
                val msg = context.getString(R.string.speed_dial_contact_unavailable, contact.name)
                coroutineScope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(msg)
                }
            }
        },
        onManageContacts = {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            speedDialSheetMode = SpeedDialMode.MESSAGES
        },
        onAppClick = {},
        onAppClickWithBounds = { app, bounds ->
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            launchingApp = app
            val options = bounds?.let { rect ->
                ActivityOptions.makeClipRevealAnimation(
                    view,
                    rect.left.roundToInt(),
                    rect.top.roundToInt(),
                    rect.width.roundToInt().coerceAtLeast(1),
                    rect.height.roundToInt().coerceAtLeast(1)
                ).toBundle()
            }
            val launched = onLaunchApp(app, options)
            if (!launched) {
                launchingApp = null
                shakeCounter += 1
                shakeEvent = app to shakeCounter
                val appLabel = context.getString(app.labelRes)
                val message = context.getString(R.string.app_not_available, appLabel)
                coroutineScope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(message)
                }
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
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                speedDialSheetMode = null
                val ok = SpeedDialLauncher.openMessages(context, contact.phoneNumber)
                if (!ok) {
                    val msg = context.getString(R.string.speed_dial_contact_unavailable, contact.name)
                    coroutineScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(msg)
                    }
                }
            },
            onCallContact = { contact ->
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                speedDialSheetMode = null
                val ok = SpeedDialLauncher.openDialer(context, contact.phoneNumber)
                if (!ok) {
                    val msg = context.getString(R.string.speed_dial_contact_unavailable, contact.name)
                    coroutineScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(msg)
                    }
                }
            },
            onPickContact = {
                try {
                    val pickIntent = Intent(
                        Intent.ACTION_PICK,
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI
                    )
                    contactPickerLauncher.launch(pickIntent)
                } catch (_: ActivityNotFoundException) {
                    val msg = context.getString(R.string.speed_dial_contact_unavailable, "Contacts")
                    coroutineScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(msg)
                    }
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxSize()
                    .padding(horizontal = 28.dp, vertical = 20.dp)
            ) {
                Spacer(modifier = Modifier.height(12.dp))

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
                        entranceTrigger = entranceTrigger,
                        onClick = onClockClick,
                        onLongClick = onOpenCustomize
                    )

                    if (weatherState != null) {
                        Spacer(modifier = Modifier.width(12.dp))
                        WeatherHeaderWidget(
                            weatherState = weatherState,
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

                Spacer(modifier = Modifier.height(12.dp))

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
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

                Spacer(modifier = Modifier.height(8.dp))

                if (!isDefaultHome || onOpenCustomize != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!isDefaultHome) {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .clickable(onClick = onRequestDefaultHome)
                                    .padding(vertical = 10.dp),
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
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .clickable(onClick = onOpenCustomize)
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Text(
                                    text = stringResource(id = R.string.customize_button),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClockHeader(
    timeText: String,
    dateText: String,
    amPmText: String?,
    clockSize: ClockSizePreference,
    animateColon: Boolean,
    entranceTrigger: Int,
    onClick: ((Rect?) -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 14.dp.toPx() }
    val entranceProgress = remember { Animatable(if (entranceTrigger > 0) 0f else 1f) }
    val accentSweep = remember { Animatable(if (entranceTrigger > 0) 0f else 1f) }
    var headerBounds by remember { mutableStateOf<Rect?>(null) }

    LaunchedEffect(entranceTrigger) {
        if (entranceTrigger == 0) {
            entranceProgress.snapTo(1f)
            accentSweep.snapTo(1f)
        } else {
            entranceProgress.snapTo(0f)
            accentSweep.snapTo(0f)
            launch {
                entranceProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 320, easing = ExpoOutEasing)
                )
            }
            launch {
                delay(90L)
                accentSweep.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 380, easing = ExpoOutEasing)
                )
            }
        }
    }

    val baseModifier = modifier
        .onGloballyPositioned { coords -> headerBounds = coords.boundsInRoot() }
        .graphicsLayer {
            alpha = entranceProgress.value
            translationY = (1f - entranceProgress.value) * slideOffsetPx
        }
    val headerModifier = if (onClick != null || onLongClick != null) {
        baseModifier.combinedClickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = { onClick?.invoke(headerBounds) },
            onLongClick = onLongClick
        )
    } else {
        baseModifier
    }

    Column(modifier = headerModifier) {
        Row(
            modifier = Modifier.heightIn(min = 52.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            RollingClockText(
                timeText = timeText,
                clockSize = clockSize,
                animateColon = animateColon
            )
            if (!amPmText.isNullOrBlank()) {
                Text(
                    text = amPmText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
        }
        if (dateText.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = dateText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .width(28.dp)
                .height(1.5.dp)
                .graphicsLayer {
                    scaleX = accentSweep.value
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }
                .background(MaterialTheme.colorScheme.onBackground)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WeatherHeaderWidget(
    weatherState: WeatherUiState,
    entranceTrigger: Int,
    formatTemperature: (Int) -> String,
    onClick: (Rect?) -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 14.dp.toPx() }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var widgetBounds by remember { mutableStateOf<Rect?>(null) }

    val entranceProgress = remember { Animatable(if (entranceTrigger > 0) 0f else 1f) }
    val accentSweep = remember { Animatable(if (entranceTrigger > 0) 0f else 1f) }

    LaunchedEffect(entranceTrigger) {
        if (entranceTrigger == 0) {
            entranceProgress.snapTo(1f)
            accentSweep.snapTo(1f)
        } else {
            entranceProgress.snapTo(0f)
            accentSweep.snapTo(0f)
            launch {
                delay(50L)
                entranceProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 320, easing = ExpoOutEasing)
                )
            }
            launch {
                delay(140L)
                accentSweep.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 380, easing = ExpoOutEasing)
                )
            }
        }
    }

    val badgeScale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "weatherBadgeScale"
    )
    val badgeBgColor by animateColorAsState(
        targetValue = if (isPressed) {
            MaterialTheme.colorScheme.onBackground
        } else {
            MaterialTheme.colorScheme.background
        },
        animationSpec = tween(durationMillis = 140),
        label = "weatherBadgeBg"
    )
    val badgeIconColor by animateColorAsState(
        targetValue = if (isPressed) {
            MaterialTheme.colorScheme.background
        } else {
            MaterialTheme.colorScheme.onBackground
        },
        animationSpec = tween(durationMillis = 140),
        label = "weatherBadgeIcon"
    )

    val snapshot = (weatherState as? WeatherUiState.Ready)?.snapshot
    val isRefreshing = (weatherState as? WeatherUiState.Ready)?.isRefreshing == true ||
        weatherState is WeatherUiState.Loading
    val refreshPulseAlpha = if (isRefreshing && entranceTrigger > 0) {
        val pulse = rememberInfiniteTransition(label = "weatherRefreshPulse")
        val animated by pulse.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 650, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "weatherPulseAlpha"
        )
        animated
    } else {
        1f
    }
    val tempLabel = snapshot?.let { formatTemperature(it.temperatureC) } ?: "--°"
    val iconRes = snapshot?.conditionType?.iconRes ?: R.drawable.ic_boring_weather
    val subtitle = when (weatherState) {
        is WeatherUiState.Ready -> {
            val city = weatherState.snapshot.locationName
            val cond = weatherState.snapshot.condition
            when {
                city.isNotBlank() && cond.isNotBlank() -> "$city · $cond"
                cond.isNotBlank() -> cond
                city.isNotBlank() -> city
                else -> stringResource(id = R.string.weather_source_label)
            }
        }
        WeatherUiState.Loading -> stringResource(id = R.string.weather_loading)
        WeatherUiState.Unavailable -> stringResource(id = R.string.weather_unavailable)
    }

    Column(
        horizontalAlignment = Alignment.End,
        modifier = modifier
            .onGloballyPositioned { coords ->
                widgetBounds = coords.boundsInRoot()
            }
            .graphicsLayer {
                alpha = entranceProgress.value
                translationY = (1f - entranceProgress.value) * slideOffsetPx
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { onClick(widgetBounds) },
                onLongClick = onLongClick
            )
    ) {
        Row(
            modifier = Modifier.heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .graphicsLayer {
                        scaleX = badgeScale
                        scaleY = badgeScale
                        alpha = refreshPulseAlpha
                    }
                    .background(badgeBgColor)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.onBackground,
                        shape = RoundedCornerShape(0.dp)
                    )
                    .padding(5.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(badgeIconColor),
                    modifier = Modifier.fillMaxSize()
                )
            }

            AnimatedContent(
                targetState = tempLabel,
                transitionSpec = {
                    (slideInVertically(
                        animationSpec = spring(
                            dampingRatio = 0.8f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) { it / 2 } + fadeIn(tween(200)))
                        .togetherWith(
                            slideOutVertically(tween(160)) { -it / 2 } + fadeOut(tween(140))
                        )
                        .using(SizeTransform(clip = true))
                },
                label = "weatherTemp"
            ) { temp ->
                Text(
                    text = temp,
                    style = MaterialTheme.typography.displayMedium.copy(
                        fontSize = 28.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.Normal
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(10.dp))

        Box(
            modifier = Modifier
                .width(28.dp)
                .height(1.5.dp)
                .graphicsLayer {
                    scaleX = accentSweep.value
                    transformOrigin = TransformOrigin(1f, 0.5f)
                }
                .background(MaterialTheme.colorScheme.onBackground)
        )
    }
}

@Composable
private fun MainContactsWidget(
    contacts: List<SpeedDialContact>,
    maxDisplayed: Int,
    entranceTrigger: Int,
    onCallContact: (SpeedDialContact) -> Unit,
    onMessageContact: (SpeedDialContact) -> Unit,
    onManageContacts: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 12.dp.toPx() }
    val entranceProgress = remember { Animatable(if (entranceTrigger > 0) 0f else 1f) }

    LaunchedEffect(entranceTrigger) {
        if (entranceTrigger == 0) {
            entranceProgress.snapTo(1f)
        } else {
            entranceProgress.snapTo(0f)
            delay(65L)
            entranceProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 320, easing = ExpoOutEasing)
            )
        }
    }

    val displayedContacts = contacts.take(maxDisplayed)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = entranceProgress.value
                translationY = (1f - entranceProgress.value) * slideOffsetPx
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
                    .clickable(onClick = onManageContacts)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }

        if (displayedContacts.isEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onManageContacts)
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
                if (index > 0) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                        iconRes = R.drawable.ic_boring_phone,
                        contentDescription = stringResource(id = R.string.content_desc_call, contact.name),
                        onClick = { onCallContact(contact) }
                    )

                    ContactWidgetActionButton(
                        iconRes = R.drawable.ic_boring_messages,
                        contentDescription = stringResource(id = R.string.content_desc_message, contact.name),
                        onClick = { onMessageContact(contact) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ContactWidgetActionButton(
    iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "contactActionScale"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isPressed) {
            MaterialTheme.colorScheme.onBackground
        } else {
            MaterialTheme.colorScheme.background
        },
        animationSpec = tween(durationMillis = 120),
        label = "contactActionBg"
    )
    val iconTint by animateColorAsState(
        targetValue = if (isPressed) {
            MaterialTheme.colorScheme.background
        } else {
            MaterialTheme.colorScheme.onBackground
        },
        animationSpec = tween(durationMillis = 120),
        label = "contactActionTint"
    )

    Box(
        modifier = modifier
            .size(34.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .background(bgColor)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.onBackground,
                shape = RoundedCornerShape(0.dp)
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(7.dp),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            colorFilter = ColorFilter.tint(iconTint),
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun RollingClockText(
    timeText: String,
    clockSize: ClockSizePreference,
    animateColon: Boolean,
    modifier: Modifier = Modifier
) {
    val baseDisplayStyle = MaterialTheme.typography.displayMedium
    val hasSeconds = timeText.count { it == ':' } >= 2
    val effectiveScale = clockSize.scale * if (hasSeconds) 0.78f else 1f
    val clockStyle = baseDisplayStyle.copy(
        fontSize = (baseDisplayStyle.fontSize.value * effectiveScale).sp,
        lineHeight = (baseDisplayStyle.lineHeight.value * effectiveScale).sp
    )
    val colonAlpha = if (animateColon) {
        val infiniteTransition = rememberInfiniteTransition(label = "clockColon")
        val animated by infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 0.28f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "colonAlpha"
        )
        animated
    } else {
        1f
    }

    Row(
        modifier = modifier.clearAndSetSemantics {
            text = AnnotatedString(timeText)
        },
        verticalAlignment = Alignment.CenterVertically
    ) {
        timeText.forEachIndexed { index, ch ->
            if (ch == ':') {
                Text(
                    text = ":",
                    style = clockStyle,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.graphicsLayer { alpha = colonAlpha }
                )
            } else {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = {
                        (slideInVertically(
                            animationSpec = spring(
                                dampingRatio = 0.78f,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ) { fullHeight -> fullHeight / 2 } + fadeIn(tween(200)))
                            .togetherWith(
                                slideOutVertically(
                                    animationSpec = tween(180, easing = FastOutSlowInEasing)
                                ) { fullHeight -> -fullHeight / 2 } + fadeOut(tween(140))
                            )
                            .using(SizeTransform(clip = true))
                    },
                    label = "clockDigit_$index"
                ) { digit ->
                    Text(
                        text = digit.toString(),
                        style = clockStyle,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }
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
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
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

@Composable
private fun rememberSystemClockMillis(showSeconds: Boolean): Long {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var timeMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    DisposableEffect(context, lifecycleOwner) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                timeMillis = System.currentTimeMillis()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        context.registerReceiver(receiver, filter)

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                timeMillis = System.currentTimeMillis()
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            context.unregisterReceiver(receiver)
        }
    }

    LaunchedEffect(lifecycleOwner, showSeconds) {
        if (showSeconds) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    val now = System.currentTimeMillis()
                    timeMillis = now
                    val remainder = now % 1000L
                    delay((1000L - remainder).coerceAtLeast(50L))
                }
            }
        }
    }

    return timeMillis
}

internal data class ClockDisplay(
    val timeText: String,
    val amPmText: String?,
    val dateText: String
)

internal fun formatClockDisplay(
    timeMillis: Long,
    use24Hour: Boolean,
    showSeconds: Boolean,
    showAmPm: Boolean,
    dateStyle: DateStylePreference,
    locale: Locale = Locale.getDefault()
): ClockDisplay {
    val date = Date(timeMillis)
    val timePattern = when {
        use24Hour && showSeconds -> "HH:mm:ss"
        use24Hour -> "HH:mm"
        showSeconds -> "h:mm:ss"
        else -> "h:mm"
    }
    val timeText = SimpleDateFormat(timePattern, locale).format(date)
    val amPmText = if (!use24Hour && showAmPm) {
        SimpleDateFormat("a", locale).format(date).uppercase(locale)
    } else {
        null
    }
    val dateText = when (dateStyle) {
        DateStylePreference.SHORT -> SimpleDateFormat("EEE, MMM d", locale).format(date)
        DateStylePreference.NUMERIC -> SimpleDateFormat("yyyy-MM-dd", locale).format(date)
        DateStylePreference.HIDDEN -> ""
    }
    return ClockDisplay(
        timeText = timeText,
        amPmText = amPmText,
        dateText = dateText
    )
}

internal fun formatClock(context: Context, timeMillis: Long): Pair<String, String> {
    val display = formatClockDisplay(
        timeMillis = timeMillis,
        use24Hour = DateFormat.is24HourFormat(context),
        showSeconds = false,
        showAmPm = false,
        dateStyle = DateStylePreference.SHORT
    )
    return display.timeText to display.dateText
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
