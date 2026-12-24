package com.kiosk.launcher.ui

import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.text.InputFilter
import android.util.AttributeSet
import android.view.ActionMode
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.view.ViewCompat
import androidx.core.view.inputmethod.EditorInfoCompat
import com.kiosk.launcher.admin.ClipboardGuardPolicy

/**
 * Password/PIN field that allows copy/cut/paste/select-all/clipboard by default (so users
 * can paste long passcodes right away), and locks down copy, cut, paste, select-all,
 * drag/autofill, and clipboard insertion when blocked on unlock prompts via Admin Settings.
 */
class PinEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = androidx.appcompat.R.attr.editTextStyle
) : AppCompatEditText(context, attrs, defStyleAttr) {

    private var pasteGuardReady: Boolean = false
    private var allowClipboardAndSelection: Boolean = true

    private val bulkPasteBlockingFilter = InputFilter { source, start, end, dest, dstart, dend ->
        if (allowClipboardAndSelection) return@InputFilter null
        val replaced = if (dstart in 0..dend && dend <= dest.length) {
            dest.subSequence(dstart, dend)
        } else {
            ""
        }
        val clipText = readPrimaryClipboardText()
        if (ClipboardGuardPolicy.shouldRejectBulkPaste(source, start, end, replaced, clipText)) {
            replaced
        } else {
            null
        }
    }

    init {
        pasteGuardReady = true
    }

    override fun isLongClickable(): Boolean {
        if (pasteGuardReady && !allowClipboardAndSelection) return false
        return super.isLongClickable()
    }

    override fun setLongClickable(longClickable: Boolean) {
        if (pasteGuardReady && !allowClipboardAndSelection) {
            super.setLongClickable(false)
            return
        }
        super.setLongClickable(longClickable)
    }

    override fun performLongClick(): Boolean {
        if (pasteGuardReady && !allowClipboardAndSelection) return false
        return super.performLongClick()
    }

    override fun performLongClick(x: Float, y: Float): Boolean {
        if (pasteGuardReady && !allowClipboardAndSelection) return false
        return super.performLongClick(x, y)
    }

    fun configureClipboardAndSelection(allowed: Boolean) {
        allowClipboardAndSelection = allowed
        if (allowed) {
            setOnLongClickListener(null)
            super.setLongClickable(true)
            setOnDragListener(null)
            customSelectionActionModeCallback = null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                customInsertionActionModeCallback = null
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_AUTO
            }
            imeOptions = EditorInfo.IME_ACTION_DONE
            ViewCompat.setOnReceiveContentListener(this, null, null)
        } else {
            setOnLongClickListener { true }
            super.setLongClickable(false)
            setOnDragListener { _, _ -> true }
            customSelectionActionModeCallback = NO_OP_ACTION_MODE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                customInsertionActionModeCallback = NO_OP_ACTION_MODE
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            }
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            ViewCompat.setOnReceiveContentListener(this, BLOCKED_MIME_TYPES) { _, _ -> null }
        }
        applyEffectiveFilters(filters)
    }

    override fun setFilters(filters: Array<InputFilter>?) {
        if (!pasteGuardReady) {
            super.setFilters(filters ?: emptyArray())
            return
        }
        applyEffectiveFilters(filters)
    }

    override fun setInputType(type: Int) {
        super.setInputType(type)
        if (!pasteGuardReady) return
        if (allowClipboardAndSelection) {
            super.setLongClickable(true)
            setOnLongClickListener(null)
            setOnDragListener(null)
            customSelectionActionModeCallback = null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                customInsertionActionModeCallback = null
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_AUTO
            }
            imeOptions = EditorInfo.IME_ACTION_DONE
            ViewCompat.setOnReceiveContentListener(this, null, null)
        } else {
            customSelectionActionModeCallback = NO_OP_ACTION_MODE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                customInsertionActionModeCallback = NO_OP_ACTION_MODE
            }
            super.setLongClickable(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            }
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        applyEffectiveFilters(filters)
    }

    override fun onTextContextMenuItem(id: Int): Boolean {
        if (!allowClipboardAndSelection && ClipboardGuardPolicy.isBlockedTextContextMenuAction(id)) {
            return false
        }
        val handled = super.onTextContextMenuItem(id)
        if (!handled && allowClipboardAndSelection &&
            (id == android.R.id.paste || id == android.R.id.pasteAsPlainText)
        ) {
            val clipText = readPrimaryClipboardText() ?: return false
            val editable = text ?: return false
            val start = selectionStart.coerceIn(0, editable.length)
            val end = selectionEnd.coerceIn(0, editable.length)
            val min = minOf(start, end)
            val max = maxOf(start, end)
            editable.replace(min, max, clipText)
            setSelection((min + clipText.length).coerceIn(0, editable.length))
            return true
        }
        return handled
    }

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent?): Boolean {
        if (!allowClipboardAndSelection && event != null && isBlockedShortcut(keyCode, event)) {
            return true
        }
        return super.onKeyShortcut(keyCode, event)
    }

    override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
        if (!allowClipboardAndSelection && event != null && isBlockedShortcut(event.keyCode, event)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val base = super.onCreateInputConnection(outAttrs) ?: return null
        if (allowClipboardAndSelection) {
            outAttrs.imeOptions = outAttrs.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING.inv()
            return base
        }

        outAttrs.imeOptions = outAttrs.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        EditorInfoCompat.setContentMimeTypes(outAttrs, emptyArray())

        return object : InputConnectionWrapper(base, true) {
            override fun performContextMenuAction(id: Int): Boolean {
                if (ClipboardGuardPolicy.isBlockedTextContextMenuAction(id)) {
                    return false
                }
                return super.performContextMenuAction(id)
            }
        }
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        if (pasteGuardReady && !allowClipboardAndSelection && selStart != selEnd) {
            post {
                val currentText = text ?: return@post
                if (!allowClipboardAndSelection && selectionStart != selectionEnd) {
                    setSelection(selectionEnd.coerceIn(0, currentText.length))
                }
            }
        }
    }

    private fun applyEffectiveFilters(sourceFilters: Array<InputFilter>?) {
        val clean = (sourceFilters ?: emptyArray())
            .filterNot { it === bulkPasteBlockingFilter }
            .toTypedArray()
        val combined = if (allowClipboardAndSelection) {
            clean
        } else {
            arrayOf(bulkPasteBlockingFilter) + clean
        }
        super.setFilters(combined)
    }

    private fun isBlockedShortcut(keyCode: Int, event: KeyEvent): Boolean =
        ClipboardGuardPolicy.isBlockedClipboardShortcut(
            keyCode = keyCode,
            isCtrlPressed = event.isCtrlPressed,
            isShiftPressed = event.isShiftPressed
        )

    private fun readPrimaryClipboardText(): CharSequence? = runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = cm?.primaryClip
        if (clip != null && clip.itemCount > 0) clip.getItemAt(0).text else null
    }.getOrNull()

    private companion object {
        // ViewCompat.setOnReceiveContentListener forbids MIME types starting with '*'.
        val BLOCKED_MIME_TYPES = arrayOf(
            "text/*",
            "image/*",
            "audio/*",
            "video/*",
            "application/*"
        )

        val NO_OP_ACTION_MODE = object : ActionMode.Callback {
            override fun onCreateActionMode(mode: ActionMode?, menu: Menu?): Boolean = false
            override fun onPrepareActionMode(mode: ActionMode?, menu: Menu?): Boolean = false
            override fun onActionItemClicked(mode: ActionMode?, item: MenuItem?): Boolean = false
            override fun onDestroyActionMode(mode: ActionMode?) = Unit
        }
    }
}
