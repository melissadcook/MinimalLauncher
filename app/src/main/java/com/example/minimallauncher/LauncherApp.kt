package com.example.minimallauncher

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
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
            pm.getLaunchIntentForPackage("com.google.android.deskclock")?.let(::add)
            pm.getLaunchIntentForPackage("com.android.deskclock")?.let(::add)
            pm.getLaunchIntentForPackage("com.sec.android.app.clockpackage")?.let(::add)
            add(Intent(AlarmClock.ACTION_SHOW_ALARMS))
        }
        return launchCandidates(context, candidates, launchOptions)
    }

    private fun launchCandidates(
        context: Context,
        candidates: List<Intent>,
        launchOptions: Bundle?
    ): Boolean {
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent, launchOptions)
                return true
            } catch (_: ActivityNotFoundException) {
                // Try the next fallback intent.
            } catch (_: SecurityException) {
                // Try the next fallback intent.
            }
        }
        return false
    }

    internal fun buildCandidateIntents(context: Context, app: LauncherApp): List<Intent> {
        val pm = context.packageManager
        return when (app) {
            LauncherApp.TEXT_MESSAGES -> buildList {
                Telephony.Sms.getDefaultSmsPackage(context)
                    ?.let(pm::getLaunchIntentForPackage)
                    ?.let(::add)
                add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING))
                pm.getLaunchIntentForPackage("com.google.android.apps.messaging")?.let(::add)
                pm.getLaunchIntentForPackage("com.android.mms")?.let(::add)
                add(Intent(Intent.ACTION_VIEW, "sms:".toUri()))
            }

            LauncherApp.MAPS -> buildList {
                add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MAPS))
                pm.getLaunchIntentForPackage("com.google.android.apps.maps")?.let(::add)
                add(Intent(Intent.ACTION_VIEW, "geo:0,0".toUri()))
            }

            LauncherApp.PHONE -> buildList {
                context.getSystemService(TelecomManager::class.java)
                    ?.defaultDialerPackage
                    ?.let(pm::getLaunchIntentForPackage)
                    ?.let(::add)
                pm.getLaunchIntentForPackage("com.google.android.dialer")?.let(::add)
                pm.getLaunchIntentForPackage("com.android.dialer")?.let(::add)
                add(Intent(Intent.ACTION_DIAL))
            }

            LauncherApp.CONTACTS -> buildList {
                pm.getLaunchIntentForPackage("com.google.android.contacts")?.let(::add)
                add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS))
                pm.getLaunchIntentForPackage("com.android.contacts")?.let(::add)
                pm.getLaunchIntentForPackage("com.samsung.android.app.contacts")?.let(::add)
                add(Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI))
            }

            LauncherApp.CALCULATOR -> buildList {
                add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR))
                pm.getLaunchIntentForPackage("com.google.android.calculator")?.let(::add)
                pm.getLaunchIntentForPackage("com.android.calculator2")?.let(::add)
                pm.getLaunchIntentForPackage("com.sec.android.app.popupcalculator")?.let(::add)
            }

            LauncherApp.CAMERA -> buildList {
                add(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
                pm.getLaunchIntentForPackage("com.google.android.GoogleCamera")?.let(::add)
                pm.getLaunchIntentForPackage("com.android.camera2")?.let(::add)
                pm.getLaunchIntentForPackage("com.android.camera")?.let(::add)
                pm.getLaunchIntentForPackage("com.sec.android.app.camera")?.let(::add)
            }

            LauncherApp.PHOTOS -> buildList {
                add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY))
                pm.getLaunchIntentForPackage("com.google.android.apps.photos")?.let(::add)
                pm.getLaunchIntentForPackage("com.android.gallery3d")?.let(::add)
                pm.getLaunchIntentForPackage("com.sec.android.gallery3d")?.let(::add)
                add(Intent(Intent.ACTION_VIEW).apply { type = "image/*" })
            }

            LauncherApp.CALENDAR -> buildList {
                pm.getLaunchIntentForPackage("com.google.android.calendar")?.let(::add)
                add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
                pm.getLaunchIntentForPackage("com.android.calendar")?.let(::add)
                pm.getLaunchIntentForPackage("com.samsung.android.calendar")?.let(::add)
                add(
                    Intent(
                        Intent.ACTION_VIEW,
                        CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build()
                    )
                )
            }

            LauncherApp.WEATHER -> buildList {
                // Prioritize Environment Canada's official free WeatherCAN app.
                pm.getLaunchIntentForPackage("ca.gc.ec.weather_app_android.ops")?.let(::add)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_WEATHER))
                }
                pm.getLaunchIntentForPackage("com.google.android.apps.weather")?.let(::add)
                pm.getLaunchIntentForPackage("com.motorola.timeweatherwidget")?.let(::add)
                pm.getLaunchIntentForPackage("com.motorola.appforecast")?.let(::add)
                pm.getLaunchIntentForPackage("org.breezyweather")?.let(::add)
                pm.getLaunchIntentForPackage("com.accuweather.android")?.let(::add)
            }
        }
    }
}
