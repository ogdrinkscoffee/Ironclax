package com.kiosk.launcher.ui

import android.animation.ObjectAnimator
import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kiosk.launcher.R
import com.kiosk.launcher.admin.ClipboardGuardPolicy
import com.kiosk.launcher.admin.LockUnlockPolicy
import com.kiosk.launcher.data.KioskPreferences

object PinGate {

    fun prompt(
        activity: Activity,
        title: String = activity.getString(R.string.pin_title_admin),
        onSuccess: () -> Unit
    ) {
        val prefs = KioskPreferences(activity)
        showDialog(
            activity = activity,
            purpose = ClipboardGuardPolicy.EntryPurpose.UNLOCK_ADMIN,
            title = title,
            helperText = activity.getString(R.string.pin_helper_default),
            blockUnlockClipboard = prefs.blockPasswordClipboard,
            lockoutSeconds = { prefs.pinLockoutRemainingSeconds() },
            verifyPin = { prefs.checkPin(it) },
            onSuccessVerified = { prefs.resetPinFailures() },
            onFailedAttempt = { prefs.recordFailedPinAttempt() },
            onSuccess = onSuccess
        )
    }

    fun promptAppPassword(
        activity: Activity,
        appLabel: String,
        onSuccess: () -> Unit
    ) {
        val prefs = KioskPreferences(activity)
        val helperRes = if (prefs.hasAppAccessPin()) {
            R.string.app_pin_helper_custom
        } else {
            R.string.app_pin_helper_default
        }
        showDialog(
            activity = activity,
            purpose = ClipboardGuardPolicy.EntryPurpose.UNLOCK_APP,
            title = activity.getString(R.string.app_pin_title_fmt, appLabel),
            helperText = activity.getString(helperRes),
            blockUnlockClipboard = prefs.blockPasswordClipboard,
            lockoutSeconds = { prefs.appPinLockoutRemainingSeconds() },
            verifyPin = { prefs.checkAppAccessPin(it) },
            onSuccessVerified = { prefs.resetAppPinFailures() },
            onFailedAttempt = { prefs.recordFailedAppPinAttempt() },
            onSuccess = onSuccess
        )
    }

    fun promptSetSecret(
        context: Context,
        title: String,
        fieldLabel: String,
        hint: String,
        helperText: String,
        numericOnly: Boolean,
        validationError: String,
        resetLabel: String? = null,
        onReset: (() -> Unit)? = null,
        onSave: (String) -> Unit
    ) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_pin_entry, null)
        val inputRow = view.findViewById<View>(R.id.pinInputRow)
        val fieldLabelView = view.findViewById<TextView>(R.id.pinFieldLabel)
        val charCount = view.findViewById<TextView>(R.id.pinCharCount)
        val input = view.findViewById<PinEditText>(R.id.pinInput)
        val toggle = view.findViewById<Button>(R.id.pinShowToggle)
        val error = view.findViewById<TextView>(R.id.pinError)
        val helper = view.findViewById<TextView>(R.id.pinHelper)

        input.configureClipboardAndSelection(
            ClipboardGuardPolicy.allowsClipboardAndSelection(
                ClipboardGuardPolicy.EntryPurpose.SETUP_SECRET
            )
        )
        fieldLabelView.text = fieldLabel
        input.hint = hint
        helper.text = helperText
        input.filters = arrayOf(InputFilter.LengthFilter(LockUnlockPolicy.MAX_SECRET_LENGTH))
        attachCharCounter(context, input, charCount, LockUnlockPolicy.MAX_SECRET_LENGTH)

        fun applyInputType(revealed: Boolean) {
            val len = input.text?.length ?: 0
            val cursor = (input.selectionEnd.takeIf { it >= 0 } ?: len).coerceIn(0, len)
            input.inputType = when {
                numericOnly && revealed ->
                    InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_NORMAL
                numericOnly ->
                    InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                revealed ->
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                else ->
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            input.isSingleLine = true
            input.setHorizontallyScrolling(true)
            input.applyMonoTypography()
            input.setSelection(cursor.coerceIn(0, input.text?.length ?: 0))
        }

        var revealed = false
        applyInputType(false)
        toggle.setOnClickListener {
            revealed = !revealed
            applyInputType(revealed)
            toggle.setText(if (revealed) R.string.hide else R.string.show)
        }

        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setView(view)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save, null)
        if (!resetLabel.isNullOrBlank() && onReset != null) {
            builder.setNeutralButton(resetLabel) { _, _ -> onReset() }
        }
        val dialog = builder.create()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)

        dialog.setOnShowListener {
            AppearanceController.applyToDialog(dialog, KioskPreferences(context))
            val confirm = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
            confirm.setOnClickListener {
                val secret = input.text?.toString().orEmpty()
                val mode = if (numericOnly) LockUnlockPolicy.MODE_PIN else LockUnlockPolicy.MODE_PASSWORD
                if (!LockUnlockPolicy.isValidSecret(mode, secret)) {
                    error.text = validationError
                    error.visibility = View.VISIBLE
                    shake(inputRow)
                    input.requestFocus()
                    return@setOnClickListener
                }
                dialog.dismiss()
                onSave(secret)
            }
            input.setOnEditorActionListener { _, actionId, event ->
                val isDone = actionId == EditorInfo.IME_ACTION_DONE ||
                    (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
                if (isDone) {
                    confirm.performClick()
                    true
                } else {
                    false
                }
            }
            focusAndShowKeyboard(context, input)
        }

        dialog.show()
    }

    private fun showDialog(
        activity: Activity,
        purpose: ClipboardGuardPolicy.EntryPurpose,
        title: String,
        helperText: String,
        blockUnlockClipboard: Boolean,
        lockoutSeconds: () -> Int,
        verifyPin: (String) -> Boolean,
        onSuccessVerified: () -> Unit,
        onFailedAttempt: () -> Int,
        onSuccess: () -> Unit
    ) {
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_pin_entry, null)
        val inputRow = view.findViewById<View>(R.id.pinInputRow)
        val charCount = view.findViewById<TextView>(R.id.pinCharCount)
        val input = view.findViewById<PinEditText>(R.id.pinInput)
        val toggle = view.findViewById<Button>(R.id.pinShowToggle)
        val error = view.findViewById<TextView>(R.id.pinError)
        val helper = view.findViewById<TextView>(R.id.pinHelper)

        input.filters = arrayOf(InputFilter.LengthFilter(KioskPreferences.MAX_PIN_LENGTH))
        input.configureClipboardAndSelection(
            ClipboardGuardPolicy.allowsClipboardAndSelection(purpose, blockUnlockClipboard)
        )
        helper.text = helperText
        attachCharCounter(activity, input, charCount, KioskPreferences.MAX_PIN_LENGTH)

        fun applyInputType(revealed: Boolean) {
            val len = input.text?.length ?: 0
            val cursor = (input.selectionEnd.takeIf { it >= 0 } ?: len).coerceIn(0, len)
            input.inputType = if (revealed) {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            } else {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            input.isSingleLine = true
            input.setHorizontallyScrolling(true)
            input.applyMonoTypography()
            input.setSelection(cursor.coerceIn(0, input.text?.length ?: 0))
        }

        var revealed = false
        applyInputType(false)
        toggle.setOnClickListener {
            revealed = !revealed
            applyInputType(revealed)
            toggle.setText(if (revealed) R.string.hide else R.string.show)
        }

        val initialLockSecs = lockoutSeconds()
        if (initialLockSecs > 0) {
            error.text = activity.getString(R.string.pin_error_locked_fmt, initialLockSecs)
            error.visibility = View.VISIBLE
        }

        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setView(view)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.unlock, null)
            .create()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)

        dialog.setOnShowListener {
            AppearanceController.applyToDialog(dialog, KioskPreferences(activity))
            val confirm = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
            confirm.setOnClickListener {
                val lockSecs = lockoutSeconds()
                if (lockSecs > 0) {
                    error.text = activity.getString(R.string.pin_error_locked_fmt, lockSecs)
                    error.visibility = View.VISIBLE
                    shake(inputRow)
                    return@setOnClickListener
                }

                val pin = input.text?.toString().orEmpty()
                if (pin.length < KioskPreferences.MIN_PIN_LENGTH ||
                    pin.length > KioskPreferences.MAX_PIN_LENGTH ||
                    pin.isBlank()
                ) {
                    error.setText(R.string.pin_error_length)
                    error.visibility = View.VISIBLE
                    shake(inputRow)
                    return@setOnClickListener
                }

                if (verifyPin(pin)) {
                    inputRow.hapticConfirm()
                    onSuccessVerified()
                    dialog.dismiss()
                    onSuccess()
                } else {
                    val lockedFor = onFailedAttempt()
                    error.text = if (lockedFor > 0) {
                        activity.getString(R.string.pin_error_locked_fmt, lockedFor)
                    } else {
                        activity.getString(R.string.pin_error_incorrect)
                    }
                    error.visibility = View.VISIBLE
                    shake(inputRow)
                    input.text?.clear()
                    input.requestFocus()
                }
            }
            input.setOnEditorActionListener { _, actionId, event ->
                val isDone = actionId == EditorInfo.IME_ACTION_DONE ||
                    (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
                if (isDone) {
                    confirm.performClick()
                    true
                } else {
                    false
                }
            }
            focusAndShowKeyboard(activity, input)
        }

        dialog.show()
    }

    private fun attachCharCounter(
        context: Context,
        input: PinEditText,
        counterView: TextView,
        maxLength: Int
    ) {
        counterView.applyMonoTypography()
        fun updateCount(length: Int) {
            counterView.text = context.getString(R.string.pin_char_count_fmt, length, maxLength)
            counterView.setTextColor(
                context.colorOf(if (length >= maxLength) R.color.accent else R.color.text_secondary)
            )
        }
        updateCount(input.text?.length ?: 0)
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                updateCount(s?.length ?: 0)
            }
        })
    }

    private fun focusAndShowKeyboard(context: Context, input: PinEditText) {
        input.requestFocus()
        input.post {
            val imm = context.getSystemService(InputMethodManager::class.java)
            imm?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun shake(target: View) {
        target.hapticReject()
        if (target.context.isReducedMotionEnabled()) return
        ObjectAnimator.ofFloat(
            target,
            "translationX",
            0f, 18f, -18f, 14f, -14f, 8f, -8f, 0f
        ).apply {
            duration = 320L
            start()
        }
    }
}
