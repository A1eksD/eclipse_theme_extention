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
import org.eclipse.swt.graphics.Cursor;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Link;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;

/**
 * Hover and press feedback for toolbar buttons, like in IntelliJ's new UI.
 *
 * Under the mouse an enabled button gets a soft rounded background in the
 * color of its icon (Run: green, Debug breakpoints: red, Search: neutral ...)
 * and a hand cursor; while the mouse button is held down the background is
 * stronger. Buttons with a gray icon get a neutral gray. Disabled buttons get
 * neither. Tabs (editors, views, dialogs), and enabled buttons, checkboxes and
 * links in dialogs get the hand cursor as well.
 *
 * The background is painted on the toolbar itself, below the button: the
 * buttons are transparent (AccentGlow), so the icon stays on top.
 *
 * To disable: start Eclipse with -Dde.devprojekte.eclipsestyle.hover=false.
 */
final class ToolbarHover {
    private static final String KEY = "de.devprojekte.eclipsestyle.toolbarHover";
    /** Corner diameter of the hover background, in points. */
    private static final int ARC = 8;
    private static final boolean DARK = Theme.dark();
    /*
     * Dark theme: the icon color, see-through (opacity 0-255), so the bar's gradient shows through.
     * Light theme: a light tint of the icon color (share of white), nearly opaque, because a
     * see-through green on the pastel bar mixes into a muddy gray.
     */
    private static final int HOVER = DARK ? 72 : 225;
    private static final int PRESSED = DARK ? 115 : 240;
    private static final double HOVER_WHITE = 0.70;
    private static final double PRESSED_WHITE = 0.52;
    private static final int HOVER_NEUTRAL = DARK ? 28 : 22;
    private static final int PRESSED_NEUTRAL = DARK ? 56 : 44;
    /** Neutral hover: white on the dark theme, black on the light one. */
    private static final RGB NEUTRAL = DARK ? new RGB(0xFF, 0xFF, 0xFF) : new RGB(0x00, 0x00, 0x00);

    private final Display display;
    private final Cursor hand;
    private ToolBar bar;
    private ToolItem hot;
    private boolean pressed;
    /** The tab folder that currently shows the hand cursor. */
    private Control tabs;

    private ToolbarHover(Display display) {
        this.display = display;
        this.hand = display.getSystemCursor(SWT.CURSOR_HAND);
    }

    /** Call on the UI thread. */
    static void install(Display display) {
        ToolbarHover hover = new ToolbarHover(display);
        display.addFilter(SWT.MouseMove, hover::moved);
        display.addFilter(SWT.MouseEnter, hover::moved);
        display.addFilter(SWT.MouseExit, e -> {
            if (e.widget == hover.tabs) {
                hover.tabs.setCursor(null);
                hover.tabs = null;
            }
            if (e.widget == hover.bar) {
                hover.set(null, null);
            }
        });
        display.addFilter(SWT.MouseDown, e -> {
            if (e.widget == hover.bar && hover.hot != null && e.button == 1) {
                hover.pressed = true;
                hover.repaint();
            }
        });
        display.addFilter(SWT.MouseUp, e -> hover.release());
        display.addFilter(SWT.Selection, e -> {
            if (e.widget instanceof ToolItem) {
                hover.release();
            }
        });
    }

    private void moved(Event e) {
        tabCursor(e);
        buttonCursor(e);
        if (!(e.widget instanceof ToolBar toolBar)) {
            if (bar != null) {
                set(null, null);
            }
            return;
        }
        if (toolBar.getData(KEY) == null) {
            toolBar.setData(KEY, Boolean.TRUE);
            toolBar.addListener(SWT.Paint, this::paint);
        }
        ToolItem item = toolBar.getItem(new Point(e.x, e.y));
        if (item != null && (!item.isEnabled() || (item.getStyle() & SWT.SEPARATOR) != 0)) {
            item = null;
        }
        set(toolBar, item);
    }

    private static final String CURSOR_KEY = "de.devprojekte.eclipsestyle.handCursor";
    /** Buttons that show the hand cursor (weak: closed dialogs drop out). */
    private final java.util.Set<Control> handButtons =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    /**
     * Hand cursor over buttons, checkboxes, radio buttons and links, e.g. in dialogs,
     * as long as they are enabled. Checked on every entry, because dialogs enable and
     * disable their buttons (Search, Finish ...) while you type.
     */
    private void buttonCursor(Event e) {
        // A disabled button gets no mouse events, so take back the hand of buttons that were
        // disabled in the meantime while the mouse moves anywhere else.
        handButtons.removeIf(c -> {
            if (c.isDisposed()) {
                return true;
            }
            if (!c.isEnabled()) {
                c.setCursor(null);
                c.setData(CURSOR_KEY, null);
                return true;
            }
            return false;
        });
        if (!(e.widget instanceof Button || e.widget instanceof Link)) {
            return;
        }
        Control control = (Control) e.widget;
        boolean wanted = control.isEnabled();
        boolean has = control.getData(CURSOR_KEY) != null;
        if (wanted && !has) {
            if (control.getCursor() == null) {
                control.setCursor(hand);
                control.setData(CURSOR_KEY, Boolean.TRUE);
                handButtons.add(control);
            }
        } else if (!wanted && has) {
            control.setCursor(null);
            control.setData(CURSOR_KEY, null);
        }
    }

    /**
     * Hand cursor over tabs: editor and view tabs (CTabFolder) and the tabs in dialogs
     * (TabFolder). Only where the plugin set it, so other cursors stay untouched.
     */
    private void tabCursor(Event e) {
        Control over = null;
        if (e.widget instanceof CTabFolder folder && folder.isEnabled()) {
            CTabItem item = folder.getItem(new Point(e.x, e.y));
            over = item != null ? folder : null;
        } else if (e.widget instanceof TabFolder folder && folder.isEnabled()) {
            TabItem item = folder.getItem(new Point(e.x, e.y));
            over = item != null ? folder : null;
        }
        if (over == tabs) {
            return;
        }
        if (tabs != null && !tabs.isDisposed()) {
            tabs.setCursor(null);
        }
        tabs = over;
        if (tabs != null) {
            tabs.setCursor(hand);
        }
    }

    private void set(ToolBar toolBar, ToolItem item) {
        if (toolBar == bar && item == hot) {
            return;
        }
        ToolBar old = bar;
        bar = item == null ? null : toolBar;
        hot = item;
        pressed = false;
        if (old != null && !old.isDisposed()) {
            old.setCursor(null);
            old.redraw();
        }
        if (bar != null) {
            bar.setCursor(hand);
            repaint();
        }
    }

    private void release() {
        if (pressed) {
            pressed = false;
            repaint();
        }
    }

    private void repaint() {
        if (bar != null && !bar.isDisposed()) {
            bar.redraw();
            bar.update(); // show it now, before macOS starts tracking the click
        }
    }

    private static RGB toWhite(RGB c, double k) {
        return new RGB((int) Math.round(c.red + (255 - c.red) * k),
                (int) Math.round(c.green + (255 - c.green) * k),
                (int) Math.round(c.blue + (255 - c.blue) * k));
    }

    private void paint(Event e) {
        if (e.widget != bar || hot == null || hot.isDisposed() || !hot.isEnabled()) {
            return;
        }
        RGB hue = ModernIcons.hue(hot);
        RGB rgb = hue != null ? hue : NEUTRAL;
        int alpha = hue != null ? (pressed ? PRESSED : HOVER) : (pressed ? PRESSED_NEUTRAL : HOVER_NEUTRAL);
        if (hue != null && !DARK) {
            rgb = toWhite(hue, pressed ? PRESSED_WHITE : HOVER_WHITE);
        }
        Rectangle r = hot.getBounds();
        GC gc = e.gc;
        int previousAlpha = gc.getAlpha();
        Color previous = gc.getBackground();
        gc.setAntialias(SWT.ON);
        gc.setAlpha(alpha);
        gc.setBackground(new Color(display, rgb));
        gc.fillRoundRectangle(r.x + 1, r.y + 1, r.width - 2, r.height - 2, ARC, ARC);
        gc.setAlpha(previousAlpha);
        gc.setBackground(previous);
    }
}
