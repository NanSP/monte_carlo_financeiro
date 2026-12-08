package br.uneb.montecarlo.ui;

import javax.swing.JSplitPane;

/** Chooses a readable client layout for the current window width. */
public final class UiLayout {
    private UiLayout() { }

    public static int clientOrientation(int width) {
        return width < 900 ? JSplitPane.VERTICAL_SPLIT : JSplitPane.HORIZONTAL_SPLIT;
    }
}
