package de.etiketten.studio

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

/** One open label in the editor: the document, the selection and undo/redo. */
class EditorState(private val ctx: Context, val docId: String, initial: Label) {
    var label: Label = initial
        private set
    var rev by mutableIntStateOf(0)
        private set
    var selected by mutableStateOf<Long?>(null)
    var mono by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()
    private var snapshot = initial.toJson().toString()
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    val selectedElement: Element? get() = label.find(selected)

    /** Call after changing the label. With [commit] the change becomes one undo step. */
    fun changed(commit: Boolean = true) {
        rev++
        if (commit) commit()
    }

    fun commit() {
        val s = label.toJson().toString()
        if (s == snapshot) return
        undoStack.addLast(snapshot)
        if (undoStack.size > 60) undoStack.removeFirst()
        redoStack.clear()
        snapshot = s
        updateFlags()
        save()
    }

    fun undo() {
        commit()
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(snapshot)
        restore(prev)
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(snapshot)
        restore(next)
    }

    private fun restore(s: String) {
        snapshot = s
        label = Label.parse(s)
        if (label.find(selected) == null) selected = null
        updateFlags()
        rev++
        save()
    }

    private fun updateFlags() { canUndo = undoStack.isNotEmpty(); canRedo = redoStack.isNotEmpty() }

    fun replaceLabel(l: Label) { label = l; selected = null; rev++; commit() }

    fun save() = Storage.save(ctx, docId, label)

    fun addCentered(kind: Kind, w0: Float, h0: Float) {
        val lw = label.widthMm
        val lh = label.heightMm
        val w = w0.coerceIn(1f, maxOf(lw, 1f))
        val h = h0.coerceIn(0.5f, maxOf(lh, 0.5f))
        selected = label.push((lw - w) / 2f, (lh - h) / 2f, w, h, kind)
        changed()
    }

    fun delete() {
        val id = selected ?: return
        label.elements.removeAll { it.id == id }
        selected = null
        changed()
    }

    fun duplicate() {
        val el = selectedElement ?: return
        val copy = Element.fromJson(el.toJson())
        val id = label.push(el.x + 2f, el.y + 2f, el.w, el.h, copy.kind)
        label.find(id)?.rotation = el.rotation
        selected = id
        changed()
    }

    fun toFront() {
        val el = selectedElement ?: return
        label.elements.remove(el); label.elements.add(el); changed()
    }

    fun toBack() {
        val el = selectedElement ?: return
        label.elements.remove(el); label.elements.add(0, el); changed()
    }

    fun moveLayer(el: Element, up: Boolean) {
        val i = label.elements.indexOf(el)
        val j = if (up) i + 1 else i - 1
        if (i < 0 || j !in label.elements.indices) return
        label.elements[i] = label.elements[j]
        label.elements[j] = el
        changed()
    }
}

sealed class Screen {
    data object Home : Screen()
    class Editor(val st: EditorState) : Screen()
    class Print(val st: EditorState) : Screen()
    data object Printer : Screen()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Fonts.init(this)
        enableEdgeToEdge()
        setContent {
            XprtsAveTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { App() }
            }
        }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var homeRev by remember { mutableIntStateOf(0) }
    fun open(id: String, label: Label) { screen = Screen.Editor(EditorState(ctx, id, label)) }

    when (val s = screen) {
        Screen.Home -> HomeScreen(
            refresh = homeRev,
            onOpen = { id, l -> open(id, l) },
            onNew = { l -> val id = Storage.newId(); Storage.save(ctx, id, l); open(id, l) },
            onPrinter = { screen = Screen.Printer },
        )
        is Screen.Editor -> {
            BackHandler { s.st.commit(); s.st.save(); homeRev++; screen = Screen.Home }
            EditorScreen(
                st = s.st,
                onBack = { s.st.commit(); s.st.save(); homeRev++; screen = Screen.Home },
                onPrint = { s.st.commit(); screen = Screen.Print(s.st) },
            )
        }
        Screen.Printer -> {
            val test = remember { testLabel() }
            BackHandler { homeRev++; screen = Screen.Home }
            PrintScreen(label = test, onBack = { homeRev++; screen = Screen.Home })
        }
        is Screen.Print -> {
            BackHandler { screen = Screen.Editor(s.st) }
            PrintScreen(label = s.st.label, onBack = { screen = Screen.Editor(s.st) })
        }
    }
}
