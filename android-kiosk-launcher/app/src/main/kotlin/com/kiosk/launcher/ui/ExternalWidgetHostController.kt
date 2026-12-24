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

    sealed class WidgetCreateResult {
        data class Ready(val view: View, val info: AppWidgetProviderInfo) : WidgetCreateResult()
        data class ProviderMissing(val appWidgetId: Int) : WidgetCreateResult()
        data class InflateFailed(val appWidgetId: Int, val providerLabel: String) : WidgetCreateResult()
    }

    fun createWidgetViewResult(
        activity: Activity,
        appWidgetId: Int,
        widthDp: Int,
        heightDp: Int,
        cornerRadiusPx: Float = 0f
    ): WidgetCreateResult {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            return WidgetCreateResult.ProviderMissing(appWidgetId)
        }
        val mgr = manager(activity)
        val info = runCatching { mgr.getAppWidgetInfo(appWidgetId) }.getOrNull()
            ?: return WidgetCreateResult.ProviderMissing(appWidgetId)
        val safeW = widthDp.coerceAtLeast(100)
        val safeH = heightDp.coerceAtLeast(64)
        return runCatching {
            val view: AppWidgetHostView = host(activity).createView(activity, appWidgetId, info)
            view.setAppWidget(appWidgetId, info)
            view.clipChildren = true
            view.clipToPadding = true
            if (cornerRadiusPx > 0f) {
                view.outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(v: View, outline: android.graphics.Outline) {
                        outline.setRoundRect(0, 0, v.width, v.height, cornerRadiusPx)
                    }
                }
                view.clipToOutline = true
            }
            val opts = Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, safeW)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, safeW)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, safeH)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, safeH)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    val sizes = arrayListOf(android.util.SizeF(safeW.toFloat(), safeH.toFloat()))
                    putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, sizes)
                }
            }
            view.updateAppWidgetOptions(opts)
            WidgetCreateResult.Ready(view, info) as WidgetCreateResult
        }.getOrElse {
            WidgetCreateResult.InflateFailed(appWidgetId, providerLabel(activity, info))
        }
    }

    fun createWidgetView(
        activity: Activity,
        appWidgetId: Int,
        widthDp: Int,
        heightDp: Int
    ): View? = (createWidgetViewResult(activity, appWidgetId, widthDp, heightDp) as? WidgetCreateResult.Ready)?.view
}
