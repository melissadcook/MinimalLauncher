package com.example.minimallauncher

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Telephony
import android.telecom.TelecomManager
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.net.toUri

/**
 * The complete and fixed set of applications exposed by the minimal launcher.
 */
enum class LauncherApp(
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val iconRes: Int
) {
    TEXT_MESSAGES(
        labelRes = R.string.app_text_messages,
        iconRes = R.drawable.ic_boring_messages
    ),
    MAPS(
        labelRes = R.string.app_maps,
        iconRes = R.drawable.ic_boring_maps
    ),
    PHONE(
        labelRes = R.string.app_phone,
        iconRes = R.drawable.ic_boring_phone
    ),
    CONTACTS(
        labelRes = R.string.app_contacts,
        iconRes = R.drawable.ic_boring_contacts
    ),
    CALCULATOR(
        labelRes = R.string.app_calculator,
        iconRes = R.drawable.ic_boring_calculator
    ),
    CAMERA(
        labelRes = R.string.app_camera,
        iconRes = R.drawable.ic_boring_camera
    ),
    PHOTOS(
        labelRes = R.string.app_photos,
        iconRes = R.drawable.ic_boring_photos
    ),
    CALENDAR(
        labelRes = R.string.app_calendar,
        iconRes = R.drawable.ic_boring_calendar
    ),
    WEATHER(
        labelRes = R.string.app_weather,
        iconRes = R.drawable.ic_boring_weather
    )
}

/**
 * Resolves and launches the default system apps exposed by the minimal launcher.
 */
object AppLauncher {

    fun launch(context: Context, app: LauncherApp, launchOptions: Bundle? = null): Boolean {
        return launchCandidates(context, candidateIntentsSequence(context, app), launchOptions)
    }

    fun launchClock(context: Context, launchOptions: Bundle? = null): Boolean {
        val pm = context.packageManager
        val candidates = sequence {
            yieldPackageLaunchIntent(pm, "com.google.android.deskclock")
            yieldPackageLaunchIntent(pm, "com.android.deskclock")
            yieldPackageLaunchIntent(pm, "com.sec.android.app.clockpackage")
            yield(Intent(AlarmClock.ACTION_SHOW_ALARMS))
        }
        return launchCandidates(context, candidates, launchOptions)
    }

    fun launchNewMessage(context: Context): Boolean {
        val candidates = sequenceOf(
            Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", "", null)),
            Intent(Intent.ACTION_VIEW, Uri.fromParts("sms", "", null))
        ) + candidateIntentsSequence(context, LauncherApp.TEXT_MESSAGES)
        return launchCandidates(context, candidates, null)
    }

    fun launchDialKeypad(context: Context): Boolean {
        val candidates = sequenceOf(
            Intent(Intent.ACTION_DIAL)
        ) + candidateIntentsSequence(context, LauncherApp.PHONE)
        return launchCandidates(context, candidates, null)
    }

    fun launchNewContact(context: Context): Boolean {
        val insert = Intent(ContactsContract.Intents.Insert.ACTION).apply {
            type = ContactsContract.RawContacts.CONTENT_TYPE
        }
        val candidates = sequenceOf(
            insert,
            Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
        ) + candidateIntentsSequence(context, LauncherApp.CONTACTS)
        return launchCandidates(context, candidates, null)
    }

    fun launchMapsQuery(context: Context, query: String): Boolean {
        val uri = if (query.isBlank()) {
            "geo:0,0?q=".toUri()
        } else {
            "geo:0,0?q=${Uri.encode(query)}".toUri()
        }
        val candidates = sequenceOf(
            Intent(Intent.ACTION_VIEW, uri).setPackage("com.google.android.apps.maps"),
            Intent(Intent.ACTION_VIEW, uri)
        ) + candidateIntentsSequence(context, LauncherApp.MAPS)
        return launchCandidates(context, candidates, null)
    }

    fun launchVideoCamera(context: Context): Boolean {
        val candidates = sequenceOf(
            Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA)
        ) + candidateIntentsSequence(context, LauncherApp.CAMERA)
        return launchCandidates(context, candidates, null)
    }

    fun launchNewCalendarEvent(context: Context): Boolean {
        val candidates = sequenceOf(
            Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                .setPackage("com.google.android.calendar"),
            Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        ) + candidateIntentsSequence(context, LauncherApp.CALENDAR)
        return launchCandidates(context, candidates, null)
    }

    fun launchCalendarToday(context: Context): Boolean {
        val todayUri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build()
        val candidates = sequenceOf(
            Intent(Intent.ACTION_VIEW, todayUri).setPackage("com.google.android.calendar"),
            Intent(Intent.ACTION_VIEW, todayUri)
        ) + candidateIntentsSequence(context, LauncherApp.CALENDAR)
        return launchCandidates(context, candidates, null)
    }

    internal fun launchCandidates(
        context: Context,
        candidates: List<Intent>,
        launchOptions: Bundle?
    ): Boolean = launchCandidates(context, candidates.asSequence(), launchOptions)

    internal fun launchCandidates(
        context: Context,
        candidates: Sequence<Intent>,
        launchOptions: Bundle?
    ): Boolean {
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tryStartActivity(context, intent, launchOptions)) {
                return true
            }
            if (launchOptions != null && tryStartActivity(context, intent, null)) {
                return true
            }
        }
        return false
    }

    private fun tryStartActivity(
        context: Context,
        intent: Intent,
        launchOptions: Bundle?
    ): Boolean {
        return try {
            context.startActivity(intent, launchOptions)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: RuntimeException) {
            false
        }
    }

    private suspend fun SequenceScope<Intent>.yieldPackageLaunchIntent(
        pm: PackageManager,
        packageName: String?
    ) {
        if (packageName.isNullOrBlank()) return
        runCatching { pm.getLaunchIntentForPackage(packageName) }
            .getOrNull()
            ?.let { yield(it) }
    }

    internal fun buildCandidateIntents(context: Context, app: LauncherApp): List<Intent> =
        candidateIntentsSequence(context, app).toList()

    private fun candidateIntentsSequence(context: Context, app: LauncherApp): Sequence<Intent> {
        val pm = context.packageManager
        return when (app) {
            LauncherApp.TEXT_MESSAGES -> sequence {
                val defaultSms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
                yieldPackageLaunchIntent(pm, defaultSms)
                yield(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING))
                yieldPackageLaunchIntent(pm, "com.google.android.apps.messaging")
                yieldPackageLaunchIntent(pm, "com.android.mms")
                yield(Intent(Intent.ACTION_VIEW, "sms:".toUri()))
            }

            LauncherApp.MAPS -> sequence {
                yield(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MAPS))
                yieldPackageLaunchIntent(pm, "com.google.android.apps.maps")
                yield(Intent(Intent.ACTION_VIEW, "geo:0,0".toUri()))
            }

            LauncherApp.PHONE -> sequence {
                val defaultDialer = runCatching {
                    context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
                }.getOrNull()
                yieldPackageLaunchIntent(pm, defaultDialer)
                yieldPackageLaunchIntent(pm, "com.google.android.dialer")
                yieldPackageLaunchIntent(pm, "com.android.dialer")
                yield(Intent(Intent.ACTION_DIAL))
            }

            LauncherApp.CONTACTS -> sequence {
                yieldPackageLaunchIntent(pm, "com.google.android.contacts")
                yield(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS))
                yieldPackageLaunchIntent(pm, "com.android.contacts")
                yieldPackageLaunchIntent(pm, "com.samsung.android.app.contacts")
                yield(Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI))
            }

            LauncherApp.CALCULATOR -> sequence {
                yield(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR))
                yieldPackageLaunchIntent(pm, "com.google.android.calculator")
                yieldPackageLaunchIntent(pm, "com.android.calculator2")
                yieldPackageLaunchIntent(pm, "com.sec.android.app.popupcalculator")
            }

            LauncherApp.CAMERA -> sequence {
                yield(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                yieldPackageLaunchIntent(pm, "com.google.android.GoogleCamera")
                yieldPackageLaunchIntent(pm, "com.android.camera2")
                yieldPackageLaunchIntent(pm, "com.android.camera")
                yieldPackageLaunchIntent(pm, "com.sec.android.app.camera")
            }

            LauncherApp.PHOTOS -> sequence {
                yield(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY))
                yieldPackageLaunchIntent(pm, "com.google.android.apps.photos")
                yieldPackageLaunchIntent(pm, "com.android.gallery3d")
                yieldPackageLaunchIntent(pm, "com.sec.android.gallery3d")
                yield(Intent(Intent.ACTION_VIEW).apply { type = "image/*" })
            }

            LauncherApp.CALENDAR -> sequence {
                yieldPackageLaunchIntent(pm, "com.google.android.calendar")
                yield(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
                yieldPackageLaunchIntent(pm, "com.android.calendar")
                yieldPackageLaunchIntent(pm, "com.samsung.android.calendar")
                yield(
                    Intent(
                        Intent.ACTION_VIEW,
                        CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build()
                    )
                )
            }

            LauncherApp.WEATHER -> sequence {
                // Prioritize Environment Canada's official free WeatherCAN app.
                yieldPackageLaunchIntent(pm, "ca.gc.ec.weather_app_android.ops")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    yield(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_WEATHER))
                }
                yieldPackageLaunchIntent(pm, "com.google.android.apps.weather")
                yieldPackageLaunchIntent(pm, "com.motorola.timeweatherwidget")
                yieldPackageLaunchIntent(pm, "com.motorola.appforecast")
                yieldPackageLaunchIntent(pm, "org.breezyweather")
                yieldPackageLaunchIntent(pm, "com.accuweather.android")
            }
        }
    }
}
