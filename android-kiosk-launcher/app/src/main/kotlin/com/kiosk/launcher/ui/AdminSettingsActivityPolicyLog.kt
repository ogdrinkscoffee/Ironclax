package com.kiosk.launcher.ui

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.kiosk.launcher.R

/** Quiet policy activity log stub so Admin Settings stays clean without runtime log dumps. */
private var quietStub: TextView? = null

val AdminSettingsActivity.policyLog: TextView
    get() {
        return quietStub ?: TextView(this).also {
            it.visibility = View.GONE
            quietStub = it
        }
    }

private const val POLICY_LOG_TAG = "admin_policy_log"
