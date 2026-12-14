package ly.anoma.hex.probe

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.EditText

/** A separate process gives every keyboard the same real Android input connection. */
class EditorActivity : Activity() {
    lateinit var editor: EditText
        private set

    // The last word and its trailing space are part of the slide assertion in every locale.
    private val fixture = "one two three four ".repeat(24)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        editor = EditText(this).apply {
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            setText(fixture)
            setSelection(length())
        }
        setContentView(editor)
        editor.requestFocus()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) window.insetsController?.show(WindowInsets.Type.ime())
    }
}
