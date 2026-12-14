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
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabFolderRenderer;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Cursor;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;

/**
 * Tabs in dialogs (Search, Run Configurations, Installation Details ...) in the style
 * of the rest: instead of square boxes, a flat strip with icon and text per tab, the
 * selected tab as a rounded pill and a soft hover.
 *
 * Dialogs use two kinds of tabs:
 * - Eclipse's own CTabFolder (Search, Run Configurations): drawn by a renderer.
 * - The native macOS TabFolder (Installation Details, Java Build Path): it stays and
 *   keeps doing the work (pages, keyboard, layout); the plugin removes the box around
 *   its content and lays a drawn strip over its tabs. A click on the strip selects the
 *   tab the same way a click on the native tab does.
 *
 * To disable: start Eclipse with -Dde.devprojekte.eclipsestyle.tabs=false.
 */
final class ModernTabs {
    private static final String KEY = "de.devprojekte.eclipsestyle.modernTabs";
    private static final boolean DARK = Theme.dark();
    /** Space left and right of icon and text inside a tab, between tabs, and corner diameter. */
    private static final int PAD = 10;
    private static final int SPACING = 4;
    private static final int ARC = 10;
    /** Space inside a CTabFolder tab: Eclipse sizes these tabs, the pill fills them. */
    private static final int ITEM_PAD = 6;
    /** Space between the strip and the page of a native TabFolder. */
    private static final int GAP = 6;
    private static final RGB SELECTED = DARK ? new RGB(0x2F, 0x43, 0x6E) : new RGB(0xD4, 0xE2, 0xFC);
    private static final RGB HOVER = DARK ? new RGB(0x36, 0x38, 0x3D) : new RGB(0xE1, 0xE3, 0xE8);
    private static final RGB LINE = DARK ? new RGB(0x3C, 0x3F, 0x44) : new RGB(0xD0, 0xD3, 0xD9);

    private final TabFolder folder;
    private final Canvas strip;
    private final Cursor hand;
    private int hot = -1;

    private ModernTabs(TabFolder folder) {
        this.folder = folder;
        this.hand = folder.getDisplay().getSystemCursor(SWT.CURSOR_HAND);
        noBorder(folder);
        strip = new Canvas(folder, SWT.NO_FOCUS | SWT.DOUBLE_BUFFERED);
        strip.addListener(SWT.Paint, this::paint);
        strip.addListener(SWT.MouseMove, e -> hover(at(e.x, e.y)));
        strip.addListener(SWT.MouseExit, e -> hover(-1));
        strip.addListener(SWT.MouseDown, e -> {
            int index = at(e.x, e.y);
            if (e.button == 1 && index >= 0) {
                select(index);
            }
        });
        folder.addListener(SWT.Resize, e -> place());
        folder.addListener(SWT.Selection, e -> place());
        place();
    }

    /** Call on the UI thread. */
    static void install(Display display) {
        if (!"cocoa".equals(SWT.getPlatform())) {
            return; // only tested on macOS
        }
        display.addFilter(SWT.Paint, e -> {
            if (e.widget instanceof CTabFolder folder && isDialog(folder)) {
                // Also after the CSS engine has set its own renderer or color again.
                if (!(folder.getRenderer() instanceof Renderer)) {
                    folder.setRenderer(new Renderer(folder));
                    folder.redraw();
                    if (folder.getData(KEY) == null) {
                        folder.setData(KEY, Boolean.TRUE);
                        fitTabs(folder);
                    }
                }
                // The folder's own color shows behind the overflow button (») and at the edges.
                Color dialog = folder.getParent().getBackground();
                if (!dialog.equals(folder.getBackground())) {
                    folder.setBackground(dialog);
                }
                return;
            }
            if (e.widget instanceof TabFolder folder && folder.getData(KEY) == null) {
                folder.setData(KEY, Boolean.TRUE);
                try {
                    new ModernTabs(folder);
                } catch (RuntimeException ex) {
                    // keep the native tabs
                }
            }
        });
    }

    /**
     * The dialog computed its size with Eclipse's narrower tabs. If not all tabs fit now,
     * make the dialog wider once (within the screen), instead of hiding tabs behind ».
     */
    private static void fitTabs(CTabFolder folder) {
        int need = folder.computeSize(SWT.DEFAULT, SWT.DEFAULT).x;
        int have = folder.getSize().x;
        if (need <= have || have <= 0) {
            return;
        }
        org.eclipse.swt.widgets.Shell shell = folder.getShell();
        Rectangle bounds = shell.getBounds();
        Rectangle screen = shell.getMonitor().getClientArea();
        int width = Math.min(bounds.width + need - have, screen.width);
        int x = Math.max(screen.x, Math.min(bounds.x - (width - bounds.width) / 2, screen.x + screen.width - width));
        shell.setBounds(x, bounds.y, width, bounds.height);
        shell.layout(true, true);
    }

    /**
     * Eclipse's own tab folder (CTabFolder) in a dialog, e.g. the Search dialog or Run
     * Configurations. View and editor stacks are not: they are the rounded cards.
     */
    private static boolean isDialog(CTabFolder folder) {
        Object cls = folder.getData("org.eclipse.e4.ui.css.CssClassName");
        if (cls instanceof String c && c.contains("MPartStack")) {
            return false;
        }
        return folder.getShell().getParent() != null;
    }

    /**
     * Draws the tabs of a CTabFolder in a dialog: flat header in the dialog color, the
     * selected tab as a rounded pill, a soft pill under the mouse, a thin line below.
     * Everything else (page, chevron, close buttons) stays Eclipse's own drawing.
     */
    static final class Renderer extends CTabFolderRenderer {
        private final CTabFolder folder;

        Renderer(CTabFolder folder) {
            super(folder);
            this.folder = folder;
        }

        @Override
        protected Point computeSize(int part, int state, GC gc, int wHint, int hHint) {
            Point size = super.computeSize(part, state, gc, wHint, hHint);
            if (part >= 0 && part < folder.getItemCount() && wHint == SWT.DEFAULT) {
                // Exactly what drawItem needs: pill margins, icon, text, close button.
                CTabItem item = folder.getItem(part);
                int width = 2 + 2 * ITEM_PAD;
                Image image = item.getImage();
                if (image != null && !image.isDisposed()) {
                    width += image.getBounds().width + 6;
                }
                Font font = gc.getFont();
                gc.setFont(item.getFont() != null ? item.getFont() : folder.getFont());
                width += gc.textExtent(item.getText(), SWT.DRAW_MNEMONIC).x;
                gc.setFont(font);
                boolean selected = (state & SWT.SELECTED) != 0;
                if (item.getShowClose() && (selected || folder.getUnselectedCloseVisible())) {
                    width += 20;
                }
                size.x = width;
            }
            return size;
        }

        @Override
        protected void draw(int part, int state, Rectangle bounds, GC gc) {
            Display display = folder.getDisplay();
            if (part == PART_HEADER) {
                // Only the strip with the tabs; the page below keeps its own drawing.
                Rectangle client = folder.getClientArea();
                Point size = folder.getSize();
                boolean bottom = folder.getTabPosition() == SWT.BOTTOM;
                int top = bottom ? client.y + client.height : 0;
                int height = bottom ? size.y - top : client.y;
                gc.setBackground(folder.getParent().getBackground());
                gc.fillRectangle(0, top, size.x, height);
                gc.setForeground(new Color(display, LINE));
                int y = bottom ? top : height - 1;
                gc.drawLine(0, y, size.x, y);
                return;
            }
            if (part == PART_BODY) {
                // The page without the old square frame around it.
                gc.setBackground(folder.getParent().getBackground());
                gc.fillRectangle(bounds);
                return;
            }
            if (part >= 0 && part < folder.getItemCount()) {
                drawItem(folder.getItem(part), state, bounds, gc);
                return;
            }
            super.draw(part, state, bounds, gc);
        }

        private void drawItem(CTabItem item, int state, Rectangle bounds, GC gc) {
            Display display = folder.getDisplay();
            gc.setAntialias(SWT.ON);
            gc.setTextAntialias(SWT.ON);
            boolean selected = (state & SWT.SELECTED) != 0;
            boolean hot = (state & SWT.HOT) != 0;
            int pillHeight = Math.min(bounds.height - 6, gc.getFontMetrics().getHeight() + 12);
            Rectangle pill = new Rectangle(bounds.x + 1, bounds.y + (bounds.height - pillHeight) / 2,
                    bounds.width - 2, pillHeight);
            if (selected || hot) {
                gc.setBackground(new Color(display, selected ? SELECTED : HOVER));
                gc.fillRoundRectangle(pill.x, pill.y, pill.width, pill.height, ARC, ARC);
            }
            int x = pill.x + ITEM_PAD;
            Image image = item.getImage();
            if (image != null && !image.isDisposed()) {
                Rectangle ib = image.getBounds();
                gc.drawImage(image, x, pill.y + (pill.height - ib.height) / 2);
                x += ib.width + 6;
            }
            gc.setFont(item.getFont() != null ? item.getFont() : folder.getFont());
            String text = item.getText();
            Point extent = gc.textExtent(text, SWT.DRAW_MNEMONIC);
            int right = pill.x + pill.width - ITEM_PAD;
            if (item.getShowClose() && (selected || folder.getUnselectedCloseVisible())) {
                right -= 20; // Eclipse draws the close button there
            }
            if (extent.x > right - x) {
                text = shorten(gc, text, right - x);
            }
            gc.setClipping(pill.x, pill.y, Math.max(0, right - pill.x), pill.height);
            gc.setForeground(folder.getForeground());
            gc.drawText(text, x, pill.y + (pill.height - extent.y) / 2, SWT.DRAW_MNEMONIC | SWT.DRAW_TRANSPARENT);
            gc.setClipping((Rectangle) null);
        }
    }

    /** Cuts the text to the width and adds "…" (the tab folder had to make the tabs narrower). */
    private static String shorten(GC gc, String text, int width) {
        String plain = text.replace("&&", "\u0000").replace("&", "").replace("\u0000", "&");
        for (int n = plain.length() - 1; n > 0; n--) {
            String s = plain.substring(0, n).stripTrailing() + "\u2026";
            if (gc.textExtent(s, 0).x <= width) {
                return s.replace("&", "&&");
            }
        }
        return "";
    }

    /**
     * The strip at the top, the page of the selected tab below it. The native tabs are
     * off, so SWT gives the page the whole folder; move it down under the strip.
     */
    private void place() {
        if (strip.isDisposed()) {
            return;
        }
        Rectangle client = folder.getClientArea();
        int height = stripHeight();
        strip.setBounds(client.x, client.y, client.width, height);
        strip.moveAbove(null);
        for (TabItem item : folder.getSelection()) {
            Control page = item.getControl();
            if (page != null && !page.isDisposed()) {
                Rectangle wanted = new Rectangle(client.x, client.y + height + GAP, client.width,
                        Math.max(0, client.height - height - GAP));
                if (!page.getBounds().equals(wanted)) {
                    page.setBounds(wanted);
                }
            }
        }
        strip.redraw();
    }

    private int stripHeight() {
        GC gc = new GC(folder);
        try {
            gc.setFont(folder.getFont());
            return gc.getFontMetrics().getHeight() + 16;
        } finally {
            gc.dispose();
        }
    }

    private void select(int index) {
        if (index == folder.getSelectionIndex()) {
            return;
        }
        TabItem item = folder.getItem(index);
        folder.setSelection(index);
        Event event = new Event();
        event.item = item;
        folder.notifyListeners(SWT.Selection, event);
        folder.forceFocus();
        strip.redraw();
    }

    private void hover(int index) {
        if (index != hot) {
            hot = index;
            strip.setCursor(index >= 0 && index != folder.getSelectionIndex() ? hand : null);
            strip.redraw();
        }
    }

    /** Bounds of each tab in the strip, left aligned. */
    private Rectangle[] layout(GC gc) {
        TabItem[] items = folder.getItems();
        Rectangle[] bounds = new Rectangle[items.length];
        Point size = strip.getSize();
        int height = Math.min(size.y - 6, gc.getFontMetrics().getHeight() + 12);
        int y = (size.y - height) / 2;
        int x = 2;
        for (int i = 0; i < items.length; i++) {
            Image image = items[i].getImage();
            int w = PAD + gc.textExtent(items[i].getText(), SWT.DRAW_MNEMONIC).x + PAD;
            if (image != null && !image.isDisposed()) {
                w += image.getBounds().width + 6;
            }
            bounds[i] = new Rectangle(x, y, w, height);
            x += w + SPACING;
        }
        return bounds;
    }

    private int at(int x, int y) {
        GC gc = new GC(strip);
        try {
            gc.setFont(folder.getFont());
            Rectangle[] bounds = layout(gc);
            for (int i = 0; i < bounds.length; i++) {
                if (bounds[i].contains(x, y)) {
                    return i;
                }
            }
            return -1;
        } finally {
            gc.dispose();
        }
    }

    private void paint(Event e) {
        GC gc = e.gc;
        Point size = strip.getSize();
        Display display = strip.getDisplay();
        Color background = folder.getParent().getBackground();
        gc.setBackground(background);
        gc.fillRectangle(0, 0, size.x, size.y);
        gc.setFont(folder.getFont());
        gc.setAntialias(SWT.ON);
        gc.setTextAntialias(SWT.ON);
        Rectangle[] bounds = layout(gc);
        TabItem[] items = folder.getItems();
        int selected = folder.getSelectionIndex();
        Color foreground = folder.getForeground();
        for (int i = 0; i < items.length; i++) {
            Rectangle r = bounds[i];
            if (i == selected || i == hot) {
                gc.setBackground(new Color(display, i == selected ? SELECTED : HOVER));
                gc.fillRoundRectangle(r.x, r.y, r.width, r.height, ARC, ARC);
            }
            int x = r.x + PAD;
            Image image = items[i].getImage();
            if (image != null && !image.isDisposed()) {
                Rectangle ib = image.getBounds();
                gc.drawImage(image, x, r.y + (r.height - ib.height) / 2);
                x += ib.width + 6;
            }
            Point text = gc.textExtent(items[i].getText(), SWT.DRAW_MNEMONIC);
            gc.setForeground(foreground);
            gc.drawText(items[i].getText(), x, r.y + (r.height - text.y) / 2,
                    SWT.DRAW_MNEMONIC | SWT.DRAW_TRANSPARENT);
        }
        // A thin line separates the tabs from the page, now that the box around it is gone.
        gc.setForeground(new Color(display, LINE));
        gc.drawLine(0, size.y - 1, size.x, size.y - 1);
    }

    /** No native tabs and no box around the page (NSTabView type NSNoTabsNoBorder). */
    private static void noBorder(TabFolder folder) {
        try {
            Object view = AccentGlow.OwnBackground.field(folder, "view");
            if (view == null) {
                return;
            }
            long id = view.getClass().getField("id").getLong(view);
            Class<?> os = Class.forName("org.eclipse.swt.internal.cocoa.OS");
            long sel = (long) os.getMethod("sel_registerName", String.class).invoke(null, "setTabViewType:");
            os.getMethod("objc_msgSend", long.class, long.class, long.class).invoke(null, id, sel, 6L);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // then the box stays
        }
    }
}
