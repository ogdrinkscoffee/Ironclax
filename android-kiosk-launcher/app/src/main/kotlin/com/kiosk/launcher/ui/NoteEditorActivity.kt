package com.kiosk.launcher.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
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
import com.kiosk.launcher.data.KioskPreferences
import com.kiosk.launcher.selfimprovement.NoteHelpers
import com.kiosk.launcher.selfimprovement.Notebooks
import com.kiosk.launcher.selfimprovement.SelfImprovementRepository

/**
 * Full-screen distraction-free Notes editor supporting notebooks, tags, pinning,
 * one-click templates (Journal, Goals, Reflection), formatting helpers, live word count,
 * and automatic saving on pause/back.
 */
class NoteEditorActivity : AppCompatActivity() {

    private lateinit var prefs: KioskPreferences
    private lateinit var repo: SelfImprovementRepository
    private lateinit var notebookGroup: ChipGroup
    private lateinit var titleInput: EditText
    private lateinit var tagsInput: EditText
    private lateinit var bodyInput: EditText
    private lateinit var wordCountText: TextView
    private lateinit var pinBtn: MaterialButton
    private lateinit var deleteBtn: MaterialButton

    private var noteId: String? = null
    private var selectedNotebook: String = Notebooks.DIARY
    private var pinned: Boolean = false
    private var deleted: Boolean = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppScaleContextWrapper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = KioskPreferences(this)
        AppearanceController.applyGlobalTheme(this, prefs)
        setContentView(R.layout.activity_note_editor)
        val root = findViewById<View>(R.id.noteEditorRoot)
        applyEdgeToEdge(root, root)

        repo = SelfImprovementRepository(this)
        val toolbar = findViewById<MaterialToolbar>(R.id.neToolbar)
        toolbar.setNavigationIcon(R.drawable.ic_chevron_down)
        toolbar.setNavigationOnClickListener { saveAndClose() }

        notebookGroup = findViewById(R.id.neNotebookGroup)
        titleInput = findViewById(R.id.neTitleInput)
        tagsInput = findViewById(R.id.neTagsInput)
        bodyInput = findViewById(R.id.neBodyInput)
        wordCountText = findViewById(R.id.neWordCount)
        pinBtn = findViewById(R.id.nePinBtn)
        deleteBtn = findViewById(R.id.neDeleteBtn)

        noteId = intent.getStringExtra(EXTRA_NOTE_ID)?.takeIf { it.isNotBlank() }
        val existing = noteId?.let { id -> repo.notes().firstOrNull { it.id == id } }

        if (existing != null) {
            selectedNotebook = existing.notebook
            pinned = existing.pinned
            titleInput.setText(existing.title)
            tagsInput.setText(existing.tags.joinToString(", "))
            bodyInput.setText(existing.body)
            deleteBtn.visibility = View.VISIBLE
        } else {
            selectedNotebook = intent.getStringExtra(EXTRA_INITIAL_NOTEBOOK)
                ?.takeIf { Notebooks.ALL.contains(it) } ?: Notebooks.DIARY
            intent.getStringExtra(EXTRA_INITIAL_TITLE)?.let { titleInput.setText(it) }
            intent.getStringExtra(EXTRA_INITIAL_BODY)?.let { bodyInput.setText(it) }
            intent.getStringExtra(EXTRA_INITIAL_TAGS)?.let { tagsInput.setText(it) }
        }

        buildNotebookChips()
        updatePinButton()
        updateWordCount()

        pinBtn.setOnClickListener {
            it.hapticTick()
            pinned = !pinned
            updatePinButton()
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
            saveNote(showFeedback = true)
            finish()
        }

        findViewById<View>(R.id.neTplJournal).setOnClickListener {
            it.hapticTick()
            applyTemplate(
                notebook = Notebooks.DIARY,
                title = getString(R.string.note_tpl_journal_title, repo.todayIso()),
                body = getString(R.string.note_tpl_journal_body),
                tags = "journal"
            )
        }
        findViewById<View>(R.id.neTplGoals).setOnClickListener {
            it.hapticTick()
            applyTemplate(
                notebook = Notebooks.GOALS,
                title = getString(R.string.note_tpl_goals_title),
                body = getString(R.string.note_tpl_goals_body),
                tags = "goals"
            )
        }
        findViewById<View>(R.id.neTplReflection).setOnClickListener {
            it.hapticTick()
            applyTemplate(
                notebook = Notebooks.URGE,
                title = getString(R.string.note_tpl_reflection_title, repo.todayIso()),
                body = getString(R.string.note_tpl_reflection_body),
                tags = "reflection"
            )
        }

        findViewById<View>(R.id.neFmtH1).setOnClickListener { insertPrefix("# ") }
        findViewById<View>(R.id.neFmtH2).setOnClickListener { insertPrefix("## ") }
        findViewById<View>(R.id.neFmtBullet).setOnClickListener { insertPrefix("- ") }
        findViewById<View>(R.id.neFmtCheck).setOnClickListener { insertPrefix("[ ] ") }
        findViewById<View>(R.id.neFmtQuote).setOnClickListener { insertPrefix("> ") }
        findViewById<View>(R.id.neFmtDivider).setOnClickListener { insertText("\n---\n") }
        findViewById<View>(R.id.neFmtDate).setOnClickListener { insertText(repo.todayIso() + " ") }

        bodyInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = updateWordCount()
        })

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                saveAndClose()
            }
        })
    }

    override fun onPause() {
        super.onPause()
        if (!deleted) {
            saveNote(showFeedback = false)
        }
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

    private fun applyTemplate(notebook: String, title: String, body: String, tags: String) {
        if (titleInput.text.isBlank()) titleInput.setText(title)
        if (tagsInput.text.isBlank()) tagsInput.setText(tags)
        if (bodyInput.text.isBlank()) {
            bodyInput.setText(body)
        } else {
            bodyInput.append("\n\n$body")
        }
        selectedNotebook = notebook
        for (i in 0 until notebookGroup.childCount) {
            val child = notebookGroup.getChildAt(i) as? Chip ?: continue
            if (child.tag == notebook) {
                child.isChecked = true
                break
            }
        }
        bodyInput.requestFocus()
        bodyInput.setSelection(bodyInput.text.length)
    }

    private fun insertPrefix(prefix: String) {
        val text = bodyInput.text ?: return
        val start = bodyInput.selectionStart.coerceAtLeast(0)
        val lineStart = text.lastIndexOf('\n', (start - 1).coerceAtLeast(0)).let {
            if (it == -1) 0 else it + 1
        }
        text.insert(lineStart, prefix)
        bodyInput.setSelection((start + prefix.length).coerceAtMost(text.length))
        bodyInput.hapticTick()
    }

    private fun insertText(snippet: String) {
        val text = bodyInput.text ?: return
        val start = bodyInput.selectionStart.coerceAtLeast(0)
        val end = bodyInput.selectionEnd.coerceAtLeast(start)
        text.replace(start, end, snippet)
        bodyInput.setSelection((start + snippet.length).coerceAtMost(text.length))
        bodyInput.hapticTick()
    }

    private fun updatePinButton() {
        pinBtn.text = getString(if (pinned) R.string.note_unpin else R.string.note_pin)
        pinBtn.setTextColor(
            ContextCompat.getColor(this, if (pinned) R.color.accent else R.color.text_secondary)
        )
    }

    private fun updateWordCount() {
        val count = NoteHelpers.wordCount(bodyInput.text?.toString().orEmpty())
        wordCountText.text = getString(R.string.note_words_fmt, count)
    }

    private fun saveAndClose() {
        saveNote(showFeedback = false)
        finish()
    }

    private fun saveNote(showFeedback: Boolean) {
        if (deleted) return
        val title = titleInput.text?.toString().orEmpty().trim()
        val body = bodyInput.text?.toString().orEmpty()
        if (title.isBlank() && body.isBlank()) return
        val tags = NoteHelpers.parseTagsCsv(tagsInput.text?.toString().orEmpty())
        val fallback = getString(R.string.note_untitled)
        val existingId = noteId
        if (existingId == null) {
            noteId = repo.addNote(
                title = title,
                body = body,
                notebook = selectedNotebook,
                fallbackTitle = fallback,
                tags = tags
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
                tags = tags
            )
        }
        if (showFeedback) {
            Toast.makeText(this, R.string.note_saved_toast, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        const val EXTRA_NOTE_ID = "note_id"
        const val EXTRA_INITIAL_NOTEBOOK = "initial_notebook"
        const val EXTRA_INITIAL_TITLE = "initial_title"
        const val EXTRA_INITIAL_BODY = "initial_body"
        const val EXTRA_INITIAL_TAGS = "initial_tags"

        fun createIntent(
            context: Context,
            noteId: String? = null,
            notebook: String? = null,
            title: String? = null,
            body: String? = null,
            tags: String? = null
        ): Intent = Intent(context, NoteEditorActivity::class.java).apply {
            noteId?.let { putExtra(EXTRA_NOTE_ID, it) }
            notebook?.let { putExtra(EXTRA_INITIAL_NOTEBOOK, it) }
            title?.let { putExtra(EXTRA_INITIAL_TITLE, it) }
            body?.let { putExtra(EXTRA_INITIAL_BODY, it) }
            tags?.let { putExtra(EXTRA_INITIAL_TAGS, it) }
        }
    }
}
