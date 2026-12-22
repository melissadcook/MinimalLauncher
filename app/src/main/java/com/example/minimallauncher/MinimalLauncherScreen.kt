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
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.ContactsContract
import android.text.format.DateFormat
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.minimallauncher.ui.theme.MinimalLauncherTheme
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LAUNCH_DEBOUNCE_MS = 320L
private const val RESUME_ANIMATION_THRESHOLD_MS = 350L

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
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()

    var shortcutSheetAppName by rememberSaveable { mutableStateOf<String?>(null) }
    val shortcutSheetApp = shortcutSheetAppName?.let { raw ->
        LauncherApp.entries.firstOrNull { it.name == raw }
    }

    val needsFlashlight = settings.showFlashlightButton ||
        settings.swipeLeftAction == SwipeAction.FLASHLIGHT ||
        settings.swipeRightAction == SwipeAction.FLASHLIGHT ||
        shortcutSheetApp == LauncherApp.CAMERA
    val flashlightState = rememberFlashlightState(enabled = needsFlashlight)

    val triggerHaptic: (Int) -> Unit = remember(view, settings.hapticFeedback) {
        { constant ->
            if (settings.hapticFeedback) {
                runCatching { view.performHapticFeedback(constant) }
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
    var systemIs24Hour by remember { mutableStateOf(DateFormat.is24HourFormat(context)) }
    var isScreenResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var hasAutoPrompted by rememberSaveable { mutableStateOf(false) }
    var manualPromptStartedAt by remember { mutableLongStateOf(0L) }
    var lastLaunchElapsedMs by remember { mutableLongStateOf(0L) }
    var entranceTrigger by remember { mutableIntStateOf(0) }
    var launchingApp by remember { mutableStateOf<LauncherApp?>(null) }
    var shakeCounter by remember { mutableIntStateOf(0) }
    var shakeEvent by remember { mutableStateOf<Pair<LauncherApp, Int>?>(null) }

    val weatherRefreshSignal = remember { WeatherRefreshSignal() }
    var lastFetchFailed by remember { mutableStateOf(false) }
    var lastFailedAtElapsedMs by remember { mutableLongStateOf(0L) }
    var weatherState by remember {
        mutableStateOf<WeatherUiState>(
            WeatherRepository.loadCached(context)?.let { WeatherUiState.Ready(it) }
                ?: WeatherUiState.Loading
        )
    }
    var speedDialContacts by remember {
        mutableStateOf(SpeedDialRepository.load(context))
    }
    var speedDialSheetModeName by rememberSaveable { mutableStateOf<String?>(null) }
    val speedDialSheetMode = speedDialSheetModeName?.let { raw ->
        SpeedDialMode.entries.firstOrNull { it.name == raw }
    }
    var showCustomizationSheet by rememberSaveable { mutableStateOf(false) }
    var showCalculator by rememberSaveable { mutableStateOf(false) }
    var calculatorState by rememberSaveable(stateSaver = CalculatorStateSaver) {
        mutableStateOf(CalculatorState())
    }
    var showContacts by rememberSaveable { mutableStateOf(false) }
    var contactsStartInNew by rememberSaveable { mutableStateOf(false) }
    var showWeather by rememberSaveable { mutableStateOf(false) }
    var showCalendar by rememberSaveable { mutableStateOf(false) }
    var calendarStartInNew by rememberSaveable { mutableStateOf(false) }

    val effectiveDarkTheme = settings.resolveDarkTheme(isSystemInDarkTheme())
    val effectiveReducedMotion = settings.reducedMotion || systemReducedMotion
    val visibleApps = remember(settings.appOrder, settings.hiddenApps) { settings.visibleApps }

    val currentWeatherState by rememberUpdatedState(weatherState)
    val currentLastFetchFailed by rememberUpdatedState(lastFetchFailed)
    val currentShowWeather by rememberUpdatedState(settings.showWeatherWidget)

    val canLaunchNow: () -> Boolean = remember {
        {
            val now = SystemClock.elapsedRealtime()
            if (now - lastLaunchElapsedMs < LAUNCH_DEBOUNCE_MS) {
                false
            } else {
                lastLaunchElapsedMs = now
                true
            }
        }
    }

    val requestWeatherCheck: () -> Unit = remember(weatherRefreshSignal) {
        { weatherRefreshSignal.request(force = false) }
    }

    val requestForceWeatherRefresh: () -> Unit = remember(weatherRefreshSignal) {
        {
            lastFailedAtElapsedMs = 0L
            weatherRefreshSignal.request(force = true)
        }
    }

    val toggleFlashlight: () -> Unit = remember(flashlightState, resources, triggerHaptic, showSnackbar) {
        {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            if (!flashlightState.toggle()) {
                showSnackbar(resources.getString(R.string.flashlight_unavailable))
            }
        }
    }

    val launchAppAction: (LauncherApp, Rect?) -> Unit = remember(
        view,
        resources,
        onLaunchApp,
        triggerHaptic,
        showSnackbar
    ) {
        { app, bounds ->
            if (canLaunchNow()) {
                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                when (app) {
                    LauncherApp.CALCULATOR -> {
                        showContacts = false
                        contactsStartInNew = false
                        showWeather = false
                        showCalendar = false
                        calendarStartInNew = false
                        showCalculator = true
                    }
                    LauncherApp.CONTACTS -> {
                        showCalculator = false
                        showWeather = false
                        showCalendar = false
                        calendarStartInNew = false
                        contactsStartInNew = false
                        showContacts = true
                    }
                    LauncherApp.WEATHER -> {
                        showCalculator = false
                        showContacts = false
                        contactsStartInNew = false
                        showCalendar = false
                        calendarStartInNew = false
                        showWeather = true
                    }
                    LauncherApp.CALENDAR -> {
                        showCalculator = false
                        showContacts = false
                        contactsStartInNew = false
                        showWeather = false
                        calendarStartInNew = false
                        showCalendar = true
                    }
                    else -> {
                        launchingApp = app
                        val launched = onLaunchApp(app, buildClipRevealOptions(view, bounds))
                        if (!launched) {
                            launchingApp = null
                            shakeCounter += 1
                            shakeEvent = app to shakeCounter
                            val appLabel = resources.getString(app.labelRes)
                            showSnackbar(resources.getString(R.string.app_not_available, appLabel))
                        }
                    }
                }
            }
        }
    }

    val executeSwipeAction: (SwipeAction) -> Unit = remember(
        launchAppAction,
        toggleFlashlight,
        triggerHaptic
    ) {
        { action ->
            when (action) {
                SwipeAction.NONE -> Unit
                SwipeAction.CAMERA -> launchAppAction(LauncherApp.CAMERA, null)
                SwipeAction.PHONE -> launchAppAction(LauncherApp.PHONE, null)
                SwipeAction.TEXT_MESSAGES -> launchAppAction(LauncherApp.TEXT_MESSAGES, null)
                SwipeAction.CONTACTS -> launchAppAction(LauncherApp.CONTACTS, null)
                SwipeAction.FLASHLIGHT -> toggleFlashlight()
                SwipeAction.CUSTOMIZE -> {
                    triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                    showCustomizationSheet = true
                }
            }
        }
    }

    val callPhoneNumber: (String, String) -> Unit = remember(context, resources, triggerHaptic, showSnackbar) {
        { displayName, phoneNumber ->
            if (canLaunchNow()) {
                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                if (!SpeedDialLauncher.openDialer(context, phoneNumber)) {
                    showSnackbar(resources.getString(R.string.speed_dial_contact_unavailable, displayName))
                }
            }
        }
    }

    val messagePhoneNumber: (String, String) -> Unit = remember(context, resources, triggerHaptic, showSnackbar) {
        { displayName, phoneNumber ->
            if (canLaunchNow()) {
                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                if (!SpeedDialLauncher.openMessages(context, phoneNumber)) {
                    showSnackbar(resources.getString(R.string.speed_dial_contact_unavailable, displayName))
                }
            }
        }
    }

    val callContact: (SpeedDialContact) -> Unit = remember(callPhoneNumber) {
        { contact -> callPhoneNumber(contact.name, contact.phoneNumber) }
    }

    val messageContact: (SpeedDialContact) -> Unit = remember(messagePhoneNumber) {
        { contact -> messagePhoneNumber(contact.name, contact.phoneNumber) }
    }

    val togglePinToHome: (String, String) -> Unit = remember(context, resources, showSnackbar, speedDialContacts) {
        { name, phoneNumber ->
            val normalized = SpeedDialRepository.normalizePhoneNumber(phoneNumber)
            if (normalized.isNotEmpty()) {
                val existing = speedDialContacts.firstOrNull {
                    SpeedDialRepository.normalizePhoneNumber(it.phoneNumber) == normalized
                }
                val updated = if (existing != null) {
                    SpeedDialRepository.removeContact(speedDialContacts, existing.id)
                } else if (speedDialContacts.size >= SpeedDialRepository.MAX_CONTACTS) {
                    showSnackbar(
                        resources.getString(
                            R.string.speed_dial_max_reached,
                            SpeedDialRepository.MAX_CONTACTS
                        )
                    )
                    speedDialContacts
                } else {
                    SpeedDialRepository.addContact(speedDialContacts, name, phoneNumber)
                }
                if (updated !== speedDialContacts) {
                    speedDialContacts = updated
                    SpeedDialRepository.save(context, updated)
                }
            }
        }
    }

    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        coroutineScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                SpeedDialRepository.resolvePickedPhoneContact(context, uri)
            } ?: return@launch
            val updated = SpeedDialRepository.addContact(
                existing = speedDialContacts,
                name = resolved.first,
                phoneNumber = resolved.second
            )
            speedDialContacts = updated
            withContext(Dispatchers.IO) {
                SpeedDialRepository.save(context, updated)
            }
        }
    }

    var lastLocationPermissionGranted by remember {
        mutableStateOf(WeatherRepository.hasLocationPermission(context))
    }

    val homeLocationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        WeatherRepository.markLocationPermissionPrompted(context)
        val nowGranted = WeatherRepository.hasLocationPermission(context)
        lastLocationPermissionGranted = nowGranted
        if (nowGranted) {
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

        if (!isDefaultHome && wasManualPrompt && result.resultCode != Activity.RESULT_OK && elapsedMs < 350L) {
            try {
                context.startActivity(DefaultHomeManager.createHomeSettingsIntent())
            } catch (_: ActivityNotFoundException) {
                // Ignore if device has no Home settings screen.
            } catch (_: SecurityException) {
                // Family Link or device policy may restrict Home settings.
            } catch (_: RuntimeException) {
                // Ignore unexpected OEM settings failure.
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
                runCatching { context.startActivity(DefaultHomeManager.createHomeSettingsIntent()) }
            } catch (_: SecurityException) {
                manualPromptStartedAt = 0L
                runCatching { context.startActivity(DefaultHomeManager.createHomeSettingsIntent()) }
            } catch (_: IllegalStateException) {
                manualPromptStartedAt = 0L
            } catch (_: RuntimeException) {
                manualPromptStartedAt = 0L
            }
        }
    }

    val onManualDefaultHome = remember(requestDefaultHome) { { requestDefaultHome(true) } }
    val onOpenCustomize = remember(triggerHaptic) {
        {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            showCustomizationSheet = true
        }
    }
    val onManageContacts = remember(triggerHaptic) {
        {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            speedDialSheetModeName = SpeedDialMode.MESSAGES.name
        }
    }
    val onAppLongClick: (LauncherApp) -> Unit = remember(triggerHaptic) {
        { app ->
            triggerHaptic(HapticFeedbackConstants.LONG_PRESS)
            shortcutSheetAppName = app.name
        }
    }
    val onClockClick: (Rect?) -> Unit = remember(context, view, resources, triggerHaptic, showSnackbar) {
        { bounds ->
            if (canLaunchNow()) {
                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                val launched = AppLauncher.launchClock(context, buildClipRevealOptions(view, bounds))
                if (!launched) {
                    showSnackbar(
                        resources.getString(R.string.app_not_available, resources.getString(R.string.app_clock))
                    )
                }
            }
        }
    }
    val onWeatherWidgetClick: (Rect?) -> Unit = remember(
        triggerHaptic
    ) {
        { _ ->
            if (canLaunchNow()) {
                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                showCalculator = false
                showContacts = false
                contactsStartInNew = false
                showCalendar = false
                calendarStartInNew = false
                showWeather = true
            }
        }
    }
    val onWeatherWidgetLongClick = remember(triggerHaptic, requestForceWeatherRefresh) {
        {
            triggerHaptic(HapticFeedbackConstants.LONG_PRESS)
            requestForceWeatherRefresh()
        }
    }
    val onSwipeThresholdCrossed = remember(triggerHaptic) {
        { triggerHaptic(HapticFeedbackConstants.CLOCK_TICK) }
    }
    val onSwipeLeft: (() -> Unit)? = remember(settings.swipeLeftAction, executeSwipeAction) {
        if (settings.swipeLeftAction != SwipeAction.NONE) {
            { executeSwipeAction(settings.swipeLeftAction) }
        } else {
            null
        }
    }
    val onSwipeRight: (() -> Unit)? = remember(settings.swipeRightAction, executeSwipeAction) {
        if (settings.swipeRightAction != SwipeAction.NONE) {
            { executeSwipeAction(settings.swipeRightAction) }
        } else {
            null
        }
    }
    val formatAppLabel: (LauncherApp, String) -> String = remember(settings.customAppLabels, settings.textCase) {
        { app, defaultLabel -> settings.formatAppLabel(app, defaultLabel) }
    }
    val formatTemperature: (Int) -> String = remember(settings.tempUnit) {
        { celsius -> settings.formatTemperature(celsius) }
    }

    LaunchedEffect(homePressSignal) {
        if (homePressSignal > 0) {
            showCalculator = false
            showContacts = false
            contactsStartInNew = false
            showWeather = false
            showCalendar = false
            calendarStartInNew = false
            speedDialSheetModeName = null
            shortcutSheetAppName = null
            showCustomizationSheet = false
            if (scrollState.value > 0) {
                scrollState.animateScrollTo(0)
            }
        }
    }

    DisposableEffect(context, lifecycleOwner) {
        var pausedAtElapsedMs = 0L
        var wasStopped = false
        var hasCompletedInitialResume = false

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    isScreenResumed = false
                    pausedAtElapsedMs = SystemClock.elapsedRealtime()
                }
                Lifecycle.Event.ON_STOP -> {
                    isScreenResumed = false
                    wasStopped = true
                }
                Lifecycle.Event.ON_RESUME -> {
                    isScreenResumed = true
                    launchingApp = null

                    if (hasCompletedInitialResume) {
                        val now = SystemClock.elapsedRealtime()
                        val awayDuration = if (pausedAtElapsedMs > 0L) now - pausedAtElapsedMs else 0L
                        isDefaultHome = DefaultHomeManager.isDefaultHome(context)
                        systemReducedMotion = LauncherSettingsRepository.isSystemReducedMotion(context)
                        systemIs24Hour = DateFormat.is24HourFormat(context)

                        if (wasStopped) {
                            wasStopped = false
                            if (scrollState.value > 0) {
                                coroutineScope.launch { scrollState.scrollTo(0) }
                            }
                        }

                        if (awayDuration >= RESUME_ANIMATION_THRESHOLD_MS) {
                            entranceTrigger += 1
                        }
                    } else {
                        hasCompletedInitialResume = true
                    }

                    if (currentShowWeather) {
                        val nowHasLocation = WeatherRepository.hasLocationPermission(context)
                        if (nowHasLocation && !lastLocationPermissionGranted) {
                            lastLocationPermissionGranted = true
                            requestForceWeatherRefresh()
                        } else {
                            lastLocationPermissionGranted = nowHasLocation
                            requestWeatherCheck()
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(context, lifecycleOwner, settings.showWeatherWidget) {
        if (!settings.showWeatherWidget) {
            return@DisposableEffect onDispose {}
        }

        var disposed = false
        val mainHandler = Handler(Looper.getMainLooper())

        val wakeReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (!disposed &&
                    lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                ) {
                    requestWeatherCheck()
                }
            }
        }
        val wakeFilter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        val wakeRegistered = runCatching {
            ContextCompat.registerReceiver(
                context,
                wakeReceiver,
                wakeFilter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            true
        }.getOrDefault(false)

        val connectivityManager = runCatching {
            context.getSystemService(ConnectivityManager::class.java)
        }.getOrNull()
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                mainHandler.post {
                    if (disposed ||
                        !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                    ) {
                        return@post
                    }
                    if (currentLastFetchFailed ||
                        WeatherRepository.isStale((currentWeatherState as? WeatherUiState.Ready)?.snapshot)
                    ) {
                        lastFailedAtElapsedMs = 0L
                        requestWeatherCheck()
                    }
                }
            }
        }
        val networkRegistered = runCatching {
            if (connectivityManager != null) {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    .build()
                connectivityManager.registerNetworkCallback(request, networkCallback)
                true
            } else {
                false
            }
        }.getOrDefault(false)

        onDispose {
            disposed = true
            mainHandler.removeCallbacksAndMessages(null)
            if (wakeRegistered) {
                runCatching { context.unregisterReceiver(wakeReceiver) }
            }
            if (networkRegistered) {
                runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
            }
        }
    }

    LaunchedEffect(lifecycleOwner, settings.showWeatherWidget) {
        if (!settings.showWeatherWidget) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(WeatherRepository.STALE_MS)
                requestWeatherCheck()
            }
        }
    }

    LaunchedEffect(isDefaultHome, hasAutoPrompted) {
        if (!isDefaultHome && !hasAutoPrompted) {
            hasAutoPrompted = true
            requestDefaultHome(false)
        }
    }

    // Once Default Home is settled, prompt once for coarse location so the Home screen weather
    // widget and Minimal Weather automatically detect the phone's real city.
    LaunchedEffect(isDefaultHome, settings.showWeatherWidget) {
        if (isDefaultHome &&
            settings.showWeatherWidget &&
            !WeatherRepository.hasLocationPermission(context) &&
            !WeatherRepository.hasPromptedLocationPermission(context)
        ) {
            WeatherRepository.markLocationPermissionPrompted(context)
            runCatching {
                homeLocationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.ACCESS_FINE_LOCATION
                    )
                )
            }
        }
    }

    LaunchedEffect(isDefaultHome, effectiveDarkTheme) {
        if (isDefaultHome) {
            LauncherWallpaperSync.syncIfNeeded(context, effectiveDarkTheme)
        }
    }

    LaunchedEffect(launchingApp) {
        if (launchingApp != null) {
            delay(500L)
            launchingApp = null
        }
    }

    LaunchedEffect(settings.showWeatherWidget) {
        if (!settings.showWeatherWidget) return@LaunchedEffect
        requestWeatherCheck()
        while (true) {
            val forceRefresh = weatherRefreshSignal.awaitNext()
            val currentCached = (weatherState as? WeatherUiState.Ready)?.snapshot
                ?: WeatherRepository.loadCached(context)

            if (!forceRefresh) {
                if (!lastFetchFailed && currentCached != null && !WeatherRepository.isStale(currentCached)) {
                    weatherState = WeatherUiState.Ready(currentCached, isRefreshing = false)
                    continue
                }
                val nowElapsed = SystemClock.elapsedRealtime()
                if (lastFetchFailed &&
                    lastFailedAtElapsedMs > 0L &&
                    nowElapsed - lastFailedAtElapsedMs < WeatherRepository.FAILURE_RETRY_COOLDOWN_MS
                ) {
                    continue
                }
            }

            weatherState = if (currentCached != null) {
                WeatherUiState.Ready(currentCached, isRefreshing = true)
            } else {
                WeatherUiState.Loading
            }

            val fresh = WeatherRepository.fetchLiveWeather(context)
            if (!showWeather) {
                if (fresh != null) {
                    lastFetchFailed = false
                    lastFailedAtElapsedMs = 0L
                    weatherState = WeatherUiState.Ready(fresh, isRefreshing = false)
                } else {
                    lastFetchFailed = true
                    lastFailedAtElapsedMs = SystemClock.elapsedRealtime()
                    weatherState = if (currentCached != null) {
                        WeatherUiState.Ready(currentCached, isRefreshing = false)
                    } else {
                        WeatherUiState.Unavailable
                    }
                }
            }
        }
    }

    val effectiveEntranceTrigger = if (effectiveReducedMotion) 0 else entranceTrigger
    val hasActiveOverlay = showCalculator || showContacts || showWeather || showCalendar
    val isHomeActive = isScreenResumed && !hasActiveOverlay

    // Staging principle: subtly recede the Home screen as a built-in app lifts into view.
    val homeDepthProgress = animateFloatAsState(
        targetValue = if (hasActiveOverlay) 1f else 0f,
        animationSpec = if (effectiveReducedMotion) {
            tween(durationMillis = 0)
        } else {
            tween(durationMillis = MotionTokens.OVERLAY_ENTER_MS, easing = MotionTokens.EmphasizedDecel)
        },
        label = "homeOverlayStaging"
    )

    Box(modifier = modifier.fillMaxSize()) {
        MinimalLauncherContent(
            timeText = "",
            dateText = "",
            clockSlot = { slotModifier, progressProvider ->
                LiveClockHeaderSlot(
                    settings = settings,
                    reducedMotion = effectiveReducedMotion,
                    isResumed = isHomeActive,
                    entranceProgressProvider = progressProvider,
                    onClick = onClockClick,
                    onLongClick = onOpenCustomize,
                    modifier = slotModifier
                )
            },
            batterySlot = if (settings.showBatteryIndicator) {
                { LiveBatteryReadout() }
            } else {
                null
            },
            clockSize = settings.clockSize,
            reducedMotion = effectiveReducedMotion,
            animateLiveIndicators = isHomeActive,
            apps = visibleApps,
            formatAppLabel = formatAppLabel,
            iconStyle = settings.iconStyle,
            appLayout = settings.appLayout,
            appAlignment = settings.appAlignment,
            rowSpacing = settings.rowSpacing,
            showDividers = settings.showDividers,
            showRowArrows = settings.showRowArrows,
            showFlashlight = settings.showFlashlightButton && flashlightState.isAvailable,
            flashlightOn = flashlightState.isOn,
            onToggleFlashlight = toggleFlashlight,
            isDefaultHome = isDefaultHome,
            onRequestDefaultHome = onManualDefaultHome,
            snackbarHostState = snackbarHostState,
            scrollState = scrollState,
            entranceTrigger = effectiveEntranceTrigger,
            launchingApp = launchingApp,
            shakeEvent = shakeEvent,
            weatherState = if (settings.showWeatherWidget) weatherState else null,
            formatTemperature = formatTemperature,
            onWeatherWidgetClick = onWeatherWidgetClick,
            onWeatherWidgetLongClick = onWeatherWidgetLongClick,
            onAppLongClick = onAppLongClick,
            onOpenCustomize = onOpenCustomize,
            swipeLeftAction = settings.swipeLeftAction,
            swipeRightAction = settings.swipeRightAction,
            onSwipeThresholdCrossed = onSwipeThresholdCrossed,
            onSwipeLeft = onSwipeLeft,
            onSwipeRight = onSwipeRight,
            showContactsWidget = settings.showContactsWidget,
            maxWidgetContacts = settings.maxWidgetContacts,
            contacts = speedDialContacts,
            onCallContact = callContact,
            onMessageContact = messageContact,
            onManageContacts = onManageContacts,
            onAppClick = {},
            onAppClickWithBounds = launchAppAction,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val d = homeDepthProgress.value
                    val s = 1f - 0.032f * d
                    scaleX = s
                    scaleY = s
                    alpha = 1f - 0.42f * d
                }
                .then(if (hasActiveOverlay) Modifier.clearAndSetSemantics {} else Modifier)
        )

        AnimatedVisibility(
            visible = showCalculator,
            enter = MotionTokens.overlayEnter(effectiveReducedMotion),
            exit = MotionTokens.overlayExit(effectiveReducedMotion),
            modifier = Modifier.fillMaxSize()
        ) {
            MinimalCalculatorScreen(
                state = calculatorState,
                onStateChange = { calculatorState = it },
                onTransformState = { transform -> calculatorState = transform(calculatorState) },
                hapticFeedback = settings.hapticFeedback,
                reducedMotion = effectiveReducedMotion,
                onClose = { showCalculator = false },
                modifier = Modifier.fillMaxSize()
            )
        }

        AnimatedVisibility(
            visible = showContacts,
            enter = MotionTokens.overlayEnter(effectiveReducedMotion),
            exit = MotionTokens.overlayExit(effectiveReducedMotion),
            modifier = Modifier.fillMaxSize()
        ) {
            MinimalContactsScreen(
                speedDialContacts = speedDialContacts,
                hapticFeedback = settings.hapticFeedback,
                reducedMotion = effectiveReducedMotion,
                startInNewContact = contactsStartInNew,
                onCallNumber = callPhoneNumber,
                onMessageNumber = messagePhoneNumber,
                onTogglePinToHome = togglePinToHome,
                onOpenSystemContacts = {
                    if (canLaunchNow()) {
                        if (!onLaunchApp(LauncherApp.CONTACTS, null)) {
                            showSnackbar(
                                resources.getString(
                                    R.string.app_not_available,
                                    resources.getString(R.string.app_contacts)
                                )
                            )
                        }
                    }
                },
                onClose = {
                    showContacts = false
                    contactsStartInNew = false
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        AnimatedVisibility(
            visible = showWeather,
            enter = MotionTokens.overlayEnter(effectiveReducedMotion),
            exit = MotionTokens.overlayExit(effectiveReducedMotion),
            modifier = Modifier.fillMaxSize()
        ) {
            val use24HourWeather = settings.resolve24HourFormat(systemIs24Hour)
            MinimalWeatherScreen(
                tempUnit = settings.tempUnit,
                use24Hour = use24HourWeather,
                hapticFeedback = settings.hapticFeedback,
                reducedMotion = effectiveReducedMotion,
                onToggleTempUnit = {
                    val nextUnit = if (settings.tempUnit == TempUnit.CELSIUS) {
                        TempUnit.FAHRENHEIT
                    } else {
                        TempUnit.CELSIUS
                    }
                    onUpdateSettings(settings.copy(tempUnit = nextUnit))
                },
                onSnapshotUpdated = { snapshot ->
                    lastFetchFailed = false
                    lastFailedAtElapsedMs = 0L
                    weatherState = WeatherUiState.Ready(snapshot, isRefreshing = false)
                },
                onOpenExternalWeather = {
                    if (canLaunchNow()) {
                        if (!onLaunchApp(LauncherApp.WEATHER, null)) {
                            showSnackbar(
                                resources.getString(
                                    R.string.app_not_available,
                                    resources.getString(R.string.app_weather)
                                )
                            )
                        }
                    }
                },
                onClose = { showWeather = false },
                modifier = Modifier.fillMaxSize()
            )
        }

        AnimatedVisibility(
            visible = showCalendar,
            enter = MotionTokens.overlayEnter(effectiveReducedMotion),
            exit = MotionTokens.overlayExit(effectiveReducedMotion),
            modifier = Modifier.fillMaxSize()
        ) {
            val use24HourCalendar = settings.resolve24HourFormat(systemIs24Hour)
            MinimalCalendarScreen(
                use24Hour = use24HourCalendar,
                hapticFeedback = settings.hapticFeedback,
                reducedMotion = effectiveReducedMotion,
                startInNewEvent = calendarStartInNew,
                onOpenLocationInMaps = { query ->
                    if (canLaunchNow()) {
                        if (!AppLauncher.launchMapsQuery(context, query)) {
                            showSnackbar(
                                resources.getString(
                                    R.string.app_not_available,
                                    resources.getString(R.string.app_maps)
                                )
                            )
                        }
                    }
                },
                onOpenSystemCalendar = {
                    if (canLaunchNow()) {
                        if (!onLaunchApp(LauncherApp.CALENDAR, null)) {
                            showSnackbar(
                                resources.getString(
                                    R.string.app_not_available,
                                    resources.getString(R.string.app_calendar)
                                )
                            )
                        }
                    }
                },
                onClose = {
                    showCalendar = false
                    calendarStartInNew = false
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    val activeShortcutApp = shortcutSheetApp
    if (activeShortcutApp != null) {
        val runShortcutLaunch: (LauncherApp, () -> Boolean) -> Unit = { targetApp, launcher ->
            shortcutSheetAppName = null
            if (canLaunchNow()) {
                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                if (!launcher()) {
                    val label = resources.getString(targetApp.labelRes)
                    showSnackbar(resources.getString(R.string.app_not_available, label))
                }
            }
        }

        AppShortcutsSheet(
            app = activeShortcutApp,
            settings = settings,
            contacts = speedDialContacts,
            flashlightAvailable = flashlightState.isAvailable,
            flashlightOn = flashlightState.isOn,
            onDismiss = { shortcutSheetAppName = null },
            onOpenApp = {
                shortcutSheetAppName = null
                launchAppAction(activeShortcutApp, null)
            },
            onOpenSystemCalculator = {
                runShortcutLaunch(LauncherApp.CALCULATOR) {
                    onLaunchApp(LauncherApp.CALCULATOR, null)
                }
            },
            onOpenSystemContacts = {
                runShortcutLaunch(LauncherApp.CONTACTS) {
                    onLaunchApp(LauncherApp.CONTACTS, null)
                }
            },
            onOpenSystemWeather = {
                runShortcutLaunch(LauncherApp.WEATHER) {
                    onLaunchApp(LauncherApp.WEATHER, null)
                }
            },
            onOpenSystemCalendar = {
                runShortcutLaunch(LauncherApp.CALENDAR) {
                    onLaunchApp(LauncherApp.CALENDAR, null)
                }
            },
            onNewMessage = {
                runShortcutLaunch(LauncherApp.TEXT_MESSAGES) {
                    AppLauncher.launchNewMessage(context)
                }
            },
            onOpenKeypad = {
                runShortcutLaunch(LauncherApp.PHONE) {
                    AppLauncher.launchDialKeypad(context)
                }
            },
            onNewContact = {
                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                shortcutSheetAppName = null
                showCalculator = false
                showWeather = false
                showCalendar = false
                calendarStartInNew = false
                contactsStartInNew = true
                showContacts = true
            },
            onMapsSearch = { query ->
                runShortcutLaunch(LauncherApp.MAPS) {
                    AppLauncher.launchMapsQuery(context, query)
                }
            },
            onTakePhoto = {
                shortcutSheetAppName = null
                launchAppAction(LauncherApp.CAMERA, null)
            },
            onRecordVideo = {
                runShortcutLaunch(LauncherApp.CAMERA) {
                    AppLauncher.launchVideoCamera(context)
                }
            },
            onToggleFlashlight = {
                toggleFlashlight()
            },
            onNewCalendarEvent = {
                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                shortcutSheetAppName = null
                showCalculator = false
                showContacts = false
                contactsStartInNew = false
                showWeather = false
                calendarStartInNew = true
                showCalendar = true
            },
            onOpenCalendarToday = {
                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                shortcutSheetAppName = null
                showCalculator = false
                showContacts = false
                contactsStartInNew = false
                showWeather = false
                calendarStartInNew = false
                showCalendar = true
            },
            onRefreshWeather = {
                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                shortcutSheetAppName = null
                requestForceWeatherRefresh()
            },
            onToggleTempUnit = {
                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                val nextUnit = if (settings.tempUnit == TempUnit.CELSIUS) {
                    TempUnit.FAHRENHEIT
                } else {
                    TempUnit.CELSIUS
                }
                onUpdateSettings(settings.copy(tempUnit = nextUnit))
                shortcutSheetAppName = null
            },
            onCallContact = { contact ->
                shortcutSheetAppName = null
                callContact(contact)
            },
            onMessageContact = { contact ->
                shortcutSheetAppName = null
                messageContact(contact)
            },
            onOpenSpeedDial = { mode ->
                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                shortcutSheetAppName = null
                speedDialSheetModeName = mode.name
            },
            onMoveToTop = {
                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                onUpdateSettings(settings.withAppMovedToTop(activeShortcutApp))
                shortcutSheetAppName = null
            },
            onRenameApp = { newLabel ->
                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                onUpdateSettings(settings.withCustomAppLabel(activeShortcutApp, newLabel))
            },
            onHideApp = {
                triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
                onUpdateSettings(settings.withAppVisibilityToggled(activeShortcutApp))
                shortcutSheetAppName = null
            }
        )
    }

    val activeSpeedDialMode = speedDialSheetMode
    if (activeSpeedDialMode != null) {
        SpeedDialSheet(
            mode = activeSpeedDialMode,
            contacts = speedDialContacts,
            onDismiss = { speedDialSheetModeName = null },
            onMessageContact = { contact ->
                speedDialSheetModeName = null
                messageContact(contact)
            },
            onCallContact = { contact ->
                speedDialSheetModeName = null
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
                        resources.getString(
                            R.string.speed_dial_contact_unavailable,
                            resources.getString(R.string.app_contacts)
                        )
                    )
                } catch (_: SecurityException) {
                    showSnackbar(
                        resources.getString(
                            R.string.speed_dial_contact_unavailable,
                            resources.getString(R.string.app_contacts)
                        )
                    )
                } catch (_: IllegalStateException) {
                    // Activity launcher not in a launchable state.
                } catch (_: RuntimeException) {
                    showSnackbar(
                        resources.getString(
                            R.string.speed_dial_contact_unavailable,
                            resources.getString(R.string.app_contacts)
                        )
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
            },
            onMoveContact = { contact, delta ->
                val updated = SpeedDialRepository.moveContact(speedDialContacts, contact.id, delta)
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
                speedDialSheetModeName = SpeedDialMode.MESSAGES.name
            },
            onResetDefaults = {
                onUpdateSettings(LauncherSettings())
            },
            onDismiss = { showCustomizationSheet = false }
        )
    }
}

/**
 * Isolated clock + alarm scope so 1-second/1-minute clock ticks only recompose
 * [ClockHeader] and never recompose the top bar, weather, contacts, or app list.
 */
@Composable
private fun LiveClockHeaderSlot(
    settings: LauncherSettings,
    reducedMotion: Boolean,
    isResumed: Boolean,
    entranceProgressProvider: () -> Float,
    onClick: (Rect?) -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val resources = LocalResources.current
    val systemClock = rememberSystemClockState(showSeconds = settings.showClockSeconds)
    val effective24Hour = settings.resolve24HourFormat(systemClock.is24HourFormat)
    val activeZoneId = remember(systemClock.timeZoneId) {
        runCatching { ZoneId.of(systemClock.timeZoneId) }.getOrElse { ZoneId.systemDefault() }
    }
    val clockDisplay = remember(
        systemClock,
        effective24Hour,
        activeZoneId,
        settings.showClockSeconds,
        settings.showAmPm,
        settings.dateStyle
    ) {
        formatClockDisplay(
            timeMillis = systemClock.timeMillis,
            use24Hour = effective24Hour,
            showSeconds = settings.showClockSeconds,
            showAmPm = settings.showAmPm,
            dateStyle = settings.dateStyle,
            zoneId = activeZoneId
        )
    }
    val nextAlarmMillis = rememberNextAlarmMillis(enabled = settings.showNextAlarm)
    val nextAlarmText = remember(nextAlarmMillis, effective24Hour, activeZoneId, resources) {
        nextAlarmMillis?.let { millis ->
            resources.getString(
                R.string.next_alarm_label,
                formatNextAlarmText(
                    triggerMillis = millis,
                    use24Hour = effective24Hour,
                    zoneId = activeZoneId
                )
            )
        }
    }

    ClockHeader(
        timeText = clockDisplay.timeText,
        dateText = clockDisplay.dateText,
        amPmText = clockDisplay.amPmText,
        alarmText = nextAlarmText,
        clockSize = settings.clockSize,
        animateColon = isResumed && !reducedMotion && !settings.showClockSeconds,
        reducedMotion = reducedMotion,
        entranceProgressProvider = entranceProgressProvider,
        modifier = modifier,
        onClick = onClick,
        onLongClick = onLongClick
    )
}

/**
 * Isolated battery scope so ACTION_BATTERY_CHANGED updates never recompose the rest of Home.
 */
@Composable
private fun LiveBatteryReadout() {
    val batteryStatus = rememberBatteryStatus(enabled = true)
    val label = batteryStatus?.formatLabel() ?: return
    Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        softWrap = false
    )
}

private fun buildClipRevealOptions(view: View, bounds: Rect?): Bundle? {
    val rect = bounds ?: return null
    if (!view.isAttachedToWindow || view.width <= 0 || view.height <= 0) return null
    if (!rect.left.isFinite() || !rect.top.isFinite() ||
        !rect.width.isFinite() || !rect.height.isFinite() ||
        rect.width <= 0f || rect.height <= 0f
    ) {
        return null
    }
    return runCatching {
        val startX = rect.left.roundToInt().coerceIn(0, (view.width - 1).coerceAtLeast(0))
        val startY = rect.top.roundToInt().coerceIn(0, (view.height - 1).coerceAtLeast(0))
        val width = rect.width.roundToInt().coerceIn(1, view.width)
        val height = rect.height.roundToInt().coerceIn(1, view.height)
        ActivityOptions.makeClipRevealAnimation(view, startX, startY, width, height).toBundle()
    }.getOrNull()
}

@Composable
fun MinimalLauncherContent(
    timeText: String,
    dateText: String,
    apps: List<LauncherApp>,
    onAppClick: (LauncherApp) -> Unit,
    modifier: Modifier = Modifier,
    amPmText: String? = null,
    alarmText: String? = null,
    clockSlot: (@Composable (Modifier, () -> Float) -> Unit)? = null,
    batterySlot: (@Composable () -> Unit)? = null,
    clockSize: ClockSizePreference = ClockSizePreference.NORMAL,
    animateClockColon: Boolean = false,
    reducedMotion: Boolean = false,
    animateLiveIndicators: Boolean = false,
    formatAppLabel: (LauncherApp, String) -> String = { _, defaultLabel -> defaultLabel },
    iconStyle: IconStylePreference = IconStylePreference.BOXED,
    appLayout: AppLayoutPreference = AppLayoutPreference.LIST,
    appAlignment: AppAlignmentPreference = AppAlignmentPreference.LEFT,
    rowSpacing: RowSpacingPreference = RowSpacingPreference.NORMAL,
    showDividers: Boolean = true,
    showRowArrows: Boolean = true,
    showFlashlight: Boolean = false,
    flashlightOn: Boolean = false,
    onToggleFlashlight: () -> Unit = {},
    batteryLabel: String? = null,
    isDefaultHome: Boolean = true,
    onRequestDefaultHome: () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    scrollState: ScrollState = rememberScrollState(),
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
    swipeLeftAction: SwipeAction = SwipeAction.NONE,
    swipeRightAction: SwipeAction = SwipeAction.NONE,
    onSwipeThresholdCrossed: () -> Unit = {},
    onSwipeLeft: (() -> Unit)? = null,
    onSwipeRight: (() -> Unit)? = null,
    onAppClickWithBounds: ((LauncherApp, Rect?) -> Unit)? = null
) {
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 72.dp.toPx() }
    val maxSwipePreviewPx = with(density) { 116.dp.toPx() }
    val currentSwipeLeft by rememberUpdatedState(onSwipeLeft)
    val currentSwipeRight by rememberUpdatedState(onSwipeRight)
    val currentThresholdHaptic by rememberUpdatedState(onSwipeThresholdCrossed)
    val hasHorizontalSwipe = onSwipeLeft != null || onSwipeRight != null

    val swipeDragPx = remember { mutableFloatStateOf(0f) }
    val swipeResetJob = remember { arrayOfNulls<Job>(1) }
    val swipeScope = rememberCoroutineScope()

    // Reset horizontal swipe preview if screen is backgrounded mid-drag (e.g., incoming call).
    LaunchedEffect(animateLiveIndicators) {
        if (!animateLiveIndicators && swipeDragPx.floatValue != 0f) {
            swipeResetJob[0]?.cancel()
            swipeDragPx.floatValue = 0f
        }
    }

    // Single master Animatable driving clock, weather, dividers, contacts, and all app rows in 1 coroutine.
    val homeReturnProgress = remember { Animatable(1f) }
    LaunchedEffect(entranceTrigger) {
        if (entranceTrigger == 0) {
            homeReturnProgress.snapTo(1f)
        } else {
            homeReturnProgress.snapTo(0f)
            homeReturnProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 240, easing = ExpoOutEasing)
            )
        }
    }

    val resolvedAppClick: (LauncherApp, Rect?) -> Unit = remember(onAppClickWithBounds, onAppClick) {
        { app, bounds ->
            if (onAppClickWithBounds != null) {
                onAppClickWithBounds(app, bounds)
            } else {
                onAppClick(app)
            }
        }
    }

    val swipeModifier = if (hasHorizontalSwipe) {
        Modifier.pointerInput(swipeThresholdPx, maxSwipePreviewPx) {
            var rawDragX = 0f
            var lastEffectiveDrag = 0f
            var crossedThreshold = false

            fun animateSwipeBackToZero() {
                val startValue = swipeDragPx.floatValue
                swipeResetJob[0]?.cancel()
                if (abs(startValue) < 0.5f) {
                    swipeDragPx.floatValue = 0f
                    return
                }
                swipeResetJob[0] = swipeScope.launch {
                    val anim = Animatable(startValue)
                    anim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    ) {
                        swipeDragPx.floatValue = value
                    }
                    swipeDragPx.floatValue = 0f
                }
            }

            detectHorizontalDragGestures(
                onDragStart = {
                    swipeResetJob[0]?.cancel()
                    rawDragX = 0f
                    lastEffectiveDrag = 0f
                    crossedThreshold = false
                },
                onHorizontalDrag = { _, dragAmount ->
                    rawDragX += dragAmount
                    val effectiveDrag = when {
                        rawDragX < 0f && currentSwipeLeft != null -> rawDragX.coerceAtLeast(-maxSwipePreviewPx)
                        rawDragX > 0f && currentSwipeRight != null -> rawDragX.coerceAtMost(maxSwipePreviewPx)
                        else -> 0f
                    }
                    lastEffectiveDrag = effectiveDrag
                    val nowCrossed = abs(effectiveDrag) >= swipeThresholdPx
                    if (nowCrossed && !crossedThreshold) {
                        crossedThreshold = true
                        currentThresholdHaptic()
                    } else if (!nowCrossed && crossedThreshold) {
                        crossedThreshold = false
                    }
                    swipeDragPx.floatValue = effectiveDrag
                },
                onDragCancel = {
                    rawDragX = 0f
                    lastEffectiveDrag = 0f
                    crossedThreshold = false
                    animateSwipeBackToZero()
                },
                onDragEnd = {
                    val finalDrag = lastEffectiveDrag
                    val triggeredLeft = finalDrag <= -swipeThresholdPx && currentSwipeLeft != null
                    val triggeredRight = finalDrag >= swipeThresholdPx && currentSwipeRight != null
                    rawDragX = 0f
                    lastEffectiveDrag = 0f
                    crossedThreshold = false
                    animateSwipeBackToZero()
                    if (triggeredLeft) {
                        currentSwipeLeft?.invoke()
                    } else if (triggeredRight) {
                        currentSwipeRight?.invoke()
                    }
                }
            )
        }
    } else {
        Modifier
    }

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
                .padding(innerPadding)
                .then(swipeModifier),
            contentAlignment = Alignment.TopCenter
        ) {
            val showTopUtilityStrip =
                showFlashlight || batterySlot != null || batteryLabel != null || onOpenCustomize != null

            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 28.dp)
                    .padding(top = 8.dp, bottom = 16.dp)
            ) {
                if (showTopUtilityStrip) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (showFlashlight) {
                                FlashlightToggleButton(
                                    isOn = flashlightOn,
                                    reducedMotion = reducedMotion,
                                    onClick = onToggleFlashlight
                                )
                            }
                            if (batterySlot != null) {
                                batterySlot()
                            } else if (batteryLabel != null) {
                                Text(
                                    text = batteryLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        if (onOpenCustomize != null) {
                            CustomizeGearButton(
                                reducedMotion = reducedMotion,
                                onClick = onOpenCustomize
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                } else {
                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (!isDefaultHome) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clickable(role = Role.Button, onClick = onRequestDefaultHome)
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
                    Spacer(modifier = Modifier.height(6.dp))
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    val clockModifier = if (weatherState != null) {
                        Modifier
                            .weight(1f, fill = false)
                            .fillMaxHeight()
                    } else {
                        Modifier.fillMaxHeight()
                    }
                    if (clockSlot != null) {
                        clockSlot(clockModifier) { homeReturnProgress.value }
                    } else {
                        ClockHeader(
                            timeText = timeText,
                            dateText = dateText,
                            amPmText = amPmText,
                            alarmText = alarmText,
                            clockSize = clockSize,
                            animateColon = animateClockColon,
                            reducedMotion = reducedMotion,
                            entranceProgressProvider = { homeReturnProgress.value },
                            modifier = clockModifier,
                            onClick = onClockClick,
                            onLongClick = onOpenCustomize
                        )
                    }

                    if (weatherState != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        WeatherHeaderWidget(
                            weatherState = weatherState,
                            reducedMotion = reducedMotion,
                            animatePulse = animateLiveIndicators,
                            entranceProgressProvider = { homeReturnProgress.value },
                            formatTemperature = formatTemperature,
                            onClick = onWeatherWidgetClick,
                            onLongClick = onWeatherWidgetLongClick,
                            modifier = Modifier.fillMaxHeight()
                        )
                    }
                }

                if (showContactsWidget) {
                    Spacer(modifier = Modifier.height(14.dp))
                    MainContactsWidget(
                        contacts = contacts,
                        maxDisplayed = maxWidgetContacts,
                        reducedMotion = reducedMotion,
                        entranceProgressProvider = { homeReturnProgress.value },
                        onCallContact = onCallContact,
                        onMessageContact = onMessageContact,
                        onManageContacts = onManageContacts
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                when (appLayout) {
                    AppLayoutPreference.LIST -> {
                        val totalItems = apps.size.coerceAtLeast(1)
                        val totalDividers = totalItems + 1
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (showDividers) {
                                ArchitecturalHairlineDivider(
                                    progressProvider = {
                                        staggeredSweep(homeReturnProgress.value, 0, totalDividers)
                                    }
                                )
                            }
                            apps.forEachIndexed { index, app ->
                                key(app) {
                                    val defaultLabel = stringResource(id = app.labelRes)
                                    val displayLabel = formatAppLabel(app, defaultLabel)
                                    val isLaunchingThis = launchingApp == app
                                    val isOtherLaunching = launchingApp != null && !isLaunchingThis
                                    val rowShakeTrigger = if (shakeEvent?.first == app) shakeEvent.second else 0

                                    LauncherAppRow(
                                        app = app,
                                        label = displayLabel,
                                        iconStyle = iconStyle,
                                        alignment = appAlignment,
                                        rowSpacing = rowSpacing,
                                        showRowArrow = showRowArrows && appAlignment != AppAlignmentPreference.CENTER,
                                        reducedMotion = reducedMotion,
                                        entranceProgressProvider = {
                                            staggeredRowEntrance(homeReturnProgress.value, index, totalItems)
                                        },
                                        isLaunching = isLaunchingThis,
                                        isReceded = isOtherLaunching,
                                        shakeTrigger = rowShakeTrigger,
                                        onAppClick = resolvedAppClick,
                                        onAppLongClick = onAppLongClick
                                    )
                                    if (showDividers) {
                                        ArchitecturalHairlineDivider(
                                            progressProvider = {
                                                staggeredSweep(homeReturnProgress.value, index + 1, totalDividers)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    AppLayoutPreference.GRID_TWO_COLUMN -> {
                        val totalItems = apps.size.coerceAtLeast(1)
                        val rows = remember(apps) { apps.chunked(2) }
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rows.forEachIndexed { rowIndex, pair ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Min),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    pair.forEachIndexed { colIndex, app ->
                                        key(app) {
                                            val index = rowIndex * 2 + colIndex
                                            val defaultLabel = stringResource(id = app.labelRes)
                                            val displayLabel = formatAppLabel(app, defaultLabel)
                                            val isLaunchingThis = launchingApp == app
                                            val isOtherLaunching = launchingApp != null && !isLaunchingThis
                                            val tileShakeTrigger =
                                                if (shakeEvent?.first == app) shakeEvent.second else 0

                                            LauncherAppGridTile(
                                                app = app,
                                                label = displayLabel,
                                                iconStyle = iconStyle,
                                                rowSpacing = rowSpacing,
                                                showBorder = showDividers,
                                                reducedMotion = reducedMotion,
                                                entranceProgressProvider = {
                                                    staggeredRowEntrance(homeReturnProgress.value, index, totalItems)
                                                },
                                                isLaunching = isLaunchingThis,
                                                isReceded = isOtherLaunching,
                                                shakeTrigger = tileShakeTrigger,
                                                onAppClick = resolvedAppClick,
                                                onAppLongClick = onAppLongClick,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                            )
                                        }
                                    }
                                    if (pair.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (hasHorizontalSwipe) {
                SwipeEdgeOverlay(
                    dragPxProvider = { swipeDragPx.floatValue },
                    swipeThresholdPx = swipeThresholdPx,
                    swipeLeftAction = swipeLeftAction,
                    swipeRightAction = swipeRightAction,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

private fun staggeredSweep(master: Float, index: Int, total: Int): Float {
    if (master >= 0.999f) return 1f
    val staggerWindow = 0.35f
    val start = if (total > 1) (index.toFloat() / (total - 1)) * staggerWindow else 0f
    return ((master - start) / (1f - staggerWindow)).coerceIn(0.25f, 1f)
}

private fun staggeredRowEntrance(master: Float, index: Int, total: Int): Float {
    if (master >= 0.999f) return 1f
    val staggerWindow = 0.30f
    val start = if (total > 1) (index.toFloat() / (total - 1)) * staggerWindow else 0f
    return ((master - start) / (1f - staggerWindow)).coerceIn(0f, 1f)
}

@Composable
private fun ArchitecturalHairlineDivider(
    progressProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    HorizontalDivider(
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outline,
        modifier = modifier.graphicsLayer {
            scaleX = progressProvider()
            transformOrigin = TransformOrigin(0f, 0.5f)
        }
    )
}

/**
 * Isolated swipe overlay so continuous horizontal drag updates only run in GPU
 * [graphicsLayer] and never recompose [MinimalLauncherContent].
 */
@Composable
private fun SwipeEdgeOverlay(
    dragPxProvider: () -> Float,
    swipeThresholdPx: Float,
    swipeLeftAction: SwipeAction,
    swipeRightAction: SwipeAction,
    modifier: Modifier = Modifier
) {
    val isVisible by remember { derivedStateOf { abs(dragPxProvider()) > 6f } }
    if (!isVisible) return

    val isSwipingLeft by remember { derivedStateOf { dragPxProvider() < 0f } }
    val armed by remember(swipeThresholdPx) {
        derivedStateOf { abs(dragPxProvider()) >= swipeThresholdPx }
    }
    val activeAction = if (isSwipingLeft) swipeLeftAction else swipeRightAction
    if (activeAction == SwipeAction.NONE) return

    Box(modifier = modifier) {
        SwipeEdgeIndicator(
            action = activeAction,
            progressProvider = { (abs(dragPxProvider()) / swipeThresholdPx).coerceIn(0f, 1f) },
            armed = armed,
            fromRightEdge = isSwipingLeft,
            modifier = Modifier
                .align(if (isSwipingLeft) Alignment.CenterEnd else Alignment.CenterStart)
                .padding(horizontal = 16.dp)
        )
    }
}

@Composable
private fun SwipeEdgeIndicator(
    action: SwipeAction,
    progressProvider: () -> Float,
    armed: Boolean,
    fromRightEdge: Boolean,
    modifier: Modifier = Modifier
) {
    val labelRes = when (action) {
        SwipeAction.NONE -> return
        SwipeAction.CAMERA -> R.string.option_swipe_camera
        SwipeAction.PHONE -> R.string.option_swipe_phone
        SwipeAction.TEXT_MESSAGES -> R.string.option_swipe_messages
        SwipeAction.CONTACTS -> R.string.option_swipe_contacts
        SwipeAction.FLASHLIGHT -> R.string.option_swipe_flashlight
        SwipeAction.CUSTOMIZE -> R.string.option_swipe_customize
    }
    val iconRes = when (action) {
        SwipeAction.NONE -> return
        SwipeAction.CAMERA -> R.drawable.ic_boring_camera
        SwipeAction.PHONE -> R.drawable.ic_boring_phone
        SwipeAction.TEXT_MESSAGES -> R.drawable.ic_boring_messages
        SwipeAction.CONTACTS -> R.drawable.ic_boring_contacts
        SwipeAction.FLASHLIGHT -> R.drawable.ic_boring_flashlight
        SwipeAction.CUSTOMIZE -> R.drawable.ic_boring_settings
    }
    val fgColor = MaterialTheme.colorScheme.onBackground
    val bgColor = MaterialTheme.colorScheme.background
    val containerColor = if (armed) fgColor else bgColor
    val contentColor = if (armed) bgColor else fgColor
    val slidePx = with(LocalDensity.current) { 24.dp.toPx() }

    Row(
        modifier = modifier
            .graphicsLayer {
                val p = progressProvider()
                alpha = p
                val offset = (1f - p) * slidePx
                translationX = if (fromRightEdge) offset else -offset
                val s = 0.92f + 0.08f * p
                scaleX = s
                scaleY = s
            }
            .background(containerColor)
            .border(1.dp, fgColor, RoundedCornerShape(0.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(contentColor),
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = stringResource(id = labelRes),
            style = MaterialTheme.typography.bodySmall,
            color = contentColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun TintedIconImage(
    iconRes: Int,
    contentDescription: String?,
    fromColor: Color,
    toColor: Color,
    progressState: State<Float>,
    modifier: Modifier = Modifier
) {
    Image(
        painter = painterResource(id = iconRes),
        contentDescription = contentDescription,
        colorFilter = ColorFilter.tint(lerp(fromColor, toColor, progressState.value)),
        modifier = modifier
    )
}

@Composable
private fun FlashlightToggleButton(
    isOn: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val activeState = animateFloatAsState(
        targetValue = if (isOn || isPressed) 1f else 0f,
        animationSpec = if (reducedMotion) {
            tween(durationMillis = 0)
        } else {
            tween(durationMillis = 100, easing = FastOutSlowInEasing)
        },
        label = "flashlightActive"
    )
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1f,
        animationSpec = if (reducedMotion) {
            tween(durationMillis = 0)
        } else {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            )
        },
        label = "flashlightScale"
    )

    val bgColor = MaterialTheme.colorScheme.background
    val fgColor = MaterialTheme.colorScheme.onBackground
    val outlineColor = MaterialTheme.colorScheme.outline
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val description = stringResource(
        id = if (isOn) R.string.flashlight_on else R.string.flashlight_off
    )
    val stateLabel = stringResource(id = if (isOn) R.string.option_on else R.string.option_off)

    Box(
        modifier = modifier
            .size(44.dp)
            .graphicsLayer {
                val s = pressScaleState.value
                scaleX = s
                scaleY = s
            }
            .drawBehind {
                val p = activeState.value
                drawRect(color = lerp(bgColor, fgColor, p))
                val strokePx = 1.dp.toPx()
                val half = strokePx / 2f
                drawRect(
                    color = lerp(outlineColor, fgColor, p),
                    topLeft = Offset(half, half),
                    size = Size(size.width - strokePx, size.height - strokePx),
                    style = Stroke(width = strokePx)
                )
            }
            .semantics { stateDescription = stateLabel }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(10.dp),
        contentAlignment = Alignment.Center
    ) {
        TintedIconImage(
            iconRes = R.drawable.ic_boring_flashlight,
            contentDescription = description,
            fromColor = mutedColor,
            toColor = bgColor,
            progressState = activeState,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun CustomizeGearButton(
    reducedMotion: Boolean,
    onClick: () -> Unit,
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
        label = "customizeGearPress"
    )

    val bgColor = MaterialTheme.colorScheme.background
    val fgColor = MaterialTheme.colorScheme.onBackground
    val outlineColor = MaterialTheme.colorScheme.outline
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .size(44.dp)
            .graphicsLayer {
                val s = 1f - 0.08f * pressState.value
                scaleX = s
                scaleY = s
            }
            .drawBehind {
                val p = pressState.value
                drawRect(color = lerp(bgColor, fgColor, p))
                val strokePx = 1.dp.toPx()
                val half = strokePx / 2f
                drawRect(
                    color = lerp(outlineColor, fgColor, p),
                    topLeft = Offset(half, half),
                    size = Size(size.width - strokePx, size.height - strokePx),
                    style = Stroke(width = strokePx)
                )
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(11.dp),
        contentAlignment = Alignment.Center
    ) {
        TintedIconImage(
            iconRes = R.drawable.ic_boring_settings,
            contentDescription = stringResource(id = R.string.customize_button),
            fromColor = mutedColor,
            toColor = bgColor,
            progressState = pressState,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = 45f * pressState.value
                }
        )
    }
}

@Composable
private fun AppRowIcon(
    iconRes: Int,
    iconStyle: IconStylePreference,
    fgColor: Color,
    bgColor: Color,
    highlightState: State<Float>
) {
    when (iconStyle) {
        IconStylePreference.BOXED -> {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .graphicsLayer {
                        val s = 1f - 0.08f * highlightState.value
                        scaleX = s
                        scaleY = s
                    }
                    .drawBehind {
                        val h = highlightState.value
                        if (h > 0.001f) {
                            drawRect(color = fgColor.copy(alpha = h))
                        }
                    }
                    .border(
                        width = 1.dp,
                        color = fgColor,
                        shape = RoundedCornerShape(0.dp)
                    )
                    .padding(9.dp),
                contentAlignment = Alignment.Center
            ) {
                TintedIconImage(
                    iconRes = iconRes,
                    contentDescription = null,
                    fromColor = fgColor,
                    toColor = bgColor,
                    progressState = highlightState,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        IconStylePreference.PLAIN -> {
            Image(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                colorFilter = ColorFilter.tint(fgColor),
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        val s = 1f - 0.08f * highlightState.value
                        scaleX = s
                        scaleY = s
                    }
            )
        }

        IconStylePreference.TEXT_ONLY -> Unit
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LauncherAppRow(
    app: LauncherApp,
    label: String,
    iconStyle: IconStylePreference,
    alignment: AppAlignmentPreference,
    rowSpacing: RowSpacingPreference,
    showRowArrow: Boolean,
    reducedMotion: Boolean,
    entranceProgressProvider: () -> Float,
    isLaunching: Boolean,
    isReceded: Boolean,
    shakeTrigger: Int,
    onAppClick: (LauncherApp, Rect?) -> Unit,
    modifier: Modifier = Modifier,
    onAppLongClick: ((LauncherApp) -> Unit)? = null
) {
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 6.dp.toPx() }
    val labelShiftPx = with(density) { 6.dp.toPx() }
    val arrowShiftPx = with(density) { 4.dp.toPx() }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHighlighted = isPressed || isLaunching

    val rowBounds = remember { BoundsRef() }
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(shakeTrigger) {
        if (shakeTrigger > 0) {
            val offsets = listOf(-8f, 7f, -5f, 3f, -1.5f, 0f)
            for (target in offsets) {
                shakeOffset.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = 36, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    val highlightState = animateFloatAsState(
        targetValue = if (isHighlighted) 1f else 0f,
        animationSpec = if (reducedMotion) {
            tween(durationMillis = 0)
        } else {
            tween(durationMillis = 110, easing = FastOutSlowInEasing)
        },
        label = "rowHighlight"
    )
    val recedeState = animateFloatAsState(
        targetValue = if (isReceded) 1f else 0f,
        animationSpec = if (reducedMotion) {
            tween(durationMillis = 0)
        } else {
            tween(durationMillis = 120, easing = FastOutSlowInEasing)
        },
        label = "rowRecede"
    )

    val fgColor = MaterialTheme.colorScheme.onBackground
    val bgColor = MaterialTheme.colorScheme.background
    val highlightSurface = MaterialTheme.colorScheme.surfaceVariant
    val horizontalArrangement = when (alignment) {
        AppAlignmentPreference.LEFT -> Arrangement.spacedBy(18.dp, Alignment.Start)
        AppAlignmentPreference.CENTER -> Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)
        AppAlignmentPreference.RIGHT -> Arrangement.spacedBy(18.dp, Alignment.End)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                rowBounds.value = coords.boundsInRoot()
            }
            .graphicsLayer {
                val e = entranceProgressProvider()
                val r = recedeState.value
                val rowAlpha = 1f - 0.60f * r
                val rowScale = 1f - 0.012f * r
                alpha = (0.88f + 0.12f * e) * rowAlpha
                translationY = (1f - e) * slideOffsetPx
                translationX = with(density) { shakeOffset.value.dp.toPx() }
                scaleX = rowScale
                scaleY = rowScale
            }
            .drawBehind {
                val h = highlightState.value
                if (h > 0.001f) {
                    drawRect(color = highlightSurface.copy(alpha = h))
                    val tickWidth = 2.dp.toPx()
                    val tickHeight = size.height * 0.56f * h
                    val tickTop = (size.height - tickHeight) / 2f
                    val tickLeft = if (alignment == AppAlignmentPreference.RIGHT) {
                        size.width - tickWidth
                    } else {
                        0f
                    }
                    drawRect(
                        color = fgColor.copy(alpha = h),
                        topLeft = Offset(tickLeft, tickTop),
                        size = Size(tickWidth, tickHeight)
                    )
                }
            }
            .heightIn(min = rowSpacing.minHeightDp.dp)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = { onAppClick(app, rowBounds.value) },
                onLongClick = onAppLongClick?.let { handler -> { handler(app) } }
            )
            .padding(horizontal = 4.dp, vertical = rowSpacing.verticalPaddingDp.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = horizontalArrangement
    ) {
        when (alignment) {
            AppAlignmentPreference.LEFT -> {
                AppRowIcon(
                    iconRes = app.iconRes,
                    iconStyle = iconStyle,
                    fgColor = fgColor,
                    bgColor = bgColor,
                    highlightState = highlightState
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleLarge,
                    color = fgColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            translationX = labelShiftPx * highlightState.value
                        }
                )
                if (showRowArrow) {
                    MinimalArrowIndicator(
                        color = fgColor,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(16.dp)
                            .graphicsLayer {
                                val h = highlightState.value
                                alpha = 0.25f + 0.75f * h
                                translationX = arrowShiftPx * h
                            }
                    )
                }
            }

            AppAlignmentPreference.CENTER -> {
                AppRowIcon(
                    iconRes = app.iconRes,
                    iconStyle = iconStyle,
                    fgColor = fgColor,
                    bgColor = bgColor,
                    highlightState = highlightState
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleLarge,
                    color = fgColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            AppAlignmentPreference.RIGHT -> {
                if (showRowArrow) {
                    MinimalArrowIndicator(
                        color = fgColor,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .size(16.dp)
                            .graphicsLayer {
                                val h = highlightState.value
                                alpha = 0.25f + 0.75f * h
                                translationX = -arrowShiftPx * h
                            }
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleLarge,
                    color = fgColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            translationX = -labelShiftPx * highlightState.value
                        }
                )
                AppRowIcon(
                    iconRes = app.iconRes,
                    iconStyle = iconStyle,
                    fgColor = fgColor,
                    bgColor = bgColor,
                    highlightState = highlightState
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LauncherAppGridTile(
    app: LauncherApp,
    label: String,
    iconStyle: IconStylePreference,
    rowSpacing: RowSpacingPreference,
    showBorder: Boolean,
    reducedMotion: Boolean,
    entranceProgressProvider: () -> Float,
    isLaunching: Boolean,
    isReceded: Boolean,
    shakeTrigger: Int,
    onAppClick: (LauncherApp, Rect?) -> Unit,
    modifier: Modifier = Modifier,
    onAppLongClick: ((LauncherApp) -> Unit)? = null
) {
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 6.dp.toPx() }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isHighlighted = isPressed || isLaunching

    val tileBounds = remember { BoundsRef() }
    val shakeOffset = remember { Animatable(0f) }

    LaunchedEffect(shakeTrigger) {
        if (shakeTrigger > 0) {
            val offsets = listOf(-8f, 7f, -5f, 3f, -1.5f, 0f)
            for (target in offsets) {
                shakeOffset.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = 36, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    val highlightState = animateFloatAsState(
        targetValue = if (isHighlighted) 1f else 0f,
        animationSpec = if (reducedMotion) {
            tween(durationMillis = 0)
        } else {
            tween(durationMillis = 110, easing = FastOutSlowInEasing)
        },
        label = "tileHighlight"
    )
    val recedeState = animateFloatAsState(
        targetValue = if (isReceded) 1f else 0f,
        animationSpec = if (reducedMotion) {
            tween(durationMillis = 0)
        } else {
            tween(durationMillis = 120, easing = FastOutSlowInEasing)
        },
        label = "tileRecede"
    )

    val fgColor = MaterialTheme.colorScheme.onBackground
    val bgColor = MaterialTheme.colorScheme.background
    val outlineColor = MaterialTheme.colorScheme.outline
    val highlightSurface = MaterialTheme.colorScheme.surfaceVariant

    Column(
        modifier = modifier
            .onGloballyPositioned { coords ->
                tileBounds.value = coords.boundsInRoot()
            }
            .graphicsLayer {
                val e = entranceProgressProvider()
                val r = recedeState.value
                val h = highlightState.value
                val rowAlpha = 1f - 0.60f * r
                val rowScale = (1f - 0.012f * r) * (1f - 0.03f * h)
                alpha = (0.88f + 0.12f * e) * rowAlpha
                translationY = (1f - e) * slideOffsetPx
                translationX = with(density) { shakeOffset.value.dp.toPx() }
                scaleX = rowScale
                scaleY = rowScale
            }
            .drawBehind {
                val h = highlightState.value
                if (h > 0.001f) {
                    drawRect(color = highlightSurface.copy(alpha = h))
                    val tickHeight = 2.dp.toPx()
                    val tickWidth = size.width * 0.45f * h
                    val tickLeft = (size.width - tickWidth) / 2f
                    drawRect(
                        color = fgColor.copy(alpha = h),
                        topLeft = Offset(tickLeft, size.height - tickHeight),
                        size = Size(tickWidth, tickHeight)
                    )
                }
                if (showBorder) {
                    val strokePx = 1.dp.toPx()
                    val half = strokePx / 2f
                    drawRect(
                        color = lerp(outlineColor, fgColor, h),
                        topLeft = Offset(half, half),
                        size = Size(size.width - strokePx, size.height - strokePx),
                        style = Stroke(width = strokePx)
                    )
                }
            }
            .heightIn(min = (rowSpacing.minHeightDp + 12).dp)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = { onAppClick(app, tileBounds.value) },
                onLongClick = onAppLongClick?.let { handler -> { handler(app) } }
            )
            .padding(horizontal = 10.dp, vertical = (rowSpacing.verticalPaddingDp + 2).dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        when (iconStyle) {
            IconStylePreference.BOXED -> {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .drawBehind {
                            val h = highlightState.value
                            if (h > 0.001f) {
                                drawRect(color = fgColor.copy(alpha = h))
                            }
                        }
                        .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                        .padding(7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    TintedIconImage(
                        iconRes = app.iconRes,
                        contentDescription = null,
                        fromColor = fgColor,
                        toColor = bgColor,
                        progressState = highlightState,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            IconStylePreference.PLAIN -> {
                Image(
                    painter = painterResource(id = app.iconRes),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(fgColor),
                    modifier = Modifier.size(22.dp)
                )
            }

            IconStylePreference.TEXT_ONLY -> Unit
        }

        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = fgColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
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
            alarmText = "Alarm · Sun 7:30 AM",
            showFlashlight = true,
            batteryLabel = "84%",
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
            onOpenCustomize = {},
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
            showFlashlight = true,
            batteryLabel = "84%+",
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
            onOpenCustomize = {},
            onAppClick = {}
        )
    }
}
