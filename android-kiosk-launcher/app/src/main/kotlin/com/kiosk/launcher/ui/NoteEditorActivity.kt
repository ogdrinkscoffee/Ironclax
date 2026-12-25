package com.kiosk.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kiosk.launcher.R
import com.kiosk.launcher.data.AppThemePalette
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.NoteHelpers
import com.kiosk.launcher.selfimprovement.Notebooks
import com.kiosk.launcher.selfimprovement.RichNoteHtml
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import org.json.JSONObject
import java.util.Locale

/**
 * Full-screen distraction-free rich Notes editor backed by a locked-down offline WYSIWYG WebView
 * matching the website editor: font family/size, inline styles (B/I/U/S/code), headings,
 * bullet & numbered lists, interactive checkboxes, quotes, dividers, tables (+Row/+Col),
 * `/` slash-command menu, full-screen focus mode, rich templates, live word count, and
 * lossless HTML/font cloud sync.
 */
class NoteEditorActivity : AppCompatActivity() {

    private data class SlashCommand(
        val id: String,
        val labelRes: Int,
        val hint: String
    )

    private lateinit var prefs: KioskPreferences
    private lateinit var repo: SelfImprovementRepository
    private lateinit var palette: AppThemePalette.ResolvedPalette

    private lateinit var toolbar: MaterialToolbar
    private lateinit var focusHeader: View
    private lateinit var focusTitlePreview: TextView
    private lateinit var metaContainer: View
    private lateinit var bottomBar: View
    private lateinit var bottomDivider: View
    private lateinit var metaDivider: View
    private lateinit var notebookGroup: ChipGroup
    private lateinit var titleInput: EditText
    private lateinit var tagsInput: EditText
    private lateinit var webEditor: WebView
    private lateinit var slashMenu: View
    private lateinit var slashMenuTitle: TextView
    private lateinit var slashMenuItems: LinearLayout
    private lateinit var slashHint: TextView
    private lateinit var wordCountText: TextView

    private lateinit var pinBtn: MaterialButton
    private lateinit var deleteBtn: MaterialButton
    private lateinit var focusBtn: MaterialButton
    private lateinit var fontFamilyBtn: MaterialButton
    private lateinit var fontSizeBtn: MaterialButton

    private lateinit var fmtBold: MaterialButton
    private lateinit var fmtItalic: MaterialButton
    private lateinit var fmtUnderline: MaterialButton
    private lateinit var fmtStrike: MaterialButton
    private lateinit var fmtH1: MaterialButton
    private lateinit var fmtH2: MaterialButton
    private lateinit var fmtBullet: MaterialButton
    private lateinit var fmtNumbered: MaterialButton
    private lateinit var fmtQuote: MaterialButton

    private var noteId: String? = null
    private var selectedNotebook: String = Notebooks.DIARY
    private var selectedFontFamily: String = RichNoteHtml.FONT_SANS
    private var selectedFontSize: String = RichNoteHtml.SIZE_BASE
    private var pinned: Boolean = false
    private var deleted: Boolean = false
    private var distractionFree: Boolean = false
    private var editorReady: Boolean = false

    @Volatile
    private var currentHtml: String = ""

    private val slashCommands = listOf(
        SlashCommand("h1", R.string.note_fmt_h1, "h1"),
        SlashCommand("h2", R.string.note_fmt_h2, "h2"),
        SlashCommand("bullet", R.string.note_fmt_bullet, "list"),
        SlashCommand("numbered", R.string.note_fmt_numbered, "1."),
        SlashCommand("check", R.string.note_fmt_check, "todo"),
        SlashCommand("quote", R.string.note_fmt_quote, "quote"),
        SlashCommand("code", R.string.note_fmt_code, "code"),
        SlashCommand("table", R.string.note_fmt_table, "table"),
        SlashCommand("divider", R.string.note_fmt_divider, "hr"),
        SlashCommand("date", R.string.note_fmt_date, "date")
    )

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppScaleContextWrapper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = KioskPreferences(this)
        AppearanceController.applyGlobalTheme(this, prefs)
        palette = AppearanceController.palette(this, prefs)
        setContentView(R.layout.activity_note_editor)
        val root = findViewById<View>(R.id.noteEditorRoot)
        applyEdgeToEdge(root, root)

        repo = SelfImprovementRepository(this)
        bindViews()
        applyChromePalette()

        toolbar.setNavigationIcon(R.drawable.ic_chevron_down)
        toolbar.setNavigationOnClickListener { saveAndClose() }

        noteId = intent.getStringExtra(EXTRA_NOTE_ID)?.takeIf { it.isNotBlank() }
        val existing = noteId?.let { id -> repo.notes().firstOrNull { it.id == id } }

        if (existing != null) {
            selectedNotebook = existing.notebook
            selectedFontFamily = RichNoteHtml.normalizeFontFamily(existing.fontFamily)
            selectedFontSize = RichNoteHtml.normalizeFontSize(existing.fontSize)
            pinned = existing.pinned
            titleInput.setText(existing.title)
            tagsInput.setText(existing.tags.joinToString(", "))
            currentHtml = RichNoteHtml.ensureHtml(existing.body)
            deleteBtn.visibility = View.VISIBLE
        } else {
            selectedNotebook = intent.getStringExtra(EXTRA_INITIAL_NOTEBOOK)
                ?.takeIf { Notebooks.ALL.contains(it) } ?: Notebooks.DIARY
            selectedFontFamily = RichNoteHtml.normalizeFontFamily(
                intent.getStringExtra(EXTRA_INITIAL_FONT_FAMILY)
            )
            selectedFontSize = RichNoteHtml.normalizeFontSize(
                intent.getStringExtra(EXTRA_INITIAL_FONT_SIZE)
            )
            intent.getStringExtra(EXTRA_INITIAL_TITLE)?.let { titleInput.setText(it) }
            intent.getStringExtra(EXTRA_INITIAL_BODY)?.let {
                currentHtml = RichNoteHtml.ensureHtml(it)
            }
            intent.getStringExtra(EXTRA_INITIAL_TAGS)?.let { tagsInput.setText(it) }
        }

        buildNotebookChips()
        updatePinButton()
        updateTypographyButtons()
        updateWordCount()
        setupWebEditor()
        wireControls()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    slashMenu.visibility == View.VISIBLE -> {
                        slashMenu.visibility = View.GONE
                        evalJs("window.IronclaxEditor && window.IronclaxEditor.dismissSlash();")
                    }
                    distractionFree -> setDistractionFree(false)
                    else -> saveAndClose()
                }
            }
        })
    }

    override fun onPause() {
        super.onPause()
        if (!deleted) {
            saveNote(showFeedback = false)
        }
    }

    override fun onDestroy() {
        runCatching {
            webEditor.removeJavascriptInterface(JS_BRIDGE_NAME)
            webEditor.stopLoading()
            webEditor.destroy()
        }
        super.onDestroy()
    }

    private fun bindViews() {
        toolbar = findViewById(R.id.neToolbar)
        focusHeader = findViewById(R.id.neFocusHeader)
        focusTitlePreview = findViewById(R.id.neFocusTitlePreview)
        metaContainer = findViewById(R.id.neMetaContainer)
        bottomBar = findViewById(R.id.neBottomBar)
        bottomDivider = findViewById(R.id.neBottomDivider)
        metaDivider = findViewById(R.id.neMetaDivider)
        notebookGroup = findViewById(R.id.neNotebookGroup)
        titleInput = findViewById(R.id.neTitleInput)
        tagsInput = findViewById(R.id.neTagsInput)
        webEditor = findViewById(R.id.neWebEditor)
        slashMenu = findViewById(R.id.neSlashMenu)
        slashMenuTitle = findViewById(R.id.neSlashMenuTitle)
        slashMenuItems = findViewById(R.id.neSlashMenuItems)
        slashHint = findViewById(R.id.neSlashHint)
        wordCountText = findViewById(R.id.neWordCount)

        pinBtn = findViewById(R.id.nePinBtn)
        deleteBtn = findViewById(R.id.neDeleteBtn)
        focusBtn = findViewById(R.id.neFocusBtn)
        fontFamilyBtn = findViewById(R.id.neFmtFontFamily)
        fontSizeBtn = findViewById(R.id.neFmtFontSize)

        fmtBold = findViewById(R.id.neFmtBold)
        fmtItalic = findViewById(R.id.neFmtItalic)
        fmtUnderline = findViewById(R.id.neFmtUnderline)
        fmtStrike = findViewById(R.id.neFmtStrike)
        fmtH1 = findViewById(R.id.neFmtH1)
        fmtH2 = findViewById(R.id.neFmtH2)
        fmtBullet = findViewById(R.id.neFmtBullet)
        fmtNumbered = findViewById(R.id.neFmtNumbered)
        fmtQuote = findViewById(R.id.neFmtQuote)

        fmtUnderline.paintFlags = fmtUnderline.paintFlags or Paint.UNDERLINE_TEXT_FLAG
        fmtStrike.paintFlags = fmtStrike.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
    }

    private fun applyChromePalette() {
        findViewById<View>(R.id.noteEditorRoot)?.setBackgroundColor(palette.windowBg)
        toolbar.setBackgroundColor(palette.windowBg)
        toolbar.setTitleTextColor(palette.primaryText)
        toolbar.setNavigationIconTint(palette.primaryText)
        focusHeader.setBackgroundColor(palette.windowBg)
        focusTitlePreview.setTextColor(palette.secondaryText)
        metaDivider.setBackgroundColor(palette.divider)
        bottomBar.setBackgroundColor(palette.cardBg)
        bottomDivider.setBackgroundColor(palette.divider)
        slashHint.setTextColor(palette.secondaryText)
        wordCountText.setTextColor(palette.secondaryText)
        titleInput.setTextColor(palette.primaryText)
        titleInput.setHintTextColor(palette.secondaryText)
        tagsInput.setTextColor(palette.uiAccent)
        tagsInput.setHintTextColor(palette.secondaryText)
        slashMenu.background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(palette.cardBg)
            setStroke(dp(1), palette.cardStroke)
        }
        slashMenuTitle.setTextColor(palette.secondaryText)
        webEditor.setBackgroundColor(palette.windowBg)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebEditor() {
        webEditor.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            blockNetworkImage = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_NO_CACHE
            defaultTextEncodingName = "UTF-8"
        }
        webEditor.addJavascriptInterface(EditorBridge(), JS_BRIDGE_NAME)
        webEditor.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                // Keep the editor strictly offline inside kiosk mode.
                return true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                initEditorContent()
            }
        }
        webEditor.loadUrl(EDITOR_ASSET_URL)
    }

    private fun initEditorContent() {
        val config = JSONObject()
            .put("html", currentHtml)
            .put("fontFamily", selectedFontFamily)
            .put("fontSize", selectedFontSize)
            .put("placeholder", getString(R.string.note_body_hint))
            .put("theme", buildThemeJson())
            .put(
                "labels",
                JSONObject()
                    .put("tableCol1", getString(R.string.note_table_col_1))
                    .put("tableCol2", getString(R.string.note_table_col_2))
                    .put("tableCol3", getString(R.string.note_table_col_3))
                    .put("tableRow1a", getString(R.string.note_table_row_1a))
                    .put("tableRow1b", getString(R.string.note_table_row_1b))
                    .put("tableRow1c", getString(R.string.note_table_row_1c))
                    .put("tableRow2a", getString(R.string.note_table_row_2a))
                    .put("tableRow2b", getString(R.string.note_table_row_2b))
                    .put("tableRow2c", getString(R.string.note_table_row_2c))
                    .put("newCell", getString(R.string.note_table_new_cell))
                    .put("newColumn", getString(R.string.note_table_new_col))
                    .put("newValue", getString(R.string.note_table_new_val))
                    .put("actionItem", getString(R.string.note_action_item_default))
                    .put("codeSample", getString(R.string.note_code_sample))
            )
        evalJs("window.IronclaxEditor && window.IronclaxEditor.init($config);")
    }

    private fun buildThemeJson(): JSONObject {
        val isRtl = AppearanceController.isEffectiveArabic(this, prefs)
        val isDark = palette.isDark
        val quoteBg = if (isDark) "rgba(255,255,255,0.05)" else toHex(palette.surfaceAlt)
        val quoteFg = if (isDark) "#cbd5e1" else toHex(palette.secondaryText)
        val codeBg = toHex(palette.surfaceAlt)
        val codeFg = toHex(palette.uiAccent)
        return JSONObject()
            .put("bg", toHex(palette.windowBg))
            .put("text", toHex(palette.primaryText))
            .put("textMuted", toHex(palette.secondaryText))
            .put("surfaceAlt", toHex(palette.surfaceAlt))
            .put("border", toHex(palette.divider))
            .put("accent", toHex(palette.uiAccent))
            .put("codeBg", codeBg)
            .put("codeFg", codeFg)
            .put("quoteBg", quoteBg)
            .put("quoteFg", quoteFg)
            .put("thBg", toHex(palette.surfaceAlt))
            .put("thFg", toHex(palette.primaryText))
            .put("isRtl", isRtl)
    }

    private fun toHex(color: Int): String = String.format(Locale.US, "#%06X", 0xFFFFFF and color)

    private fun wireControls() {
        pinBtn.setOnClickListener {
            it.hapticTick()
            pinned = !pinned
            updatePinButton()
        }
        focusBtn.setOnClickListener {
            it.hapticTick()
            setDistractionFree(!distractionFree)
        }
        findViewById<View>(R.id.neExitFocusBtn).setOnClickListener {
            it.hapticTick()
            setDistractionFree(false)
        }
        deleteBtn.setOnClickListener {
            val id = noteId ?: return@setOnClickListener
            val d = MaterialAlertDialogBuilder(this)
                .setTitle(R.string.note_delete_title)
                .setMessage(R.string.note_delete_body)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.btn_delete) { _, _ ->
                    repo.removeNote(id)
                    deleted = true
                    Toast.makeText(this, R.string.note_deleted_toast, Toast.LENGTH_SHORT).show()
                    finish()
                }
                .create()
            d.setOnShowListener { AppearanceController.applyToDialog(d, prefs) }
            d.show()
        }
        findViewById<View>(R.id.neSaveBtn).setOnClickListener {
            it.hapticConfirm()
            saveNoteWithSync {
                Toast.makeText(this, R.string.note_saved_toast, Toast.LENGTH_SHORT).show()
                finish()
            }
        }

        findViewById<View>(R.id.neTplJournal).setOnClickListener {
            it.hapticTick()
            applyTemplate(
                notebook = Notebooks.DIARY,
                title = getString(R.string.note_tpl_journal_title, repo.todayIso()),
                htmlBody = buildJournalTemplateHtml(),
                tags = "journal"
            )
        }
        findViewById<View>(R.id.neTplGoals).setOnClickListener {
            it.hapticTick()
            applyTemplate(
                notebook = Notebooks.GOALS,
                title = getString(R.string.note_tpl_goals_title),
                htmlBody = buildGoalsTemplateHtml(),
                tags = "goals"
            )
        }
        findViewById<View>(R.id.neTplReflection).setOnClickListener {
            it.hapticTick()
            applyTemplate(
                notebook = Notebooks.URGE,
                title = getString(R.string.note_tpl_reflection_title, repo.todayIso()),
                htmlBody = buildReflectionTemplateHtml(),
                tags = "reflection"
            )
        }

        fontFamilyBtn.setOnClickListener {
            it.hapticTick()
            showFontFamilyPicker()
        }
        fontSizeBtn.setOnClickListener {
            it.hapticTick()
            showFontSizePicker()
        }

        fmtBold.setOnClickListener { execFormat("bold") }
        fmtItalic.setOnClickListener { execFormat("italic") }
        fmtUnderline.setOnClickListener { execFormat("underline") }
        fmtStrike.setOnClickListener { execFormat("strikeThrough") }
        fmtH1.setOnClickListener { execFormat("formatBlock", "H1") }
        fmtH2.setOnClickListener { execFormat("formatBlock", "H2") }
        fmtBullet.setOnClickListener { execFormat("insertUnorderedList") }
        fmtNumbered.setOnClickListener { execFormat("insertOrderedList") }
        fmtQuote.setOnClickListener { execFormat("formatBlock", "BLOCKQUOTE") }

        findViewById<View>(R.id.neFmtCheck).setOnClickListener {
            it.hapticTick()
            evalJs("window.IronclaxEditor && window.IronclaxEditor.insertCheckbox();")
        }
        findViewById<View>(R.id.neFmtCode).setOnClickListener {
            it.hapticTick()
            evalJs("window.IronclaxEditor && window.IronclaxEditor.insertCode();")
        }
        findViewById<View>(R.id.neFmtDivider).setOnClickListener {
            execFormat("insertHorizontalRule")
        }
        findViewById<View>(R.id.neFmtTable).setOnClickListener {
            it.hapticTick()
            evalJs("window.IronclaxEditor && window.IronclaxEditor.insertTable();")
        }
        findViewById<View>(R.id.neFmtAddRow).setOnClickListener {
            it.hapticTick()
            evalJs("window.IronclaxEditor && window.IronclaxEditor.addTableRow();")
        }
        findViewById<View>(R.id.neFmtAddCol).setOnClickListener {
            it.hapticTick()
            evalJs("window.IronclaxEditor && window.IronclaxEditor.addTableColumn();")
        }
        findViewById<View>(R.id.neFmtDate).setOnClickListener {
            it.hapticTick()
            val today = JSONObject.quote(repo.todayIso())
            evalJs("window.IronclaxEditor && window.IronclaxEditor.insertDate($today);")
        }
    }

    private fun execFormat(cmd: String, value: String? = null) {
        window.decorView.hapticTick()
        val jsCmd = JSONObject.quote(cmd)
        val jsCall = if (value != null) {
            "window.IronclaxEditor && window.IronclaxEditor.exec($jsCmd, ${JSONObject.quote(value)});"
        } else {
            "window.IronclaxEditor && window.IronclaxEditor.exec($jsCmd);"
        }
        evalJs(jsCall)
    }

    private fun setDistractionFree(enabled: Boolean) {
        distractionFree = enabled
        toolbar.visibility = if (enabled) View.GONE else View.VISIBLE
        metaContainer.visibility = if (enabled) View.GONE else View.VISIBLE
        focusHeader.visibility = if (enabled) View.VISIBLE else View.GONE
        focusTitlePreview.text = titleInput.text?.toString()?.trim()
            ?.takeIf { it.isNotEmpty() } ?: getString(R.string.note_untitled)
        focusBtn.setText(if (enabled) R.string.note_focus_exit else R.string.note_focus_enter)
    }

    private fun showFontFamilyPicker() {
        val codes = RichNoteHtml.FONT_FAMILIES
        val labels = arrayOf(
            getString(R.string.note_font_sans),
            getString(R.string.note_font_serif),
            getString(R.string.note_font_mono)
        )
        val checked = codes.indexOf(selectedFontFamily).coerceAtLeast(0)
        val d = MaterialAlertDialogBuilder(this)
            .setTitle(fontFamilyBtn.text)
            .setSingleChoiceItems(labels, checked) { dlg, which ->
                selectedFontFamily = codes[which]
                updateTypographyButtons()
                evalJs("window.IronclaxEditor && window.IronclaxEditor.setFontFamily(${JSONObject.quote(selectedFontFamily)});")
                dlg.dismiss()
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .create()
        d.setOnShowListener { AppearanceController.applyToDialog(d, prefs) }
        d.show()
    }

    private fun showFontSizePicker() {
        val codes = RichNoteHtml.FONT_SIZES
        val labels = arrayOf(
            getString(R.string.note_size_sm),
            getString(R.string.note_size_base),
            getString(R.string.note_size_lg),
            getString(R.string.note_size_xl)
        )
        val checked = codes.indexOf(selectedFontSize).coerceAtLeast(1)
        val d = MaterialAlertDialogBuilder(this)
            .setTitle(fontSizeBtn.text)
            .setSingleChoiceItems(labels, checked) { dlg, which ->
                selectedFontSize = codes[which]
                updateTypographyButtons()
                evalJs("window.IronclaxEditor && window.IronclaxEditor.setFontSize(${JSONObject.quote(selectedFontSize)});")
                dlg.dismiss()
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .create()
        d.setOnShowListener { AppearanceController.applyToDialog(d, prefs) }
        d.show()
    }

    private fun updateTypographyButtons() {
        fontFamilyBtn.setText(
            when (selectedFontFamily) {
                RichNoteHtml.FONT_SERIF -> R.string.note_font_serif
                RichNoteHtml.FONT_MONO -> R.string.note_font_mono
                else -> R.string.note_font_sans
            }
        )
        fontSizeBtn.setText(
            when (selectedFontSize) {
                RichNoteHtml.SIZE_SM -> R.string.note_size_sm
                RichNoteHtml.SIZE_LG -> R.string.note_size_lg
                RichNoteHtml.SIZE_XL -> R.string.note_size_xl
                else -> R.string.note_size_base
            }
        )
    }

    private fun renderSlashMenu(query: String) {
        val q = query.trim().lowercase(Locale.ROOT)
        val matches = if (q.isEmpty()) {
            slashCommands
        } else {
            slashCommands.filter { cmd ->
                getString(cmd.labelRes).lowercase(Locale.ROOT).contains(q) ||
                    cmd.id.contains(q) ||
                    cmd.hint.contains(q)
            }
        }
        if (matches.isEmpty()) {
            slashMenu.visibility = View.GONE
            return
        }
        slashMenuItems.removeAllViews()
        matches.forEach { cmd ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(9), dp(10), dp(9))
                isClickable = true
                isFocusable = true
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(Color.TRANSPARENT)
                }
                setOnClickListener {
                    it.hapticTick()
                    slashMenu.visibility = View.GONE
                    val jsId = JSONObject.quote(cmd.id)
                    val jsDate = JSONObject.quote(repo.todayIso())
                    evalJs("window.IronclaxEditor && window.IronclaxEditor.executeSlashCommand($jsId, $jsDate);")
                }
            }
            row.addView(TextView(this).apply {
                text = getString(cmd.labelRes)
                textSize = 13.5f
                setTextColor(palette.primaryText)
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(this).apply {
                text = "/${cmd.hint}"
                textSize = 11f
                typeface = android.graphics.Typeface.MONOSPACE
                setTextColor(palette.secondaryText)
            })
            slashMenuItems.addView(row)
        }
        slashMenu.visibility = View.VISIBLE
    }

    private fun applyFormatState(jsonRaw: String) {
        val obj = runCatching { JSONObject(jsonRaw) }.getOrNull() ?: return
        val block = obj.optString("block", "")
        styleFormatPill(fmtBold, obj.optBoolean("bold"))
        styleFormatPill(fmtItalic, obj.optBoolean("italic"))
        styleFormatPill(fmtUnderline, obj.optBoolean("underline"))
        styleFormatPill(fmtStrike, obj.optBoolean("strike"))
        styleFormatPill(fmtBullet, obj.optBoolean("ul"))
        styleFormatPill(fmtNumbered, obj.optBoolean("ol"))
        styleFormatPill(fmtH1, block == "H1")
        styleFormatPill(fmtH2, block == "H2")
        styleFormatPill(fmtQuote, block == "BLOCKQUOTE")
    }

    private fun styleFormatPill(btn: MaterialButton, active: Boolean) {
        if (active) {
            btn.backgroundTintList = ColorStateList.valueOf(palette.accentSoft)
            btn.strokeColor = ColorStateList.valueOf(palette.uiAccent)
            btn.strokeWidth = dp(1)
            btn.setTextColor(palette.uiAccent)
        } else {
            btn.backgroundTintList = ColorStateList.valueOf(palette.pillBg)
            btn.strokeColor = ColorStateList.valueOf(palette.pillStroke)
            btn.strokeWidth = dp(1)
            btn.setTextColor(palette.primaryText)
        }
    }

    private fun buildJournalTemplateHtml(): String =
        RichNoteHtml.plainTextToHtml(getString(R.string.note_tpl_journal_body))

    private fun buildGoalsTemplateHtml(): String {
        val base = RichNoteHtml.plainTextToHtml(getString(R.string.note_tpl_goals_body))
        val today = RichNoteHtml.escapeHtml(repo.todayIso())
        val col1 = RichNoteHtml.escapeHtml(getString(R.string.note_table_col_1))
        val col2 = RichNoteHtml.escapeHtml(getString(R.string.note_table_col_2))
        val col3 = RichNoteHtml.escapeHtml(getString(R.string.note_table_col_3))
        val r1a = RichNoteHtml.escapeHtml(getString(R.string.note_table_row_1a))
        val r1c = RichNoteHtml.escapeHtml(getString(R.string.note_table_row_1c))
        val r2a = RichNoteHtml.escapeHtml(getString(R.string.note_table_row_2a))
        val r2c = RichNoteHtml.escapeHtml(getString(R.string.note_table_row_2c))
        return base +
            "<table><thead><tr><th>$col1</th><th>$col2</th><th>$col3</th></tr></thead>" +
            "<tbody><tr><td>$r1a</td><td>$today</td><td>$r1c</td></tr>" +
            "<tr><td>$r2a</td><td></td><td>$r2c</td></tr></tbody></table><p><br></p>"
    }

    private fun buildReflectionTemplateHtml(): String {
        val base = RichNoteHtml.plainTextToHtml(getString(R.string.note_tpl_reflection_body))
        val quote = RichNoteHtml.escapeHtml(getString(R.string.note_tpl_reflection_title, repo.todayIso()))
        return "<blockquote>$quote</blockquote>$base"
    }

    private fun buildNotebookChips() {
        notebookGroup.removeAllViews()
        Notebooks.ALL.forEach { nb ->
            val chip = Chip(this).apply {
                id = View.generateViewId()
                isCheckable = true
                text = notebookDisplayLabel(nb)
                tag = nb
                isChecked = nb == selectedNotebook
                minHeight = dp(40)
            }
            notebookGroup.addView(chip)
        }
        notebookGroup.setOnCheckedStateChangeListener { group, checkedIds ->
            val checked = checkedIds.firstOrNull()?.let { group.findViewById<Chip>(it) }
            val nb = checked?.tag as? String ?: return@setOnCheckedStateChangeListener
            selectedNotebook = nb
        }
    }

    private fun notebookDisplayLabel(nb: String): String = when (nb) {
        Notebooks.DIARY -> getString(R.string.nb_diary)
        Notebooks.GOALS -> getString(R.string.nb_goals)
        Notebooks.URGE -> getString(R.string.nb_urge)
        else -> getString(R.string.nb_notes)
    }

    private fun applyTemplate(notebook: String, title: String, htmlBody: String, tags: String) {
        if (titleInput.text.isBlank()) titleInput.setText(title)
        if (tagsInput.text.isBlank()) tagsInput.setText(tags)
        val safeHtml = RichNoteHtml.ensureHtml(htmlBody)
        if (RichNoteHtml.isEmptyContent(currentHtml)) {
            currentHtml = safeHtml
            if (editorReady) {
                evalJs("window.IronclaxEditor && window.IronclaxEditor.setContent(${JSONObject.quote(safeHtml)});")
            }
        } else {
            currentHtml = RichNoteHtml.ensureHtml(currentHtml + safeHtml)
            if (editorReady) {
                evalJs("window.IronclaxEditor && window.IronclaxEditor.appendHtml(${JSONObject.quote(safeHtml)});")
            }
        }
        updateWordCount()
        selectedNotebook = notebook
        for (i in 0 until notebookGroup.childCount) {
            val child = notebookGroup.getChildAt(i) as? Chip ?: continue
            if (child.tag == notebook) {
                child.isChecked = true
                break
            }
        }
    }

    private fun updatePinButton() {
        pinBtn.text = getString(if (pinned) R.string.note_unpin else R.string.note_pin)
        pinBtn.setTextColor(
            if (pinned) palette.uiAccent else ContextCompat.getColor(this, R.color.text_secondary)
        )
    }

    private fun updateWordCount() {
        val count = NoteHelpers.wordCount(currentHtml)
        wordCountText.text = getString(R.string.note_words_fmt, count)
    }

    private fun evalJs(script: String) {
        webEditor.evaluateJavascript(script, null)
    }

    private fun saveAndClose() {
        saveNoteWithSync {
            finish()
        }
    }

    private fun saveNoteWithSync(onDone: () -> Unit) {
        if (!editorReady) {
            saveNote(showFeedback = false)
            onDone()
            return
        }
        webEditor.evaluateJavascript("window.IronclaxEditor ? window.IronclaxEditor.getContent() : null;") { raw ->
            if (!isFinishing && !isDestroyed) {
                decodeJsString(raw)?.let { latest ->
                    currentHtml = RichNoteHtml.ensureHtml(latest)
                    updateWordCount()
                }
                saveNote(showFeedback = false)
                onDone()
            }
        }
    }

    private fun decodeJsString(raw: String?): String? {
        if (raw == null || raw == "null") return null
        return runCatching {
            org.json.JSONArray("[$raw]").optString(0)
        }.getOrNull()
    }

    private fun saveNote(showFeedback: Boolean) {
        if (deleted) return
        val title = titleInput.text?.toString().orEmpty().trim()
        val body = RichNoteHtml.ensureHtml(currentHtml)
        if (title.isBlank() && RichNoteHtml.isEmptyContent(body)) return
        val tags = NoteHelpers.parseTagsCsv(tagsInput.text?.toString().orEmpty())
        val fallback = getString(R.string.note_untitled)
        val existingId = noteId
        if (existingId == null) {
            noteId = repo.addNote(
                title = title,
                body = body,
                notebook = selectedNotebook,
                fallbackTitle = fallback,
                tags = tags,
                fontFamily = selectedFontFamily,
                fontSize = selectedFontSize
            )
            if (pinned && noteId != null) {
                repo.toggleNotePinned(noteId!!)
            }
        } else {
            repo.updateNote(
                id = existingId,
                title = title,
                body = body,
                notebook = selectedNotebook,
                pinned = pinned,
                fallbackTitle = fallback,
                tags = tags,
                fontFamily = selectedFontFamily,
                fontSize = selectedFontSize
            )
        }
        if (showFeedback) {
            Toast.makeText(this, R.string.note_saved_toast, Toast.LENGTH_SHORT).show()
        }
    }

    private inner class EditorBridge {
        @JavascriptInterface
        fun onReady() {
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                editorReady = true
            }
        }

        @JavascriptInterface
        fun onContentChanged(html: String?) {
            val safe = RichNoteHtml.ensureHtml(html.orEmpty())
            currentHtml = safe
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                updateWordCount()
            }
        }

        @JavascriptInterface
        fun onFormatState(json: String?) {
            if (json.isNullOrBlank()) return
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                applyFormatState(json)
            }
        }

        @JavascriptInterface
        fun onSlashState(open: Boolean, query: String?) {
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (open) {
                    renderSlashMenu(query.orEmpty())
                } else {
                    slashMenu.visibility = View.GONE
                }
            }
        }
    }

    companion object {
        private const val JS_BRIDGE_NAME = "IronclaxBridge"
        private const val EDITOR_ASSET_URL = "file:///android_asset/rich_note_editor.html"

        const val EXTRA_NOTE_ID = "note_id"
        const val EXTRA_INITIAL_NOTEBOOK = "initial_notebook"
        const val EXTRA_INITIAL_TITLE = "initial_title"
        const val EXTRA_INITIAL_BODY = "initial_body"
        const val EXTRA_INITIAL_TAGS = "initial_tags"
        const val EXTRA_INITIAL_FONT_FAMILY = "initial_font_family"
        const val EXTRA_INITIAL_FONT_SIZE = "initial_font_size"

        fun createIntent(
            context: Context,
            noteId: String? = null,
            notebook: String? = null,
            title: String? = null,
            body: String? = null,
            tags: String? = null,
            fontFamily: String? = null,
            fontSize: String? = null
        ): Intent = Intent(context, NoteEditorActivity::class.java).apply {
            noteId?.let { putExtra(EXTRA_NOTE_ID, it) }
            notebook?.let { putExtra(EXTRA_INITIAL_NOTEBOOK, it) }
            title?.let { putExtra(EXTRA_INITIAL_TITLE, it) }
            body?.let { putExtra(EXTRA_INITIAL_BODY, it) }
            tags?.let { putExtra(EXTRA_INITIAL_TAGS, it) }
            fontFamily?.let { putExtra(EXTRA_INITIAL_FONT_FAMILY, it) }
            fontSize?.let { putExtra(EXTRA_INITIAL_FONT_SIZE, it) }
        }
    }
}
