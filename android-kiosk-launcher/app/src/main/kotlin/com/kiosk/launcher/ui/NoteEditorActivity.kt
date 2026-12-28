package com.kiosk.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.JavascriptInterface
import kotlin.math.abs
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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kiosk.launcher.R
import com.kiosk.launcher.data.AppThemePalette
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.NoteHelpers
import com.kiosk.launcher.selfimprovement.Notebooks
import com.kiosk.launcher.selfimprovement.RichNoteHtml
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Full-screen distraction-free rich Notes editor backed by a locked-down offline WYSIWYG WebView
 * matching the website editor: nested checklists, undo/redo, toggle & callout blocks, code blocks,
 * duplicate/move lines, find & replace, heading outline, bulk checklist actions, templates,
 * duplicate note, Markdown/HTML share export, and lossless cloud sync.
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
    private lateinit var findBar: View
    private lateinit var findInput: EditText
    private lateinit var replaceInput: EditText
    private lateinit var findCountText: TextView
    private lateinit var bottomBar: View
    private lateinit var bottomDivider: View
    private lateinit var metaDivider: View
    private lateinit var titleInput: EditText
    private lateinit var tagsInput: EditText
    private lateinit var webEditor: WebView
    private lateinit var slashMenu: View
    private lateinit var slashMenuTitle: TextView
    private lateinit var slashMenuItems: LinearLayout
    private lateinit var slashHint: TextView
    private lateinit var wordCountText: TextView

    private lateinit var moreBtn: MaterialButton
    private lateinit var pinBtn: MaterialButton
    private lateinit var deleteBtn: MaterialButton
    private lateinit var focusBtn: MaterialButton
    private lateinit var undoBtn: MaterialButton
    private lateinit var redoBtn: MaterialButton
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
    private var findMatchCount: Int = 0
    private var activeMatchIdx: Int = 0

    @Volatile
    private var currentHtml: String = ""

    private val slashCommands = listOf(
        SlashCommand("h1", R.string.note_fmt_h1, "h1"),
        SlashCommand("h2", R.string.note_fmt_h2, "h2"),
        SlashCommand("h3", R.string.note_fmt_h3, "h3"),
        SlashCommand("bullet", R.string.note_fmt_bullet, "list"),
        SlashCommand("numbered", R.string.note_fmt_numbered, "1."),
        SlashCommand("check", R.string.note_fmt_check, "todo"),
        SlashCommand("toggle", R.string.note_fmt_toggle, "toggle"),
        SlashCommand("callout", R.string.note_callout_info, "note"),
        SlashCommand("tip", R.string.note_callout_tip, "tip"),
        SlashCommand("warning", R.string.note_callout_warning, "warn"),
        SlashCommand("quote", R.string.note_fmt_quote, "quote"),
        SlashCommand("code", R.string.note_fmt_code, "code"),
        SlashCommand("codeblock", R.string.note_fmt_codeblock, "pre"),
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
                    findBar.visibility == View.VISIBLE -> findBar.visibility = View.GONE
                    distractionFree -> setDistractionFree(false)
                    else -> saveAndClose()
                }
            }
        })
    }

    override fun onPause() {
        super.onPause()
        if (!deleted) saveNote(showFeedback = false)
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
        findBar = findViewById(R.id.neFindBar)
        findInput = findViewById(R.id.neFindInput)
        replaceInput = findViewById(R.id.neReplaceInput)
        findCountText = findViewById(R.id.neFindCount)
        bottomBar = findViewById(R.id.neBottomBar)
        bottomDivider = findViewById(R.id.neBottomDivider)
        metaDivider = findViewById(R.id.neMetaDivider)
        titleInput = findViewById(R.id.neTitleInput)
        tagsInput = findViewById(R.id.neTagsInput)
        webEditor = findViewById(R.id.neWebEditor)
        slashMenu = findViewById(R.id.neSlashMenu)
        slashMenuTitle = findViewById(R.id.neSlashMenuTitle)
        slashMenuItems = findViewById(R.id.neSlashMenuItems)
        slashHint = findViewById(R.id.neSlashHint)
        wordCountText = findViewById(R.id.neWordCount)

        moreBtn = findViewById(R.id.neMoreBtn)
        pinBtn = findViewById(R.id.nePinBtn)
        deleteBtn = findViewById(R.id.neDeleteBtn)
        focusBtn = findViewById(R.id.neFocusBtn)
        undoBtn = findViewById(R.id.neFmtUndo)
        redoBtn = findViewById(R.id.neFmtRedo)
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
        undoBtn.alpha = 0.4f
        redoBtn.alpha = 0.4f
    }

    private fun applyChromePalette() {
        findViewById<View>(R.id.noteEditorRoot)?.setBackgroundColor(palette.windowBg)
        toolbar.setBackgroundColor(palette.windowBg)
        toolbar.setTitleTextColor(palette.primaryText)
        toolbar.setNavigationIconTint(palette.primaryText)
        focusHeader.setBackgroundColor(palette.windowBg)
        focusTitlePreview.setTextColor(palette.secondaryText)
        metaDivider.setBackgroundColor(palette.divider)
        findBar.setBackgroundColor(palette.cardBg)
        findInput.setTextColor(palette.primaryText)
        findInput.setHintTextColor(palette.secondaryText)
        replaceInput.setTextColor(palette.primaryText)
        replaceInput.setHintTextColor(palette.secondaryText)
        findCountText.setTextColor(palette.secondaryText)
        bottomBar.setBackgroundColor(palette.cardBg)
        bottomDivider.setBackgroundColor(palette.divider)
        slashHint.setTextColor(palette.secondaryText)
        wordCountText.setTextColor(palette.secondaryText)
        titleInput.setTextColor(palette.primaryText)
        titleInput.setHintTextColor(palette.secondaryText)
        tagsInput.setTextColor(palette.uiAccent)
        tagsInput.setHintTextColor(palette.secondaryText)
        moreBtn.setTextColor(palette.secondaryText)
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
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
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
                    .put("codeBlockSample", getString(R.string.note_codeblock_sample))
                    .put("toggleHeading", getString(R.string.note_toggle_heading_default))
                    .put("toggleBody", getString(R.string.note_toggle_body_default))
                    .put("calloutInfo", getString(R.string.note_callout_info_default))
                    .put("calloutTip", getString(R.string.note_callout_tip_default))
                    .put("calloutWarning", getString(R.string.note_callout_warning_default))
            )
        evalJs("window.IronclaxEditor && window.IronclaxEditor.init($config);")
    }

    private fun buildThemeJson(): JSONObject {
        val isRtl = AppearanceController.isEffectiveArabic(this, prefs)
        val isDark = palette.isDark
        val quoteBg = if (isDark) "rgba(255,255,255,0.04)" else toHex(palette.surfaceAlt)
        val quoteFg = if (isDark) "#cbd5e1" else toHex(palette.secondaryText)
        return JSONObject()
            .put("bg", toHex(palette.windowBg))
            .put("text", toHex(palette.primaryText))
            .put("textMuted", toHex(palette.secondaryText))
            .put("surfaceAlt", toHex(palette.surfaceAlt))
            .put("border", toHex(palette.divider))
            .put("accent", toHex(palette.uiAccent))
            .put("codeBg", toHex(palette.surfaceAlt))
            .put("codeFg", toHex(palette.uiAccent))
            .put("quoteBg", quoteBg)
            .put("quoteFg", quoteFg)
            .put("thBg", toHex(palette.surfaceAlt))
            .put("thFg", toHex(palette.primaryText))
            .put("isDark", isDark)
            .put("isRtl", isRtl)
    }

    private fun toHex(color: Int): String = String.format(Locale.US, "#%06X", 0xFFFFFF and color)

    private fun wireControls() {
        moreBtn.setOnClickListener {
            it.hapticTick()
            showMoreActionsDialog()
        }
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
        deleteBtn.setOnClickListener { confirmDeleteNote() }
        findViewById<View>(R.id.neSaveBtn).setOnClickListener {
            it.hapticConfirm()
            saveNoteWithSync {
                Toast.makeText(this, R.string.note_saved_toast, Toast.LENGTH_SHORT).show()
                finish()
            }
        }

        // Templates
        findViewById<View>(R.id.neTplJournal).setOnClickListener {
            it.hapticTick()
            applyTemplate(
                notebook = Notebooks.DIARY,
                title = getString(R.string.note_tpl_journal_title, repo.todayIso()),
                htmlBody = RichNoteHtml.plainTextToHtml(getString(R.string.note_tpl_journal_body)),
                tags = "journal"
            )
        }
        findViewById<View>(R.id.neTplRoutine).setOnClickListener {
            it.hapticTick()
            applyTemplate(
                notebook = Notebooks.DIARY,
                title = getString(R.string.note_tpl_routine_title, repo.todayIso()),
                htmlBody = buildRoutineTemplateHtml(),
                tags = "routine, checklist"
            )
        }
        findViewById<View>(R.id.neTplStudy).setOnClickListener {
            it.hapticTick()
            applyTemplate(
                notebook = Notebooks.NOTES,
                title = getString(R.string.note_tpl_study_title, repo.todayIso()),
                htmlBody = buildStudyTemplateHtml(),
                tags = "study, review"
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
        findViewById<View>(R.id.neTplWeekly).setOnClickListener {
            it.hapticTick()
            applyTemplate(
                notebook = Notebooks.NOTES,
                title = getString(R.string.note_tpl_weekly_title, repo.todayIso()),
                htmlBody = buildWeeklyTemplateHtml(),
                tags = "weekly, planning"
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

        // Find & Replace bar
        findInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                activeMatchIdx = 0
                refreshFindCount()
            }
        })
        findViewById<View>(R.id.neFindPrevBtn).setOnClickListener { navigateFind(-1) }
        findViewById<View>(R.id.neFindNextBtn).setOnClickListener { navigateFind(1) }
        findViewById<View>(R.id.neFindCloseBtn).setOnClickListener { findBar.visibility = View.GONE }
        findViewById<View>(R.id.neReplaceOneBtn).setOnClickListener { replaceMatch(all = false) }
        findViewById<View>(R.id.neReplaceAllBtn).setOnClickListener { replaceMatch(all = true) }

        tagsInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_NEXT) {
                webEditor.requestFocus()
                evalJs("window.IronclaxEditor && window.IronclaxEditor.focusEditor();")
                true
            } else {
                false
            }
        }
        findInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                navigateFind(1)
                true
            } else {
                false
            }
        }
        replaceInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                replaceMatch(all = false)
                true
            } else {
                false
            }
        }
        listOf(R.id.neTemplatesScroll, R.id.neFormatScroll).forEach { id ->
            findViewById<View>(id)?.let { scroll ->
                var sx = 0f
                var sy = 0f
                scroll.setOnTouchListener { v, ev ->
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            sx = ev.x
                            sy = ev.y
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = abs(ev.x - sx)
                            val dy = abs(ev.y - sy)
                            if (dy > dx * 1.4f && dy > 16f) {
                                v.parent?.requestDisallowInterceptTouchEvent(false)
                            } else if (dx > 8f) {
                                v.parent?.requestDisallowInterceptTouchEvent(true)
                            }
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            v.parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                    false
                }
            }
        }

        // Bottom toolbar controls
        undoBtn.setOnClickListener {
            it.hapticTick()
            evalJs("window.IronclaxEditor && window.IronclaxEditor.undo();")
        }
        redoBtn.setOnClickListener {
            it.hapticTick()
            evalJs("window.IronclaxEditor && window.IronclaxEditor.redo();")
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
        findViewById<View>(R.id.neFmtOutdent).setOnClickListener {
            it.hapticTick()
            evalJs("window.IronclaxEditor && window.IronclaxEditor.outdentBlock();")
        }
        findViewById<View>(R.id.neFmtIndent).setOnClickListener {
            it.hapticTick()
            evalJs("window.IronclaxEditor && window.IronclaxEditor.indentBlock();")
        }
        findViewById<View>(R.id.neFmtChecklistBulk).setOnClickListener {
            it.hapticTick()
            showChecklistBulkDialog()
        }
        findViewById<View>(R.id.neFmtDup).setOnClickListener {
            it.hapticTick()
            evalJs("window.IronclaxEditor && window.IronclaxEditor.duplicateBlock();")
        }
        findViewById<View>(R.id.neFmtMoveUp).setOnClickListener {
            it.hapticTick()
            evalJs("window.IronclaxEditor && window.IronclaxEditor.moveBlock(-1);")
        }
        findViewById<View>(R.id.neFmtMoveDown).setOnClickListener {
            it.hapticTick()
            evalJs("window.IronclaxEditor && window.IronclaxEditor.moveBlock(1);")
        }
        findViewById<View>(R.id.neFmtToggle).setOnClickListener {
            it.hapticTick()
            evalJs("window.IronclaxEditor && window.IronclaxEditor.insertToggle();")
        }
        findViewById<View>(R.id.neFmtCallout).setOnClickListener {
            it.hapticTick()
            showCalloutPicker()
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

    private fun showMoreActionsDialog() {
        val items = mutableListOf(
            getString(if (pinned) R.string.note_unpin else R.string.note_pin),
            getString(R.string.note_find_title),
            getString(R.string.note_outline_title),
            getString(R.string.note_bulk_actions),
            getString(R.string.note_duplicate_action),
            getString(R.string.note_export_md),
            getString(R.string.note_export_html)
        )
        val hasExisting = noteId != null
        if (hasExisting) items.add(getString(R.string.btn_delete))

        val d = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.note_more_actions)
            .setItems(items.toTypedArray()) { _, which ->
                when (which) {
                    0 -> {
                        pinned = !pinned
                        updatePinButton()
                    }
                    1 -> {
                        findBar.visibility = View.VISIBLE
                        findInput.requestFocus()
                        refreshFindCount()
                    }
                    2 -> showOutlineDialog()
                    3 -> showChecklistBulkDialog()
                    4 -> duplicateCurrentNote()
                    5 -> exportNote(asHtml = false)
                    6 -> exportNote(asHtml = true)
                    7 -> if (hasExisting) confirmDeleteNote()
                }
            }
            .create()
        d.setOnShowListener { AppearanceController.applyToDialog(d, prefs) }
        d.show()
    }

    private fun showCalloutPicker() {
        val labels = arrayOf(
            getString(R.string.note_callout_info),
            getString(R.string.note_callout_tip),
            getString(R.string.note_callout_warning)
        )
        val kinds = arrayOf("info", "tip", "warning")
        val d = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.note_fmt_callout)
            .setItems(labels) { _, which ->
                evalJs("window.IronclaxEditor && window.IronclaxEditor.insertCallout(${JSONObject.quote(kinds[which])});")
            }
            .create()
        d.setOnShowListener { AppearanceController.applyToDialog(d, prefs) }
        d.show()
    }

    private fun showChecklistBulkDialog() {
        val labels = arrayOf(
            getString(R.string.note_bulk_sink),
            getString(R.string.note_bulk_check_all),
            getString(R.string.note_bulk_uncheck_all),
            getString(R.string.note_bulk_clear_checked)
        )
        val actions = arrayOf(
            RichNoteHtml.ChecklistBulkAction.SINK_CHECKED,
            RichNoteHtml.ChecklistBulkAction.CHECK_ALL,
            RichNoteHtml.ChecklistBulkAction.UNCHECK_ALL,
            RichNoteHtml.ChecklistBulkAction.CLEAR_CHECKED
        )
        val d = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.note_bulk_actions)
            .setItems(labels) { _, which ->
                val result = RichNoteHtml.applyChecklistBulkAction(currentHtml, actions[which])
                if (result.affected == 0 && result.html == currentHtml) {
                    Toast.makeText(this, R.string.note_bulk_empty, Toast.LENGTH_SHORT).show()
                } else {
                    currentHtml = result.html
                    evalJs("window.IronclaxEditor && window.IronclaxEditor.applyHtmlWithUndo(${JSONObject.quote(result.html)});")
                    Toast.makeText(
                        this,
                        getString(R.string.note_bulk_done_fmt, result.affected),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .create()
        d.setOnShowListener { AppearanceController.applyToDialog(d, prefs) }
        d.show()
    }

    private fun showOutlineDialog() {
        val headings = RichNoteHtml.extractHeadings(currentHtml)
        if (headings.isEmpty()) {
            Toast.makeText(this, R.string.note_outline_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val labels = headings.map { h ->
            val indent = "  ".repeat((h.level - 1).coerceAtLeast(0))
            "$indent${h.text}"
        }.toTypedArray()
        val d = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.note_outline_title)
            .setItems(labels) { _, which ->
                val targetIdx = headings[which].index
                evalJs("window.IronclaxEditor && window.IronclaxEditor.scrollToHeading($targetIdx);")
            }
            .create()
        d.setOnShowListener { AppearanceController.applyToDialog(d, prefs) }
        d.show()
    }

    private fun duplicateCurrentNote() {
        val title = titleInput.text?.toString().orEmpty().trim()
            .ifEmpty { getString(R.string.note_untitled) }
        val copyTitle = getString(R.string.note_copy_title_fmt, title)
        val tags = NoteHelpers.parseTagsCsv(tagsInput.text?.toString().orEmpty())
        val newId = repo.addNote(
            title = copyTitle,
            body = RichNoteHtml.ensureHtml(currentHtml),
            notebook = selectedNotebook,
            fallbackTitle = copyTitle,
            tags = tags,
            fontFamily = selectedFontFamily,
            fontSize = selectedFontSize
        )
        Toast.makeText(this, R.string.note_duplicated_toast, Toast.LENGTH_SHORT).show()
        if (newId != null) {
            noteId = newId
            titleInput.setText(copyTitle)
        }
    }

    private fun exportNote(asHtml: Boolean) {
        val title = titleInput.text?.toString().orEmpty().trim()
            .ifEmpty { getString(R.string.note_untitled) }
        val payload = if (asHtml) {
            RichNoteHtml.toStandaloneHtml(title, currentHtml)
        } else {
            RichNoteHtml.toMarkdown(title, currentHtml)
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = if (asHtml) "text/html" else "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, payload)
        }
        runCatching {
            startActivity(Intent.createChooser(shareIntent, getString(if (asHtml) R.string.note_export_html else R.string.note_export_md)))
        }
    }

    private fun refreshFindCount() {
        val q = findInput.text?.toString().orEmpty().trim()
        if (q.isEmpty()) {
            findMatchCount = 0
            findCountText.text = "0/0"
            return
        }
        webEditor.evaluateJavascript(
            "window.IronclaxEditor ? window.IronclaxEditor.findCount(${JSONObject.quote(q)}) : 0;"
        ) { raw ->
            val count = raw?.toIntOrNull() ?: 0
            findMatchCount = count
            activeMatchIdx = if (count > 0) activeMatchIdx.coerceIn(0, count - 1) else 0
            findCountText.text = if (count > 0) "${activeMatchIdx + 1}/$count" else "0/0"
        }
    }

    private fun navigateFind(delta: Int) {
        val q = findInput.text?.toString().orEmpty().trim()
        if (q.isEmpty() || findMatchCount == 0) return
        activeMatchIdx = (activeMatchIdx + delta + findMatchCount) % findMatchCount
        findCountText.text = "${activeMatchIdx + 1}/$findMatchCount"
        evalJs("window.IronclaxEditor && window.IronclaxEditor.findNavigate(${JSONObject.quote(q)}, $activeMatchIdx);")
    }

    private fun replaceMatch(all: Boolean) {
        val q = findInput.text?.toString().orEmpty().trim()
        val rep = replaceInput.text?.toString().orEmpty()
        if (q.isEmpty()) return
        val script = if (all) {
            "window.IronclaxEditor ? window.IronclaxEditor.replaceAll(${JSONObject.quote(q)}, ${JSONObject.quote(rep)}) : 0;"
        } else {
            "window.IronclaxEditor ? window.IronclaxEditor.replaceOne(${JSONObject.quote(q)}, ${JSONObject.quote(rep)}, $activeMatchIdx) : 0;"
        }
        webEditor.evaluateJavascript(script) { raw ->
            val n = raw?.toIntOrNull() ?: 0
            Toast.makeText(this, getString(R.string.note_replaced_fmt, n), Toast.LENGTH_SHORT).show()
            refreshFindCount()
        }
    }

    private fun confirmDeleteNote() {
        val id = noteId ?: return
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
        val matches = if (q.isEmpty()) slashCommands else slashCommands.filter { cmd ->
            getString(cmd.labelRes).lowercase(Locale.ROOT).contains(q) ||
                cmd.id.contains(q) ||
                cmd.hint.contains(q)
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

    private fun buildRoutineTemplateHtml(): String {
        val tip = RichNoteHtml.escapeHtml(getString(R.string.note_tpl_routine_tip))
        val body = RichNoteHtml.plainTextToHtml(getString(R.string.note_tpl_routine_body))
        return "<div data-callout=\"tip\"><p>$tip</p></div>$body"
    }

    private fun buildStudyTemplateHtml(): String {
        val body = RichNoteHtml.plainTextToHtml(getString(R.string.note_tpl_study_body))
        val sum = RichNoteHtml.escapeHtml(getString(R.string.note_toggle_heading_default))
        val inner = RichNoteHtml.escapeHtml(getString(R.string.note_toggle_body_default))
        return "$body<details open><summary>$sum</summary><div><p>$inner</p></div></details>"
    }

    private fun buildWeeklyTemplateHtml(): String {
        val info = RichNoteHtml.escapeHtml(getString(R.string.note_tpl_weekly_info))
        val body = RichNoteHtml.plainTextToHtml(getString(R.string.note_tpl_weekly_body))
        return "<div data-callout=\"info\"><p>$info</p></div>$body"
    }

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

    private fun applyTemplate(notebook: String, title: String, htmlBody: String, tags: String) {
        if (titleInput.text.isBlank()) titleInput.setText(title)
        if (tagsInput.text.isBlank()) tagsInput.setText(tags)
        val safeHtml = RichNoteHtml.ensureHtml(htmlBody)
        if (RichNoteHtml.isEmptyContent(currentHtml)) {
            currentHtml = safeHtml
            if (editorReady) evalJs("window.IronclaxEditor && window.IronclaxEditor.setContent(${JSONObject.quote(safeHtml)});")
        } else {
            currentHtml = RichNoteHtml.ensureHtml(currentHtml + safeHtml)
            if (editorReady) evalJs("window.IronclaxEditor && window.IronclaxEditor.appendHtml(${JSONObject.quote(safeHtml)});")
        }
        updateWordCount()
        selectedNotebook = notebook
    }

    private fun updatePinButton() {
        pinBtn.text = getString(if (pinned) R.string.note_unpin else R.string.note_pin)
        pinBtn.setTextColor(if (pinned) palette.uiAccent else ContextCompat.getColor(this, R.color.text_secondary))
    }

    private fun updateWordCount() {
        val count = NoteHelpers.wordCount(currentHtml)
        val readMin = RichNoteHtml.readingTimeMinutes(count)
        val stats = RichNoteHtml.checklistStats(currentHtml)
        val parts = mutableListOf(getString(R.string.note_words_fmt, count))
        if (readMin > 0) parts.add(getString(R.string.note_read_time_fmt, readMin))
        if (stats.total > 0) parts.add(getString(R.string.note_checklist_stats_fmt, stats.checked, stats.total))
        wordCountText.text = parts.joinToString(", ")
    }

    private fun evalJs(script: String) {
        webEditor.evaluateJavascript(script, null)
    }

    private fun saveAndClose() {
        saveNoteWithSync { finish() }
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
        return runCatching { JSONArray("[$raw]").optString(0) }.getOrNull()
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
            if (pinned && noteId != null) repo.toggleNotePinned(noteId!!)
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
        fun onHistoryState(canUndo: Boolean, canRedo: Boolean) {
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                undoBtn.isEnabled = canUndo
                redoBtn.isEnabled = canRedo
                undoBtn.alpha = if (canUndo) 1f else 0.4f
                redoBtn.alpha = if (canRedo) 1f else 0.4f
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
                if (open) renderSlashMenu(query.orEmpty()) else slashMenu.visibility = View.GONE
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
