package com.mdj.minibrowser.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.mdj.minibrowser.MainActivity
import com.mdj.minibrowser.R

class MdjBrowserWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
            updateWidget(context, appWidgetManager, appWidgetId, options)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        updateWidget(context, appWidgetManager, appWidgetId, newOptions)
    }

    companion object {
        const val ACTION_WIDGET_SEARCH = "com.mdj.minibrowser.widget.ACTION_SEARCH"
        const val ACTION_WIDGET_NEW_TAB = "com.mdj.minibrowser.widget.ACTION_NEW_TAB"
        const val ACTION_WIDGET_BOOKMARKS = "com.mdj.minibrowser.widget.ACTION_BOOKMARKS"
        const val ACTION_WIDGET_DOWNLOADS = "com.mdj.minibrowser.widget.ACTION_DOWNLOADS"
        const val EXTRA_WIDGET_ACTION = "com.mdj.minibrowser.widget.EXTRA_WIDGET_ACTION"

        private const val REQUEST_CODE_SEARCH = 4101
        private const val REQUEST_CODE_NEW_TAB = 4102
        private const val REQUEST_CODE_BOOKMARKS = 4103
        private const val REQUEST_CODE_DOWNLOADS = 4104
        private const val COMPACT_HEIGHT_THRESHOLD_DP = 88

        fun buildRemoteViews(
            context: Context,
            options: Bundle? = null
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_mdj_browser)

            val minHeightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110) ?: 110
            val showQuickActions = minHeightDp == 0 || minHeightDp >= COMPACT_HEIGHT_THRESHOLD_DP
            views.setViewVisibility(
                R.id.widget_quick_actions_row,
                if (showQuickActions) View.VISIBLE else View.GONE
            )

            views.setOnClickPendingIntent(
                R.id.widget_search_container,
                createActionPendingIntent(context, ACTION_WIDGET_SEARCH, REQUEST_CODE_SEARCH)
            )
            views.setOnClickPendingIntent(
                R.id.widget_action_new_tab,
                createActionPendingIntent(context, ACTION_WIDGET_NEW_TAB, REQUEST_CODE_NEW_TAB)
            )
            views.setOnClickPendingIntent(
                R.id.widget_action_bookmarks,
                createActionPendingIntent(context, ACTION_WIDGET_BOOKMARKS, REQUEST_CODE_BOOKMARKS)
            )
            views.setOnClickPendingIntent(
                R.id.widget_action_downloads,
                createActionPendingIntent(context, ACTION_WIDGET_DOWNLOADS, REQUEST_CODE_DOWNLOADS)
            )
            return views
        }

        fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            options: Bundle? = null
        ) {
            val views = buildRemoteViews(context, options)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        fun createLaunchIntent(context: Context, widgetAction: String): Intent {
            return Intent(context, MainActivity::class.java).apply {
                action = widgetAction
                data = Uri.parse("mdjwidget://launch/${widgetAction.substringAfterLast('.')}")
                putExtra(EXTRA_WIDGET_ACTION, widgetAction)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
        }

        private fun createActionPendingIntent(
            context: Context,
            widgetAction: String,
            requestCode: Int
        ): PendingIntent {
            val intent = createLaunchIntent(context, widgetAction)
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
