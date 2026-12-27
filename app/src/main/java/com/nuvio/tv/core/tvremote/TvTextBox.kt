package com.nuvio.tv.core.tvremote

import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection

/** The text box being typed in: [box] changes with every box, [text] is null for a password. */
internal data class TextBoxState(val box: Int, val text: String?, val secret: Boolean, val numbers: Boolean, val action: Int)

/** The connection a view's keyboard types through. */
internal class OpenTextBox(val connection: InputConnection, val info: EditorInfo)

/** A view that gives its text box's connection only to the TV's own keyboard, and keeps it here for the phone: a website. */
internal interface KeepsTextBox { val textBox: OpenTextBox? }

/**
 * Types into the text box Nuvio has open, the way an on-screen keyboard does and beside the one the TV shows.
 * Main thread only.
 */
internal class TvTextBox(private val focusedView: () -> View? = { OwnWindows.focused()?.findFocus() }) {
    private var connection: InputConnection? = null
    private var view: View? = null
    private var info = EditorInfo()
    private var box = 0

    /** The open box, null when none is. */
    fun read(): TextBoxState? {
        val now = focusedView()?.takeIf { it.onCheckIsTextEditor() }
        if (now == null) { forget(); return null }
        val kept = if (now is KeepsTextBox) now.textBox ?: run { forget(); return null } else null
        // A box that closed leaves its connection empty-handed: take the new one's
        val text = (if (now === view && (kept == null || kept.connection === connection)) connection?.content() else null) ?: run {
            info = kept?.info ?: EditorInfo()
            connection = kept?.connection ?: now.onCreateInputConnection(info) ?: return null
            view = now
            box++
            connection?.content() ?: return null
        }
        val secret = info.isPassword()
        return TextBoxState(
            box, text.takeUnless { secret }, secret,
            numbers = (info.inputType and InputType.TYPE_MASK_CLASS) in listOf(InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE),
            action = info.imeOptions and EditorInfo.IME_MASK_ACTION
        )
    }

    /** Puts [text] in box number [into] in place of what is there; false when that box is gone. */
    fun write(into: Int, text: String): Boolean {
        val current = read()?.takeIf { it.box == into } ?: return false
        val link = connection ?: return false
        if (current.text == text) return true
        link.beginBatchEdit()
        link.finishComposingText()
        link.setSelection(0, link.content()?.length ?: 0)
        link.commitText(text, 1)
        link.endBatchEdit()
        return true
    }

    /** The keyboard's Search, Next or Done key. */
    fun finish(into: Int): Boolean {
        val current = read()?.takeIf { it.box == into } ?: return false
        return connection?.performEditorAction(if (current.action == EditorInfo.IME_ACTION_UNSPECIFIED) EditorInfo.IME_ACTION_DONE else current.action) == true
    }

    fun forget() { connection = null; view = null }

    private fun InputConnection.content(): String? = getExtractedText(ExtractedTextRequest().apply { hintMaxChars = Int.MAX_VALUE }, 0)?.text?.toString()

    private fun EditorInfo.isPassword(): Boolean {
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }
}
