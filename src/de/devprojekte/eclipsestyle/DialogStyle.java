package de.devprojekte.eclipsestyle;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Link;
import org.eclipse.swt.widgets.Shell;

/**
 * Dialogs as in IntelliJ. Links: in the accent color (CSS, swt-link-foreground-color) and without the
 * underline macOS draws under every link of an SWT Link; Eclipse Forms hyperlinks lose their
 * underline too. The old-style wizard banners (top right of New, Import, Export, project
 * wizards) are hidden, as IntelliJ's dialogs have none; on the dark theme they were bright spots.
 * Group boxes on the dark theme: macOS fills them a bit lighter than the page, while labels in
 * them may keep the page color (dark stripes behind every line); those paint no background.
 */
final class DialogStyle {

    private final Display display;
    private final Map<Control, Boolean> done = new WeakHashMap<>();
    private final boolean dark = Theme.dark();

    private DialogStyle(Display display) {
        this.display = display;
    }

    static void install(Display display) {
        DialogStyle style = new DialogStyle(display);
        display.addFilter(SWT.Paint, style::painted);
        display.addFilter(SWT.Show, style::painted);
        for (Shell shell : display.getShells()) {
            style.scan(shell);
        }
    }

    private void painted(Event event) {
        if (event.widget instanceof Composite composite && !composite.isDisposed()) {
            for (Control child : composite.getChildren()) {
                check(child);
            }
        } else if (event.widget instanceof Label label) {
            banner(label);
        }
    }

    private void scan(Control control) {
        check(control);
        if (control instanceof Composite composite) {
            for (Control child : composite.getChildren()) {
                scan(child);
            }
        }
    }

    private void check(Control control) {
        if (control instanceof Link link) {
            if (done.put(link, Boolean.TRUE) == null) {
                noUnderline(link);
            }
        } else if (control instanceof Label label) {
            banner(label);
        } else if (dark && control instanceof org.eclipse.swt.widgets.Group group) {
            if (done.put(group, Boolean.TRUE) == null) {
                inBox(group, group.getBackground());
            }
        } else if (control.getClass().getSimpleName().endsWith("Hyperlink") && done.put(control, Boolean.TRUE) == null) {
            try {
                control.getClass().getMethod("setUnderlined", boolean.class).invoke(control, false);
                control.redraw();
            } catch (ReflectiveOperationException | RuntimeException e) {
                // keeps its underline
            }
        }
    }

    /** Removes the underline from the link attributes of the native text view (macOS). */
    private static void noUnderline(Link link) {
        if (!"cocoa".equals(SWT.getPlatform())) {
            return;
        }
        try {
            Object view = AccentGlow.OwnBackground.field(link, "view");
            if (view == null) {
                return;
            }
            long id = view.getClass().getField("id").getLong(view);
            Class<?> os = Class.forName("org.eclipse.swt.internal.cocoa.OS");
            Method sel = os.getMethod("sel_registerName", String.class);
            Method send = os.getMethod("objc_msgSend", long.class, long.class);
            Method sendLong = os.getMethod("objc_msgSend", long.class, long.class, long.class);
            Object underlineName = os.getField("NSUnderlineStyleAttributeName").get(null);
            long underline = underlineName.getClass().getField("id").getLong(underlineName);
            long attributes = (long) send.invoke(null, id, sel.invoke(null, "linkTextAttributes"));
            if (attributes == 0) {
                return;
            }
            long copy = (long) send.invoke(null, attributes, sel.invoke(null, "mutableCopy"));
            sendLong.invoke(null, copy, sel.invoke(null, "removeObjectForKey:"), underline);
            sendLong.invoke(null, id, sel.invoke(null, "setLinkTextAttributes:"), copy);
            send.invoke(null, copy, sel.invoke(null, "release"));
            link.redraw();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            // keeps its underline
        }
    }

    /**
     * Dark theme: macOS fills a group's box a bit lighter than the page. Labels and plain
     * composites in it that paint the page color would show as dark stripes, so they paint no
     * background and the box shows through.
     */
    private static void inBox(Composite parent, org.eclipse.swt.graphics.Color page) {
        for (Control child : parent.getChildren()) {
            boolean plain = child.getClass() == Composite.class;
            if ((plain || child instanceof Label || child instanceof org.eclipse.swt.custom.CLabel)
                    && page.equals(child.getBackground())) {
                child.setBackground(null);
            }
            if (plain) {
                inBox((Composite) child, page);
            }
        }
    }

    /** Hides the banner image of a title area dialog (wizards). */
    private void banner(Label label) {
        if (label.isDisposed() || label.getImage() == null) {
            return;
        }
        Object window = label.getShell().getData();
        if (!(window instanceof org.eclipse.jface.dialogs.TitleAreaDialog dialog)) {
            return;
        }
        try {
            if (AccentGlow.OwnBackground.field(dialog, "titleImageLabel") != label) {
                return;
            }
        } catch (IllegalAccessException | RuntimeException e) {
            return;
        }
        // Not while painting: the wizard sets a new banner on every page, it is hidden each time.
        display.asyncExec(() -> {
            if (!label.isDisposed() && label.getImage() != null) {
                dialog.setTitleImage(null);
            }
        });
    }
}
