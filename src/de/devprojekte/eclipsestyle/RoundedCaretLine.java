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
import org.eclipse.swt.custom.LineBackgroundEvent;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;

/**
 * The highlighted current line in text editors ("Highlight current line") as a
 * rounded bar instead of a square stripe across the whole width.
 *
 * Eclipse colors the whole line through a line background. The plugin takes that
 * color away for the caret line and paints a rounded bar in the same color after the
 * text, see-through: the result is the same color behind the text, and the text
 * stays readable because the bar is nearly transparent (at most a few percent over
 * the text, chosen so the mix gives exactly Eclipse's color on the editor background).
 *
 * To disable: start Eclipse with -Dde.devprojekte.eclipsestyle.caretline=false.
 */
final class RoundedCaretLine {
    private static final String KEY = "de.devprojekte.eclipsestyle.caretLine";
    /** Corner diameter and distance from the left and right edge, in points. */
    private static final int ARC = 10;
    private static final int MARGIN = 4;

    private final StyledText text;
    /** Eclipse's color for the current line, as seen in the last line background event. */
    private RGB color;

    private RoundedCaretLine(StyledText text) {
        this.text = text;
        text.addLineBackgroundListener(this::lineBackground);
        text.addListener(SWT.Paint, this::paint);
    }

    /** Call on the UI thread. */
    static void install(Display display) {
        display.addFilter(SWT.Paint, e -> {
            if (e.widget instanceof StyledText text && text.getData(KEY) == null) {
                text.setData(KEY, Boolean.TRUE);
                new RoundedCaretLine(text);
                text.redraw();
            }
        });
    }

    /**
     * Runs after Eclipse's own line background listener (added when the editor was
     * created): remember the color of the caret line and remove it there.
     */
    private void lineBackground(LineBackgroundEvent e) {
        if (e.lineBackground == null || text.isDisposed()) {
            return;
        }
        int caretLine = text.getLineAtOffset(text.getCaretOffset());
        if (text.getLineAtOffset(e.lineOffset) == caretLine) {
            color = e.lineBackground.getRGB();
            e.lineBackground = null;
        }
    }

    private void paint(Event e) {
        if (color == null || text.isDisposed()) {
            return;
        }
        RGB base = text.getBackground().getRGB();
        if (base.equals(color)) {
            return;
        }
        int line = text.getLineAtOffset(text.getCaretOffset());
        int top = text.getLinePixel(line);
        int bottom = line + 1 < text.getLineCount() ? text.getLinePixel(line + 1) : top + text.getLineHeight();
        Rectangle client = text.getClientArea();
        if (bottom <= 0 || top >= client.height) {
            return;
        }
        // Smallest opacity that still reaches Eclipse's color on this background: the text
        // under the bar changes as little as possible.
        double alpha = 0.02;
        for (int i = 0; i < 3; i++) {
            int b = channel(base, i);
            int t = channel(color, i);
            alpha = Math.max(alpha, t < b ? (b - t) / (double) b : (t - b) / (double) (255 - b));
        }
        alpha = Math.min(1, alpha + 0.01);
        RGB paint = new RGB(over(base.red, color.red, alpha), over(base.green, color.green, alpha),
                over(base.blue, color.blue, alpha));
        GC gc = e.gc;
        int previousAlpha = gc.getAlpha();
        Color previous = gc.getBackground();
        gc.setAntialias(SWT.ON);
        gc.setAlpha((int) Math.round(alpha * 255));
        gc.setBackground(new Color(text.getDisplay(), paint));
        gc.fillRoundRectangle(client.x + MARGIN, top, client.width - 2 * MARGIN, bottom - top, ARC, ARC);
        gc.setAlpha(previousAlpha);
        gc.setBackground(previous);
    }

    private static int channel(RGB rgb, int i) {
        return i == 0 ? rgb.red : i == 1 ? rgb.green : rgb.blue;
    }

    /** The color that, painted with this opacity over the base, gives the target. */
    private static int over(int base, int target, double alpha) {
        return Math.max(0, Math.min(255, (int) Math.round(base + (target - base) / alpha)));
    }
}
