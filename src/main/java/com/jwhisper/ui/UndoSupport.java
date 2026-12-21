package com.jwhisper.ui;

import javax.swing.AbstractAction;
import javax.swing.KeyStroke;
import javax.swing.text.JTextComponent;
import javax.swing.undo.UndoManager;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;

/** Ctrl/Cmd-Z and Shift-Z for a text component; programmatic text can drop its history. */
final class UndoSupport {
    private static final String KEY = "jwhisper.undo";

    private UndoSupport() {
    }

    static UndoManager install(JTextComponent text) {
        if (text.getClientProperty(KEY) instanceof UndoManager existing) {
            return existing;
        }
        UndoManager undo = new UndoManager();
        text.putClientProperty(KEY, undo);
        text.getDocument().addUndoableEditListener(event -> undo.addEdit(event.getEdit()));
        int mask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        bind(text, KeyStroke.getKeyStroke(KeyEvent.VK_Z, mask), "undo", () -> {
            if (undo.canUndo()) {
                undo.undo();
            }
        });
        Runnable redo = () -> {
            if (undo.canRedo()) {
                undo.redo();
            }
        };
        bind(text, KeyStroke.getKeyStroke(KeyEvent.VK_Z, mask | InputEvent.SHIFT_DOWN_MASK), "redo", redo);
        bind(text, KeyStroke.getKeyStroke(KeyEvent.VK_Y, mask), "redo", redo);
        return undo;
    }

    static void clear(JTextComponent text) {
        if (text != null && text.getClientProperty(KEY) instanceof UndoManager undo) {
            undo.discardAllEdits();
        }
    }

    private static void bind(JTextComponent text, KeyStroke key, String name, Runnable run) {
        text.getInputMap().put(key, "jwhisper-" + name);
        text.getActionMap().put("jwhisper-" + name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (text.isEditable() && text.isEnabled()) {
                    run.run();
                }
            }
        });
    }
}
