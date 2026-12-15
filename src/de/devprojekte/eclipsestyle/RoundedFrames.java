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
import org.eclipse.swt.custom.CCombo;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.ViewForm;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Scrollable;
import org.eclipse.swt.widgets.Spinner;
import org.eclipse.swt.widgets.Text;

/**
 * Boxes with a border (lists, trees, tables and panels in dialogs, e.g. Run Configurations,
 * Install, Open Resource) get rounded corners and a thin line in the theme's border color
 * instead of macOS's square bezel.
 * <p>
 * How: the native scroll view loses its bezel; its layer clips the content to rounded
 * corners and draws a 1 pt line in the border color along them. Input fields and
 * drop-downs are left to {@link MaterialControls}.
 */
final class RoundedFrames {

    private static final String KEY = "de.devprojekte.eclipsestyle.roundedFrame";
    private static final String SEEN_KEY = "de.devprojekte.eclipsestyle.roundedFrameSeen";
    private static final double RADIUS = 6;
    private static final RGB LINE = Theme.dark() ? new RGB(0x3F, 0x3F, 0x3F) : new RGB(0xD0, 0xD3, 0xD9);

    private RoundedFrames() {
    }

    static void install(Display display) {
        if (!"cocoa".equals(SWT.getPlatform())) {
            return;
        }
        display.addFilter(SWT.Paint, e -> {
            if (e.widget instanceof ViewForm form && form.getData(SEEN_KEY) == null) {
                // ViewForm draws its own square border (Run Configurations, the details line of
                // Open Resource / Open Type): switch it off and round the form like the others.
                form.setData(SEEN_KEY, Boolean.TRUE);
                if (!Boolean.TRUE.equals(fieldValue(form, "showBorder"))) {
                    return;
                }
                form.setBorderVisible(false);
                if (round(form)) {
                    form.setData(KEY, Boolean.TRUE);
                }
                return;
            }
            if (e.widget instanceof CTabFolder folder && folder.getData(SEEN_KEY) == null) {
                // View stacks and the editor area are the rounded cards (RoundedPanels): no frame
                // around them, only macOS's bezel removed so the cards keep their full size.
                folder.setData(SEEN_KEY, Boolean.TRUE);
                if ((folder.getStyle() & SWT.BORDER) != 0) {
                    noBezel(folder);
                }
                return;
            }
            if (e.widget instanceof Scrollable control && control.getData(SEEN_KEY) == null) {
                control.setData(SEEN_KEY, Boolean.TRUE);
                if (wanted(control) && round(control)) {
                    control.setData(KEY, Boolean.TRUE);
                }
            }
        });
    }

    private static boolean wanted(Scrollable control) {
        if ((control.getStyle() & SWT.BORDER) == 0 || control.getParent() == null) {
            return false;
        }
        // Fields and drop-downs have their own look (MaterialControls).
        return !(control instanceof Text || control instanceof Combo || control instanceof CCombo
                || control instanceof Spinner);
    }

    /**
     * No bezel, content clipped to rounded corners: on the scroll view of a control with a
     * native border, else on the control's own view.
     */
    private static boolean round(Control control) {
        try {
            Object scrollView = AccentGlow.OwnBackground.field(control, "scrollView");
            Object view = scrollView != null ? scrollView : AccentGlow.OwnBackground.field(control, "view");
            if (view == null) {
                return false;
            }
            long id = view.getClass().getField("id").getLong(view);
            if (id == 0) {
                return false;
            }
            Class<?> os = Class.forName("org.eclipse.swt.internal.cocoa.OS");
            java.lang.reflect.Method sel = os.getMethod("sel_registerName", String.class);
            java.lang.reflect.Method sendLong = os.getMethod("objc_msgSend", long.class, long.class, long.class);
            java.lang.reflect.Method sendBool = os.getMethod("objc_msgSend", long.class, long.class, boolean.class);
            java.lang.reflect.Method sendDouble = os.getMethod("objc_msgSend", long.class, long.class, double.class);
            java.lang.reflect.Method send = os.getMethod("objc_msgSend", long.class, long.class);
            if (scrollView != null) {
                sendLong.invoke(null, id, sel.invoke(null, "setBorderType:"), 0L); // NSNoBorder
            }
            sendBool.invoke(null, id, sel.invoke(null, "setWantsLayer:"), true);
            long layer = (long) send.invoke(null, id, sel.invoke(null, "layer"));
            if (layer == 0) {
                return false;
            }
            sendDouble.invoke(null, layer, sel.invoke(null, "setCornerRadius:"), RADIUS);
            sendBool.invoke(null, layer, sel.invoke(null, "setMasksToBounds:"), true);
            // The line itself: drawn by the layer on top of the content, so it is there even
            // when the control fills its parent and nothing around it could draw it.
            long space = (long) os.getMethod("CGColorSpaceCreateDeviceRGB").invoke(null);
            long color = (long) os.getMethod("CGColorCreate", long.class, double[].class).invoke(null, space,
                    new double[] { LINE.red / 255.0, LINE.green / 255.0, LINE.blue / 255.0, 1 });
            os.getMethod("CGColorSpaceRelease", long.class).invoke(null, space);
            sendLong.invoke(null, layer, sel.invoke(null, "setBorderColor:"), color);
            os.getMethod("CGColorRelease", long.class).invoke(null, color);
            sendDouble.invoke(null, layer, sel.invoke(null, "setBorderWidth:"), 1.0);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return false;
        }
    }

    private static void noBezel(Control control) {
        try {
            Object scrollView = AccentGlow.OwnBackground.field(control, "scrollView");
            if (scrollView == null) {
                return;
            }
            long id = scrollView.getClass().getField("id").getLong(scrollView);
            Class<?> os = Class.forName("org.eclipse.swt.internal.cocoa.OS");
            long sel = (long) os.getMethod("sel_registerName", String.class).invoke(null, "setBorderType:");
            os.getMethod("objc_msgSend", long.class, long.class, long.class).invoke(null, id, sel, 0L);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            // keep it
        }
    }

    private static Object fieldValue(Object o, String name) {
        try {
            return AccentGlow.OwnBackground.field(o, name);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }
}
