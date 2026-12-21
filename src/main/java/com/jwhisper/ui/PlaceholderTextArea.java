package com.jwhisper.ui;

import javax.swing.JTextArea;
import javax.swing.UIManager;
import java.awt.Graphics;
import java.awt.Insets;

/** A text area that shows a hint while empty. */
final class PlaceholderTextArea extends JTextArea {
    private String placeholder;

    PlaceholderTextArea(String placeholder) {
        this.placeholder = placeholder;
        setLineWrap(true);
        setWrapStyleWord(true);
        UndoSupport.install(this);
    }

    void setPlaceholder(String placeholder) {
        this.placeholder = placeholder;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        if (!getText().isEmpty() || placeholder == null) {
            return;
        }
        Insets in = getInsets();
        g.setColor(UIManager.getColor("Label.disabledForeground"));
        g.setFont(getFont());
        g.drawString(placeholder, in.left, in.top + g.getFontMetrics().getAscent());
    }
}
