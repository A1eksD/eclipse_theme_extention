/*
 * Copyright (c) 2026 DevProjekte und Mitwirkende
 *
 * Dieses Programm und die begleitenden Materialien stehen unter der
 * Eclipse Public License 2.0: https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package de.devprojekte.eclipsestyle;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Text;

/**
 * Buttons, Checkboxen, Radios, Auswahllisten und Eingabefelder im Stil von
 * IntelliJ Material Darker: flach, abgerundet, dunkel, Fokus und Auswahl in
 * der Akzentfarbe statt im blauen macOS-Look.
 *
 * Diese Elemente zeichnet macOS selbst; per CSS lassen sie sich nicht oder
 * nur kaputt einfaerben (ausprobiert: Push-Buttons schrumpfen, Combos
 * ignorieren die Farbe, Checkboxen bleiben systemblau). Deshalb wird hier
 * nach dem nativen Zeichnen darueber gemalt. Das ist sicher, weil SWT auf
 * macOS das Paint-Ereignis erst nach dem nativen Zeichnen schickt. Bedienung,
 * Tastatur und Barrierefreiheit bleiben die der nativen Elemente.
 *
 * Gemalt wird nur auf dunklem Untergrund. Helle Dialoge (z. B. mit dem
 * hellen Theme) bleiben unberuehrt.
 */
final class MaterialControls {
    private static final String STATE_KEY = "de.devprojekte.eclipsestyle.material";

    /** Farben aus der Material-Darker-Palette, siehe css/darker-ui.css. */
    private final Color button;
    private final Color buttonHover;
    private final Color buttonPressed;
    private final Color accent;
    private final Color onAccent;
    private final Color text;
    private final Color textDisabled;
    private final Color outline;
    private final Color underline;

    /** Zustand pro Element, den macOS nicht verraet. */
    private static final class State {
        boolean hover;
        boolean pressed;
    }

    private MaterialControls(Display display) {
        button = new Color(display, 0x2A, 0x2A, 0x2A);
        buttonHover = new Color(display, 0x32, 0x32, 0x32);
        buttonPressed = new Color(display, 0x40, 0x40, 0x40);
        accent = new Color(display, 0xFF, 0x98, 0x00);
        onAccent = new Color(display, 0x21, 0x21, 0x21);
        text = new Color(display, 0xB0, 0xBE, 0xC5);
        textDisabled = new Color(display, 0x61, 0x61, 0x61);
        outline = new Color(display, 0x61, 0x61, 0x61);
        underline = new Color(display, 0x47, 0x47, 0x47);
    }

    /** Im UI-Thread aufrufen. */
    static void install(Display display) {
        if (!"cocoa".equals(SWT.getPlatform())) {
            // Nur auf macOS ausprobiert. Unter Windows/Linux zeichnen die Elemente anders.
            return;
        }
        MaterialControls controls = new MaterialControls(display);
        // Jedes Element wird beim ersten Zeichnen eingerichtet. So werden auch Dialoge
        // und Wizard-Seiten erfasst, die erst spaeter entstehen.
        display.addFilter(SWT.Paint, controls::firstPaint);
    }

    private void firstPaint(Event event) {
        if (!(event.widget instanceof Control control) || control.getData(STATE_KEY) != null) {
            return;
        }
        Kind kind = kindOf(control);
        if (kind == null) {
            return;
        }
        if (!isDark(control.getParent().getBackground())) {
            control.setData(STATE_KEY, Boolean.FALSE); // hell: nie anfassen, nur merken
            return;
        }
        State state = new State();
        control.setData(STATE_KEY, state);
        noFocusRing(control);
        Listener repaint = e -> control.redraw();
        control.addListener(SWT.FocusIn, repaint);
        control.addListener(SWT.FocusOut, repaint);
        if (kind == Kind.PUSH || kind == Kind.COMBO) {
            control.addListener(SWT.MouseEnter, e -> {
                state.hover = true;
                control.redraw();
            });
            control.addListener(SWT.MouseExit, e -> {
                state.hover = false;
                state.pressed = false;
                control.redraw();
            });
            control.addListener(SWT.MouseDown, e -> {
                state.pressed = e.button == 1;
                control.redraw();
            });
            control.addListener(SWT.MouseUp, e -> {
                state.pressed = false;
                control.redraw();
            });
        }
        if (kind == Kind.CHECK || kind == Kind.PUSH) {
            control.addListener(SWT.Selection, repaint);
        }
        if (kind == Kind.COMBO) {
            control.addListener(SWT.Modify, repaint);
            control.addListener(SWT.Selection, repaint);
        }
        control.addListener(SWT.Paint, e -> {
            switch (kind) {
                case PUSH -> paintPush((Button) control, state, e.gc);
                case CHECK -> paintCheck((Button) control, e.gc);
                case COMBO -> paintCombo((Combo) control, state, e.gc);
                case TEXT -> paintText((Text) control, e.gc);
            }
        });
        control.redraw(); // das laufende Zeichnen kam noch ohne uns
    }

    private enum Kind {
        PUSH, CHECK, COMBO, TEXT
    }

    private static Kind kindOf(Control control) {
        int style = control.getStyle();
        if (control instanceof Button) {
            if ((style & (SWT.PUSH | SWT.TOGGLE)) != 0) {
                return Kind.PUSH;
            }
            // Mehrzeilige (umbrechende) Checkboxen bleiben nativ: Umbruch zeichnet SWT hier nicht.
            // Ebenso Checkboxen mit Bild (z. B. der Hilfe-Knopf): das Bild wuerde sonst verschwinden.
            if ((style & (SWT.CHECK | SWT.RADIO)) != 0 && (style & SWT.WRAP) == 0
                    && ((Button) control).getImage() == null) {
                return Kind.CHECK;
            }
            return null;
        }
        if (control instanceof Combo && (style & SWT.READ_ONLY) != 0) {
            return Kind.COMBO;
        }
        if (control instanceof Text && (style & SWT.BORDER) != 0
                && (style & (SWT.MULTI | SWT.SEARCH)) == 0) {
            return Kind.TEXT;
        }
        return null;
    }

    // ---------------------------------------------------------------- Zeichnen

    private void paintPush(Button b, State state, GC gc) {
        Point size = b.getSize();
        gc.setAntialias(SWT.ON);
        clear(b, gc, size);
        boolean enabled = b.isEnabled();
        boolean isDefault = enabled && b.getShell().getDefaultButton() == b;
        boolean toggled = (b.getStyle() & SWT.TOGGLE) != 0 && b.getSelection();
        Color fill;
        if (isDefault) {
            fill = accent;
        } else if (state.pressed || toggled) {
            fill = buttonPressed;
        } else if (state.hover && enabled) {
            fill = buttonHover;
        } else {
            fill = button;
        }
        // macOS-Buttons haben oben/unten etwas Luft fuer Schatten; die bleibt frei.
        Rectangle r = new Rectangle(2, 3, size.x - 4, size.y - 6);
        gc.setBackground(fill);
        gc.fillRoundRectangle(r.x, r.y, r.width, r.height, 8, 8);
        if (b.isFocusControl() && !isDefault) {
            gc.setForeground(accent);
            gc.drawRoundRectangle(r.x, r.y, r.width - 1, r.height - 1, 8, 8);
        } else if (isDefault && state.pressed) {
            gc.setAlpha(60);
            gc.setBackground(onAccent);
            gc.fillRoundRectangle(r.x, r.y, r.width, r.height, 8, 8);
            gc.setAlpha(255);
        }

        Color fg = !enabled ? textDisabled : isDefault ? onAccent : text;
        String label = b.getText();
        Image image = b.getImage();
        int flags = SWT.DRAW_MNEMONIC | SWT.DRAW_TRANSPARENT;
        Point ts = label.isEmpty() ? new Point(0, 0) : gc.textExtent(label, flags);
        int gap = image != null && !label.isEmpty() ? 4 : 0;
        int iw = image != null ? image.getBounds().width : 0;
        int ih = image != null ? image.getBounds().height : 0;
        int x = (size.x - (iw + gap + ts.x)) / 2;
        if (image != null) {
            gc.drawImage(image, x, (size.y - ih) / 2);
        }
        if (!label.isEmpty()) {
            gc.setForeground(fg);
            gc.drawText(label, x + iw + gap, (size.y - ts.y) / 2, flags);
        }
    }

    private void paintCheck(Button b, GC gc) {
        Point size = b.getSize();
        gc.setAntialias(SWT.ON);
        clear(b, gc, size);
        boolean enabled = b.isEnabled();
        boolean on = b.getSelection();
        boolean radio = (b.getStyle() & SWT.RADIO) != 0;
        Color mark = enabled ? accent : outline;
        Color rim = b.isFocusControl() ? accent : outline;
        int box = 14;
        int bx = 2;
        int by = (size.y - box) / 2;
        gc.setLineWidth(2);
        if (radio) {
            if (on) {
                gc.setBackground(mark);
                gc.fillOval(bx, by, box, box);
                gc.setBackground(b.getParent().getBackground());
                gc.fillOval(bx + 2, by + 2, box - 4, box - 4);
                gc.setBackground(mark);
                gc.fillOval(bx + 4, by + 4, box - 8, box - 8);
            } else {
                gc.setForeground(rim);
                gc.drawOval(bx + 1, by + 1, box - 2, box - 2);
            }
        } else if (on || b.getGrayed()) {
            gc.setBackground(mark);
            gc.fillRoundRectangle(bx, by, box, box, 4, 4);
            gc.setForeground(onAccent);
            if (b.getGrayed()) {
                gc.drawLine(bx + 4, by + box / 2, bx + box - 4, by + box / 2);
            } else {
                gc.drawPolyline(new int[] { bx + 3, by + 7, bx + 6, by + 10, bx + 11, by + 4 });
            }
        } else {
            gc.setForeground(rim);
            gc.drawRoundRectangle(bx + 1, by + 1, box - 2, box - 2, 4, 4);
        }
        gc.setLineWidth(1);
        String label = b.getText();
        if (!label.isEmpty()) {
            int flags = SWT.DRAW_MNEMONIC | SWT.DRAW_TRANSPARENT | SWT.DRAW_DELIMITER;
            Point ts = gc.textExtent(label, flags);
            gc.setForeground(enabled ? foreground(b) : textDisabled);
            gc.drawText(label, bx + box + 6, (size.y - ts.y) / 2, flags);
        }
    }

    private void paintCombo(Combo c, State state, GC gc) {
        Point size = c.getSize();
        gc.setAntialias(SWT.ON);
        clear(c, gc, size);
        boolean enabled = c.isEnabled();
        gc.setBackground(state.hover && enabled ? buttonHover : button);
        gc.fillRoundRectangle(1, 2, size.x - 2, size.y - 4, 8, 8);
        if (c.isFocusControl()) {
            gc.setForeground(accent);
            gc.drawRoundRectangle(1, 2, size.x - 3, size.y - 5, 8, 8);
        }
        Color fg = enabled ? foreground(c) : textDisabled;
        gc.setForeground(fg);
        String value = c.getText();
        Point ts = gc.textExtent(value);
        gc.setClipping(0, 0, size.x - 24, size.y);
        gc.drawText(value, 9, (size.y - ts.y) / 2, true);
        gc.setClipping((Rectangle) null);
        int cx = size.x - 14;
        int cy = size.y / 2;
        gc.setLineWidth(2);
        gc.drawPolyline(new int[] { cx - 4, cy - 2, cx, cy + 2, cx + 4, cy - 2 });
        gc.setLineWidth(1);
    }

    /** Statt Kasten nur eine Linie unten, im Fokus in der Akzentfarbe (Material-Stil). */
    private void paintText(Text t, GC gc) {
        Point size = t.getSize();
        // Den nativen Rahmen mit der Feldfarbe uebermalen; der Text liegt innen.
        gc.setForeground(t.getBackground());
        gc.setLineWidth(3);
        gc.drawRectangle(1, 1, size.x - 3, size.y - 3);
        gc.setLineWidth(1);
        boolean focus = t.isFocusControl() && t.getEditable() && t.isEnabled();
        int thickness = focus ? 2 : 1;
        gc.setBackground(focus ? accent : underline);
        gc.fillRectangle(0, size.y - thickness, size.x, thickness);
    }

    // ---------------------------------------------------------------- Hilfen

    /** Den nativen Rahmen samt Schatten mit dem Hintergrund des Behaelters zudecken. */
    private static void clear(Control control, GC gc, Point size) {
        gc.setBackground(control.getParent().getBackground());
        gc.fillRectangle(0, 0, size.x, size.y);
    }

    private Color foreground(Control control) {
        Color fg = control.getForeground();
        return fg != null && isDark(control.getParent().getBackground()) && !isDark(fg) ? fg : text;
    }

    private static boolean isDark(Color color) {
        if (color == null) {
            return false;
        }
        RGB rgb = color.getRGB();
        double luminance = (0.2126 * rgb.red + 0.7152 * rgb.green + 0.0722 * rgb.blue) / 255.0;
        return luminance < 0.35;
    }

    /** Den blauen macOS-Fokusring abschalten; den Fokus zeigen wir selbst in der Akzentfarbe. */
    private static void noFocusRing(Control control) {
        try {
            Object view = AccentGlow.OwnBackground.field(control, "view");
            if (view != null) {
                view.getClass().getMethod("setFocusRingType", long.class).invoke(view, 1L); // NSFocusRingTypeNone
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            // dann bleibt der Ring eben
        }
    }
}
