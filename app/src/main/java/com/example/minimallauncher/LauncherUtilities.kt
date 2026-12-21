package com.example.minimallauncher

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
internal data class FlashlightState(
    val isAvailable: Boolean,
    val isOn: Boolean,
    val toggle: () -> Boolean
)

@Immutable
internal data class BatteryStatus(
    val percent: Int,
    val isCharging: Boolean
) {
    fun formatLabel(): String = if (isCharging) "${percent}%+" else "${percent}%"
}

internal object FlashlightHelper {

    @Volatile
    private var cachedCameraId: String? = null
    @Volatile
    private var hasProbedCamera: Boolean = false

    fun findTorchCameraId(context: Context): String? {
        if (hasProbedCamera) return cachedCameraId
        val found = runCatching {
            val cameraManager = context.getSystemService(CameraManager::class.java) ?: return null
            var fallbackId: String? = null
            for (cameraId in cameraManager.cameraIdList) {
                val chars = runCatching {
                    cameraManager.getCameraCharacteristics(cameraId)
                }.getOrNull() ?: continue
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                if (!hasFlash) continue
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    return@runCatching cameraId
                }
                if (fallbackId == null) {
                    fallbackId = cameraId
                }
            }
            fallbackId
        }.getOrNull()
        cachedCameraId = found
        hasProbedCamera = true
        return found
    }

    fun setTorchMode(context: Context, cameraId: String, enabled: Boolean): Boolean {
        return try {
            val cameraManager = context.getSystemService(CameraManager::class.java) ?: return false
            cameraManager.setTorchMode(cameraId, enabled)
            true
        } catch (_: CameraAccessException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: RuntimeException) {
            false
        }
    }
}

@Composable
internal fun rememberFlashlightState(enabled: Boolean): FlashlightState {
    val context = LocalContext.current
    var cameraId by remember(context) { mutableStateOf<String?>(null) }
    var isOn by remember(cameraId) { mutableStateOf(false) }

    LaunchedEffect(context, enabled) {
        if (!enabled) {
            cameraId = null
            isOn = false
        } else {
            cameraId = withContext(Dispatchers.IO) {
                FlashlightHelper.findTorchCameraId(context.applicationContext)
            }
        }
    }

    DisposableEffect(context, cameraId, enabled) {
        val activeCameraId = cameraId
        if (!enabled || activeCameraId == null) {
            return@DisposableEffect onDispose {}
        }
        val cameraManager = runCatching {
            context.getSystemService(CameraManager::class.java)
        }.getOrNull() ?: return@DisposableEffect onDispose {}

        var disposed = false
        val mainHandler = Handler(Looper.getMainLooper())
        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(id: String, modeEnabled: Boolean) {
                if (!disposed && id == activeCameraId) {
                    isOn = modeEnabled
                }
            }

            override fun onTorchModeUnavailable(id: String) {
                if (!disposed && id == activeCameraId) {
                    isOn = false
                }
            }
        }
        val registered = runCatching {
            cameraManager.registerTorchCallback(callback, mainHandler)
            true
        }.getOrDefault(false)

        onDispose {
            disposed = true
            mainHandler.removeCallbacksAndMessages(null)
            if (registered) {
                runCatching { cameraManager.unregisterTorchCallback(callback) }
            }
        }
    }

    return remember(context, cameraId, isOn) {
        FlashlightState(
            isAvailable = cameraId != null,
            isOn = isOn,
            toggle = {
                val id = cameraId ?: return@FlashlightState false
                val target = !isOn
                val ok = FlashlightHelper.setTorchMode(context, id, target)
                if (ok) {
                    isOn = target
                }
                ok
            }
        )
    }
}

@Composable
internal fun rememberBatteryStatus(enabled: Boolean): BatteryStatus? {
    val context = LocalContext.current
    var status by remember(context, enabled) {
        mutableStateOf(if (enabled) readStickyBatteryStatus(context) else null)
    }

    DisposableEffect(context, enabled) {
        if (!enabled) {
            status = null
            return@DisposableEffect onDispose {}
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val parsed = parseBatteryIntent(intent) ?: return
                if (parsed != status) {
                    status = parsed
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val registered = runCatching {
            val sticky = ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            parseBatteryIntent(sticky)?.let { parsed ->
                if (parsed != status) status = parsed
            }
            true
        }.getOrDefault(false)

        onDispose {
            if (registered) {
                runCatching { context.unregisterReceiver(receiver) }
            }
        }
    }

    return status
}

private fun readStickyBatteryStatus(context: Context): BatteryStatus? {
    val sticky = runCatching {
        ContextCompat.registerReceiver(
            context,
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }.getOrNull()
    return parseBatteryIntent(sticky)
}

internal fun parseBatteryIntent(intent: Intent?): BatteryStatus? {
    if (intent == null) return null
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (level < 0 || scale <= 0) return null
    val percent = ((level * 100f) / scale).toInt().coerceIn(0, 100)
    val chargeState = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val isCharging = chargeState == BatteryManager.BATTERY_STATUS_CHARGING ||
        chargeState == BatteryManager.BATTERY_STATUS_FULL
    return BatteryStatus(percent = percent, isCharging = isCharging)
}

@Composable
internal fun rememberNextAlarmMillis(enabled: Boolean): Long? {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var nextTriggerMillis by remember(context, enabled) {
        mutableStateOf(if (enabled) readNextAlarmTriggerMillis(context) else null)
    }

    DisposableEffect(context, lifecycleOwner, enabled) {
        if (!enabled) {
            nextTriggerMillis = null
            return@DisposableEffect onDispose {}
        }

        fun refresh() {
            nextTriggerMillis = readNextAlarmTriggerMillis(context)
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                refresh()
            }
        }
        val filter = IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)
        val registered = runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            true
        }.getOrDefault(false)

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (registered) {
                runCatching { context.unregisterReceiver(receiver) }
            }
        }
    }

    return nextTriggerMillis
}

private fun readNextAlarmTriggerMillis(context: Context): Long? {
    return runCatching {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return null
        alarmManager.nextAlarmClock?.triggerTime?.takeIf { it > 0L }
    }.getOrNull()
}

internal fun formatNextAlarmText(
    triggerMillis: Long,
    use24Hour: Boolean,
    locale: Locale = Locale.getDefault(),
    zoneId: ZoneId = ZoneId.systemDefault()
): String {
    val zoned = Instant.ofEpochMilli(triggerMillis).atZone(zoneId)
    val pattern = if (use24Hour) "EEE HH:mm" else "EEE h:mm a"
    return ClockFormatterCache.formatter(pattern, locale).format(zoned)
}
