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
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Shell;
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

    /** Hoehe der Buttons in Punkten, wie bei IntelliJ Material (macOS: ca. 21). */
    private static final int BUTTON_HEIGHT = 30;
    /** Hover: erst wird die Schrift hell, nach dieser Pause blendet die Flaeche ueber. */
    private static final int HOVER_DELAY_MS = 70;
    private static final int HOVER_FADE_MS = 160;
    private static final int FRAME_MS = 16;

    /** Farben wie IntelliJ Material Darker (aus Bildschirmfotos gemessen). */
    private static final RGB BUTTON = new RGB(0x2A, 0x2A, 0x2A);
    private static final RGB BUTTON_DEFAULT = new RGB(0x32, 0x32, 0x32);
    private static final RGB BUTTON_HOVER = new RGB(0x3A, 0x3A, 0x3A);
    private static final RGB BUTTON_TEXT = new RGB(0x72, 0x72, 0x72);
    private static final RGB BUTTON_TEXT_HOT = new RGB(0xFF, 0xFF, 0xFF);

    private final Color buttonPressed;
    private final Color buttonShadow;
    private final Color accent;
    private final Color onAccent;
    private final Color text;
    private final Color textDisabled;
    private final Color outline;
    private final Color border;
    /** Fette Variante je Schrift fuer die Button-Beschriftung. */
    private final Map<FontData, Font> boldFonts = new HashMap<>();
    private final Display display;

    /** Zustand pro Element, den macOS nicht verraet. */
    private static final class State {
        boolean hover;
        boolean pressed;
        /** 0 = normal, 1 = Hover-Flaeche ganz eingeblendet. */
        double fade;
        /** Zaehlt hoch, damit alte Animationsschritte nach Richtungswechsel verfallen. */
        int animation;
    }

    private MaterialControls(Display display) {
        this.display = display;
        buttonPressed = new Color(display, 0x44, 0x44, 0x44);
        buttonShadow = new Color(display, 0x1D, 0x1D, 0x1D);
        accent = new Color(display, 0xFF, 0x98, 0x00);
        onAccent = new Color(display, 0x21, 0x21, 0x21);
        text = new Color(display, 0xB0, 0xBE, 0xC5);
        textDisabled = new Color(display, 0x4D, 0x4D, 0x4D);
        outline = new Color(display, 0x61, 0x61, 0x61);
        border = new Color(display, 0x3F, 0x3F, 0x3F);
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
        // Bevor ein Dialog sichtbar wird: Buttons auf IntelliJ-Hoehe bringen und den
        // Dialog so weit vergroessern, dass dadurch nichts gequetscht wird.
        display.addFilter(SWT.Show, e -> {
            if (e.widget instanceof Shell shell) {
                controls.raiseButtons(shell);
            }
        });
    }

    private void raiseButtons(Shell shell) {
        if (shell.isDisposed() || !isDark(shell.getBackground())) {
            return;
        }
        boolean[] changed = { false };
        forEachButton(shell, b -> changed[0] |= raise(b));
        if (!changed[0]) {
            return;
        }
        Point size = shell.getSize();
        shell.layout(true, true);
        Point wanted = shell.computeSize(size.x, SWT.DEFAULT);
        if (wanted.y > size.y && wanted.y - size.y < 200) {
            shell.setSize(size.x, wanted.y);
        }
    }

    private static void forEachButton(Composite parent, java.util.function.Consumer<Button> action) {
        for (Control child : parent.getChildren()) {
            if (child instanceof Button b) {
                action.accept(b);
            } else if (child instanceof Composite c) {
                forEachButton(c, action);
            }
        }
    }

    /** Push-Buttons mit Text auf IntelliJ-Hoehe bringen (nur bei GridLayout). */
    private static boolean raise(Button b) {
        if ((b.getStyle() & (SWT.PUSH | SWT.TOGGLE)) == 0 || b.getText().isEmpty()
                || !(b.getLayoutData() instanceof GridData data) || !isDark(b.getParent().getBackground())) {
            return false;
        }
        if (data.heightHint != SWT.DEFAULT && data.heightHint >= BUTTON_HEIGHT) {
            return false;
        }
        data.heightHint = BUTTON_HEIGHT;
        return true;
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
        if (kind == Kind.PUSH && raise((Button) control)) {
            // Erst spaeter entstandene Buttons (z. B. auf der naechsten Wizard-Seite)
            control.getDisplay().asyncExec(() -> {
                if (!control.isDisposed()) {
                    control.requestLayout();
                }
            });
        }
        if (kind == Kind.TEXT) {
            matchBackground((Text) control);
        }
        if (kind == Kind.PUSH || kind == Kind.COMBO) {
            control.addListener(SWT.MouseEnter, e -> {
                state.hover = true;
                control.redraw(); // Schrift sofort hell
                if (kind == Kind.PUSH) {
                    animate(control, state, 1, HOVER_DELAY_MS);
                }
            });
            control.addListener(SWT.MouseExit, e -> {
                state.hover = false;
                state.pressed = false;
                control.redraw();
                if (kind == Kind.PUSH) {
                    animate(control, state, 0, 0);
                }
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

    /** Hover-Flaeche weich ein- bzw. ausblenden. */
    private static void animate(Control control, State state, double target, int delay) {
        int run = ++state.animation;
        double step = (double) FRAME_MS / HOVER_FADE_MS;
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            if (control.isDisposed() || run != state.animation) {
                return;
            }
            state.fade = target > state.fade ? Math.min(target, state.fade + step) : Math.max(target, state.fade - step);
            control.redraw();
            if (state.fade != target) {
                control.getDisplay().timerExec(FRAME_MS, tick[0]);
            }
        };
        control.getDisplay().timerExec(Math.max(delay, 1), tick[0]);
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

    /**
     * Flacher Button wie IntelliJ Material: Flaeche fast so hoch wie das Element,
     * Beschriftung fett in Grossbuchstaben, grau; beim Hover sofort weiss, die
     * Flaeche blendet kurz danach heller. Der Standard-Button ist heller mit
     * weisser Schrift.
     */
    private void paintPush(Button b, State state, GC gc) {
        Point size = b.getSize();
        gc.setAntialias(SWT.ON);
        gc.setTextAntialias(SWT.ON);
        clear(b, gc, size);
        boolean enabled = b.isEnabled();
        boolean isDefault = enabled && b.getShell().getDefaultButton() == b;
        boolean toggled = (b.getStyle() & SWT.TOGGLE) != 0 && b.getSelection();

        RGB base = isDefault ? BUTTON_DEFAULT : BUTTON;
        Color fill = state.pressed || toggled ? buttonPressed
                : new Color(mix(base, BUTTON_HOVER, enabled ? state.fade : 0));
        // Unten 1 pt dunkler Schatten wie im Vorbild; links/rechts 1 pt Luft.
        int h = size.y - 2;
        gc.setBackground(buttonShadow);
        gc.fillRoundRectangle(1, 1, size.x - 2, h + 1, 6, 6);
        gc.setBackground(fill);
        gc.fillRoundRectangle(1, 0, size.x - 2, h, 6, 6);
        if (b.isFocusControl() && enabled) {
            gc.setForeground(accent);
            gc.drawRoundRectangle(1, 0, size.x - 3, h - 1, 6, 6);
        }

        RGB fgRgb = !enabled ? textDisabled.getRGB()
                : state.hover || state.pressed || isDefault ? BUTTON_TEXT_HOT : BUTTON_TEXT;
        String label = b.getText().toUpperCase(Locale.ROOT);
        Image image = b.getImage();
        int flags = SWT.DRAW_MNEMONIC | SWT.DRAW_TRANSPARENT;
        Font previous = gc.getFont();
        gc.setFont(bold(b.getFont()));
        Point ts = label.isEmpty() ? new Point(0, 0) : gc.textExtent(label, flags);
        int gap = image != null && !label.isEmpty() ? 4 : 0;
        int iw = image != null ? image.getBounds().width : 0;
        int ih = image != null ? image.getBounds().height : 0;
        int x = (size.x - (iw + gap + ts.x)) / 2;
        if (image != null) {
            gc.drawImage(image, x, (h - ih) / 2);
        }
        if (!label.isEmpty()) {
            gc.setForeground(new Color(fgRgb));
            gc.drawText(label, x + iw + gap, (h - ts.y) / 2, flags);
        }
        gc.setFont(previous);
    }

    private Font bold(Font font) {
        FontData data = font.getFontData()[0];
        return boldFonts.computeIfAbsent(data, d -> {
            FontData copy = new FontData(d.getName(), d.getHeight(), SWT.BOLD);
            return new Font(display, copy);
        });
    }

    private static RGB mix(RGB a, RGB b, double t) {
        return new RGB((int) Math.round(a.red + (b.red - a.red) * t),
                (int) Math.round(a.green + (b.green - a.green) * t),
                (int) Math.round(a.blue + (b.blue - a.blue) * t));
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

    /** Auswahlliste wie ein Eingabefeld: duenner runder Rahmen, Pfeil rechts, Fokus orange. */
    private void paintCombo(Combo c, State state, GC gc) {
        Point size = c.getSize();
        gc.setAntialias(SWT.ON);
        clear(c, gc, size);
        boolean enabled = c.isEnabled();
        frame(gc, size, 1, c.isFocusControl() && enabled, state.hover && enabled);
        Color fg = enabled ? foreground(c) : textDisabled;
        gc.setForeground(fg);
        String value = c.getText();
        Point ts = gc.textExtent(value);
        gc.setClipping(0, 0, size.x - 24, size.y);
        gc.drawText(value, 9, (size.y - ts.y) / 2, true);
        gc.setClipping((Rectangle) null);
        int cx = size.x - 14;
        int cy = size.y / 2;
        gc.setForeground(enabled ? text : textDisabled);
        gc.setLineWidth(1);
        gc.drawPolyline(new int[] { cx - 4, cy - 2, cx, cy + 2, cx + 4, cy - 2 });
    }

    /** Eingabefeld wie IntelliJ: duenner runder Rahmen, im Fokus 2 pt in der Akzentfarbe. */
    private void paintText(Text t, GC gc) {
        Point size = t.getSize();
        gc.setAntialias(SWT.ON);
        matchBackground(t);
        // Den nativen Kasten (liegt ca. 2 px innen) samt Ecken mit dem Hintergrund zudecken.
        // Der native Rahmen bleibt aktiv, weil er den Innenabstand des Textes vorgibt.
        int band = 3;
        gc.setBackground(t.getParent().getBackground());
        gc.fillRectangle(0, 0, size.x, band);
        gc.fillRectangle(0, size.y - band, size.x, band);
        gc.fillRectangle(0, 0, band, size.y);
        gc.fillRectangle(size.x - band, 0, band, size.y);
        boolean focus = t.isFocusControl() && t.getEditable() && t.isEnabled();
        frame(gc, size, 0, focus, false);
    }

    /** Runder Rahmen um ein Feld; inset = Abstand oben/unten. */
    private void frame(GC gc, Point size, int inset, boolean focus, boolean hover) {
        int arc = 8;
        if (focus) {
            gc.setForeground(accent);
            gc.setLineWidth(2);
            gc.drawRoundRectangle(1, inset + 1, size.x - 2, size.y - 2 * inset - 2, arc, arc);
            gc.setLineWidth(1);
        } else {
            gc.setForeground(hover ? outline : border);
            gc.drawRoundRectangle(0, inset, size.x - 1, size.y - 2 * inset - 1, arc, arc);
        }
    }

    /** Feld hat dieselbe Farbe wie sein Hintergrund (wie bei IntelliJ), nur der Rahmen hebt es ab. */
    private static void matchBackground(Text t) {
        Color parent = t.getParent().getBackground();
        if (t.getEditable() && !parent.equals(t.getBackground())) {
            t.setBackground(parent);
        }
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
