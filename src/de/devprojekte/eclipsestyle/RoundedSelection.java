/*
 * Copyright (c) 2026 DevProjekte and contributors
 *
 * This program and the accompanying materials are made available under the
 * Eclipse Public License 2.0: https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package de.devprojekte.eclipsestyle;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.Tree;

/**
 * Selected rows in trees and tables as a rounded pill, like in IntelliJ's new UI,
 * instead of the square macOS bar across the whole width.
 *
 * SWT lets a listener for EraseItem draw the row background itself: the plugin
 * paints the pill and removes the SELECTED flag. macOS's own highlight style is
 * switched off, so text and expand arrows keep their normal colors. Icons, text
 * and arrows are still drawn by Eclipse and macOS.
 *
 * Every column draws its part of the same pill (SWT clips each cell), so tables
 * with several columns get one continuous pill as well.
 *
 * To disable: start Eclipse with -Dde.devprojekte.eclipsestyle.selection=false.
 */
final class RoundedSelection {
    private static final String KEY = "de.devprojekte.eclipsestyle.roundedSelection";
    /** Distance of the pill from the left and right edge, in points. */
    private static final int MARGIN = 4;
    /** Corner diameter of the pill, in points. */
    private static final int ARC = 10;
    /** In dialogs: rows this much taller, the pill this far from the left/right edge and from the row's top/bottom. */
    private static final int DIALOG_EXTRA = 8;
    private static final int DIALOG_MARGIN = 3;
    /** In dialogs: horizontal space between cells; half of it moves the content in from the left edge. */
    private static final int DIALOG_SPACING = 14;
    private static final int DIALOG_INSET = 2;
    private static final String DIALOG_KEY = "de.devprojekte.eclipsestyle.roundedSelection.dialog";

    private final Color focused;
    private final Color unfocused;

    private RoundedSelection(Display display) {
        boolean dark = Theme.dark();
        focused = new Color(display, dark ? new RGB(0x2F, 0x43, 0x6E) : new RGB(0xD4, 0xE2, 0xFC));
        unfocused = new Color(display, dark ? new RGB(0x33, 0x35, 0x3A) : new RGB(0xE4, 0xE6, 0xEB));
    }

    /** Call on the UI thread. */
    static void install(Display display) {
        if (!"cocoa".equals(SWT.getPlatform())) {
            return; // only tested on macOS
        }
        RoundedSelection selection = new RoundedSelection(display);
        Listener hook = event -> {
            if ((event.widget instanceof Tree || event.widget instanceof Table)
                    && ((Control) event.widget).getData(KEY) == null) {
                selection.hook((Control) event.widget);
            }
        };
        // Trees and tables are picked up the first time they are painted or used.
        display.addFilter(SWT.Paint, hook);
        display.addFilter(SWT.FocusIn, hook);
        display.addFilter(SWT.MouseDown, hook);
    }

    private void hook(Control control) {
        control.setData(KEY, Boolean.TRUE);
        if (control.getShell().getParent() != null) {
            // Lists in dialogs (Save Perspective, Open Resource, Show View …): a little air around
            // the selected row, so the pill does not look squeezed.
            control.setData(DIALOG_KEY, Boolean.TRUE);
            int[] base = { -1 };
            control.addListener(SWT.MeasureItem, e -> {
                if (base[0] < 0) {
                    base[0] = e.gc.getFontMetrics().getHeight();
                }
                e.height = Math.max(e.height, base[0] + DIALOG_EXTRA);
            });
            indent(control);
        }
        noNativeHighlight(control);
        control.addListener(SWT.EraseItem, this::erase);
        // Repaint the selection when the focus changes (focused and unfocused color).
        Listener repaint = e -> {
            if (!control.isDisposed()) { // focus events can arrive after the control is gone
                control.redraw();
            }
        };
        control.addListener(SWT.FocusIn, repaint);
        control.addListener(SWT.FocusOut, repaint);
        control.redraw();
    }

    /** Moves icon and text a little away from the left edge (NSTableView cell spacing). */
    private static void indent(Control control) {
        try {
            Object view = AccentGlow.OwnBackground.field(control, "view");
            if (view == null) {
                return;
            }
            Object size = view.getClass().getMethod("intercellSpacing").invoke(view);
            java.lang.reflect.Field width = size.getClass().getField("width");
            if (width.getDouble(size) < DIALOG_SPACING) {
                width.setDouble(size, DIALOG_SPACING);
                view.getClass().getMethod("setIntercellSpacing", size.getClass()).invoke(view, size);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            // keep the native spacing
        }
    }

    private static boolean isSelected(Control control, org.eclipse.swt.widgets.Widget item) {
        if (control instanceof Tree tree && item instanceof org.eclipse.swt.widgets.TreeItem row) {
            for (org.eclipse.swt.widgets.TreeItem selected : tree.getSelection()) {
                if (selected == row) {
                    return true;
                }
            }
        } else if (control instanceof Table table && item instanceof org.eclipse.swt.widgets.TableItem row) {
            return table.isSelected(table.indexOf(row));
        }
        return false;
    }

    /**
     * Turn off macOS's own selection style (NSTableView highlight style "none").
     * Otherwise macOS still draws text and expand arrows of the selected row in
     * white, for its blue bar, which would be hard to read on the pill.
     */
    private static void noNativeHighlight(Control control) {
        try {
            Object view = AccentGlow.OwnBackground.field(control, "view");
            if (view == null) {
                return;
            }
            long id = view.getClass().getField("id").getLong(view);
            Class<?> os = Class.forName("org.eclipse.swt.internal.cocoa.OS");
            long sel = (long) os.getMethod("sel_registerName", String.class)
                    .invoke(null, "setSelectionHighlightStyle:");
            os.getMethod("objc_msgSend", long.class, long.class, long.class).invoke(null, id, sel, -1L);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // then macOS keeps its text colors
        }
    }

    private void erase(Event event) {
        Control control = (Control) event.widget;
        // Without the native highlight macOS no longer reports the row as selected: ask SWT.
        if ((event.detail & SWT.SELECTED) == 0 && !isSelected(control, event.item)) {
            return;
        }
        Rectangle client = ((org.eclipse.swt.widgets.Scrollable) control).getClientArea();
        GC gc = event.gc;
        Rectangle row = new Rectangle(client.x, event.y, client.width, event.height);
        // The first column also covers the indentation and the expand arrow on the left.
        Rectangle clip = gc.getClipping();
        if (event.index == 0 && clip.x > client.x) {
            gc.setClipping(client.x, clip.y, clip.x + clip.width - client.x, clip.height);
        }
        Color previous = gc.getBackground();
        gc.setBackground(control.getBackground());
        gc.fillRectangle(row);
        gc.setAntialias(SWT.ON);
        gc.setBackground(control.isFocusControl() ? focused : unfocused);
        if (control.getData(DIALOG_KEY) != null) {
            gc.fillRoundRectangle(row.x + DIALOG_MARGIN, row.y + DIALOG_INSET, row.width - 2 * DIALOG_MARGIN,
                    row.height - 2 * DIALOG_INSET, ARC, ARC);
        } else {
            gc.fillRoundRectangle(row.x + MARGIN, row.y, row.width - 2 * MARGIN, row.height, ARC, ARC);
        }
        gc.setBackground(previous);
        gc.setClipping(clip);
        // Drawn here: no native highlight, no white selection text, no plain background on top.
        event.detail &= ~(SWT.SELECTED | SWT.BACKGROUND | SWT.HOT);
    }
}
