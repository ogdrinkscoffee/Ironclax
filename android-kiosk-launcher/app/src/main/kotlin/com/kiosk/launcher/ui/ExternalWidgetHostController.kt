package com.kiosk.launcher.ui

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View

/**
 * Manages hosting up to 2 third-party Android AppWidgets on the Ironclax lock screen.
 */
object ExternalWidgetHostController {

    const val APPWIDGET_HOST_ID = 2048
    const val SLOT_COUNT = 2

    private var sharedHost: AppWidgetHost? = null

    fun host(context: Context): AppWidgetHost {
        val existing = sharedHost
        if (existing != null) return existing
        return AppWidgetHost(context.applicationContext, APPWIDGET_HOST_ID).also {
            sharedHost = it
        }
    }

    fun startListening(context: Context) {
        runCatching { host(context).startListening() }
    }

    fun stopListening(context: Context) {
        runCatching { host(context).stopListening() }
    }

    fun manager(context: Context): AppWidgetManager =
        AppWidgetManager.getInstance(context.applicationContext)

    fun allocateWidgetId(context: Context): Int =
        host(context).allocateAppWidgetId()

    fun deleteWidgetId(context: Context, appWidgetId: Int) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        runCatching { host(context).deleteAppWidgetId(appWidgetId) }
    }

    fun installedProviders(context: Context): List<AppWidgetProviderInfo> {
        val mgr = manager(context)
        return runCatching {
            mgr.installedProviders
                .filter { it.provider != null && it.provider.packageName != context.packageName }
                .sortedBy { providerLabel(context, it).lowercase() }
        }.getOrDefault(emptyList())
    }

    fun providerLabel(context: Context, info: AppWidgetProviderInfo): String =
        runCatching { info.loadLabel(context.packageManager) }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: info.provider?.className?.substringAfterLast('.')
            ?: "Widget"

    fun appLabel(context: Context, info: AppWidgetProviderInfo): String {
        val pkg = info.provider?.packageName ?: return ""
        return runCatching {
            val pm = context.packageManager
            val appInfo = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(appInfo).toString()
        }.getOrDefault(pkg)
    }

    fun bindOrRequestIntent(
        context: Context,
        appWidgetId: Int,
        provider: ComponentName
    ): Intent? {
        val mgr = manager(context)
        val bound = runCatching { mgr.bindAppWidgetIdIfAllowed(appWidgetId, provider) }.getOrDefault(false)
        if (bound) return null
        return Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
        }
    }

    fun configureIntentIfNeeded(context: Context, appWidgetId: Int): Intent? {
        val info = runCatching { manager(context).getAppWidgetInfo(appWidgetId) }.getOrNull() ?: return null
        val configComponent = info.configure ?: return null
        return Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
            component = configComponent
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
    }

    fun createWidgetView(
        activity: Activity,
        appWidgetId: Int,
        widthDp: Int,
        heightDp: Int
    ): View? {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return null
        val mgr = manager(activity)
        val info = runCatching { mgr.getAppWidgetInfo(appWidgetId) }.getOrNull() ?: return null
        return runCatching {
            val view: AppWidgetHostView = host(activity).createView(activity, appWidgetId, info)
            view.setAppWidget(appWidgetId, info)
            val opts = Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp)
            }
            view.updateAppWidgetOptions(opts)
            view
        }.getOrNull()
    }
}
