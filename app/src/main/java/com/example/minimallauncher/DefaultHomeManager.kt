package com.example.minimallauncher

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Checks whether Minimal Launcher is the active default Home launcher and creates the
 * system intent to request the Home role (so swiping up returns to Minimal Launcher).
 */
object DefaultHomeManager {

    fun isDefaultHome(context: Context): Boolean {
        val roleHeld = runCatching {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                roleManager.isRoleHeld(RoleManager.ROLE_HOME)
            } else {
                null
            }
        }.getOrNull()
        if (roleHeld != null) return roleHeld

        return runCatching {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolved = context.packageManager.resolveActivity(
                homeIntent,
                PackageManager.MATCH_DEFAULT_ONLY
            )
            resolved?.activityInfo?.packageName == context.packageName
        }.getOrDefault(false)
    }

    fun createRequestDefaultHomeIntent(context: Context): Intent {
        val roleIntent = runCatching {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME)
            } else {
                null
            }
        }.getOrNull()
        return roleIntent ?: createHomeSettingsIntent()
    }

    fun createHomeSettingsIntent(): Intent = Intent(Settings.ACTION_HOME_SETTINGS)
}
