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
        val candidates = buildCandidateIntents(context, app)
        return launchCandidates(context, candidates, launchOptions)
    }

    fun launchClock(context: Context, launchOptions: Bundle? = null): Boolean {
        val pm = context.packageManager
        val candidates = buildList {
            addPackageLaunchIntent(pm, "com.google.android.deskclock")
            addPackageLaunchIntent(pm, "com.android.deskclock")
            addPackageLaunchIntent(pm, "com.sec.android.app.clockpackage")
            add(Intent(AlarmClock.ACTION_SHOW_ALARMS))
        }
        return launchCandidates(context, candidates, launchOptions)
    }

    fun launchNewMessage(context: Context): Boolean {
        val candidates = listOf(
            Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", "", null)),
            Intent(Intent.ACTION_VIEW, Uri.fromParts("sms", "", null))
        ) + buildCandidateIntents(context, LauncherApp.TEXT_MESSAGES)
        return launchCandidates(context, candidates, null)
    }

    fun launchDialKeypad(context: Context): Boolean {
        val candidates = listOf(
            Intent(Intent.ACTION_DIAL)
        ) + buildCandidateIntents(context, LauncherApp.PHONE)
        return launchCandidates(context, candidates, null)
    }

    fun launchNewContact(context: Context): Boolean {
        val insert = Intent(ContactsContract.Intents.Insert.ACTION).apply {
            type = ContactsContract.RawContacts.CONTENT_TYPE
        }
        val candidates = listOf(
            insert,
            Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI)
        ) + buildCandidateIntents(context, LauncherApp.CONTACTS)
        return launchCandidates(context, candidates, null)
    }

    fun launchMapsQuery(context: Context, query: String): Boolean {
        val uri = if (query.isBlank()) {
            "geo:0,0?q=".toUri()
        } else {
            "geo:0,0?q=${Uri.encode(query)}".toUri()
        }
        val candidates = listOf(
            Intent(Intent.ACTION_VIEW, uri).setPackage("com.google.android.apps.maps"),
            Intent(Intent.ACTION_VIEW, uri)
        ) + buildCandidateIntents(context, LauncherApp.MAPS)
        return launchCandidates(context, candidates, null)
    }

    fun launchVideoCamera(context: Context): Boolean {
        val candidates = listOf(
            Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA)
        ) + buildCandidateIntents(context, LauncherApp.CAMERA)
        return launchCandidates(context, candidates, null)
    }

    fun launchNewCalendarEvent(context: Context): Boolean {
        val candidates = listOf(
            Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                .setPackage("com.google.android.calendar"),
            Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        ) + buildCandidateIntents(context, LauncherApp.CALENDAR)
        return launchCandidates(context, candidates, null)
    }

    fun launchCalendarToday(context: Context): Boolean {
        val todayUri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build()
        val candidates = listOf(
            Intent(Intent.ACTION_VIEW, todayUri).setPackage("com.google.android.calendar"),
            Intent(Intent.ACTION_VIEW, todayUri)
        ) + buildCandidateIntents(context, LauncherApp.CALENDAR)
        return launchCandidates(context, candidates, null)
    }

    internal fun launchCandidates(
        context: Context,
        candidates: List<Intent>,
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

    private fun MutableList<Intent>.addPackageLaunchIntent(
        pm: PackageManager,
        packageName: String?
    ) {
        if (packageName.isNullOrBlank()) return
        runCatching { pm.getLaunchIntentForPackage(packageName) }
            .getOrNull()
            ?.let(::add)
    }

    internal fun buildCandidateIntents(context: Context, app: LauncherApp): List<Intent> {
        val pm = context.packageManager
        return when (app) {
            LauncherApp.TEXT_MESSAGES -> buildList {
                val defaultSms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
                addPackageLaunchIntent(pm, defaultSms)
                add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING))
                addPackageLaunchIntent(pm, "com.google.android.apps.messaging")
                addPackageLaunchIntent(pm, "com.android.mms")
                add(Intent(Intent.ACTION_VIEW, "sms:".toUri()))
            }

            LauncherApp.MAPS -> buildList {
                add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MAPS))
                addPackageLaunchIntent(pm, "com.google.android.apps.maps")
                add(Intent(Intent.ACTION_VIEW, "geo:0,0".toUri()))
            }

            LauncherApp.PHONE -> buildList {
                val defaultDialer = runCatching {
                    context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
                }.getOrNull()
                addPackageLaunchIntent(pm, defaultDialer)
                addPackageLaunchIntent(pm, "com.google.android.dialer")
                addPackageLaunchIntent(pm, "com.android.dialer")
                add(Intent(Intent.ACTION_DIAL))
            }

            LauncherApp.CONTACTS -> buildList {
                addPackageLaunchIntent(pm, "com.google.android.contacts")
                add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS))
                addPackageLaunchIntent(pm, "com.android.contacts")
                addPackageLaunchIntent(pm, "com.samsung.android.app.contacts")
                add(Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI))
            }

            LauncherApp.CALCULATOR -> buildList {
                add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR))
                addPackageLaunchIntent(pm, "com.google.android.calculator")
                addPackageLaunchIntent(pm, "com.android.calculator2")
                addPackageLaunchIntent(pm, "com.sec.android.app.popupcalculator")
            }

            LauncherApp.CAMERA -> buildList {
                add(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                addPackageLaunchIntent(pm, "com.google.android.GoogleCamera")
                addPackageLaunchIntent(pm, "com.android.camera2")
                addPackageLaunchIntent(pm, "com.android.camera")
                addPackageLaunchIntent(pm, "com.sec.android.app.camera")
            }

            LauncherApp.PHOTOS -> buildList {
                add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY))
                addPackageLaunchIntent(pm, "com.google.android.apps.photos")
                addPackageLaunchIntent(pm, "com.android.gallery3d")
                addPackageLaunchIntent(pm, "com.sec.android.gallery3d")
                add(Intent(Intent.ACTION_VIEW).apply { type = "image/*" })
            }

            LauncherApp.CALENDAR -> buildList {
                addPackageLaunchIntent(pm, "com.google.android.calendar")
                add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
                addPackageLaunchIntent(pm, "com.android.calendar")
                addPackageLaunchIntent(pm, "com.samsung.android.calendar")
                add(
                    Intent(
                        Intent.ACTION_VIEW,
                        CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build()
                    )
                )
            }

            LauncherApp.WEATHER -> buildList {
                // Prioritize Environment Canada's official free WeatherCAN app.
                addPackageLaunchIntent(pm, "ca.gc.ec.weather_app_android.ops")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_WEATHER))
                }
                addPackageLaunchIntent(pm, "com.google.android.apps.weather")
                addPackageLaunchIntent(pm, "com.motorola.timeweatherwidget")
                addPackageLaunchIntent(pm, "com.motorola.appforecast")
                addPackageLaunchIntent(pm, "org.breezyweather")
                addPackageLaunchIntent(pm, "com.accuweather.android")
            }
        }
    }
}
