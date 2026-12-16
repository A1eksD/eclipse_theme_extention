/*
 * Copyright (c) 2026 DevProjekte and contributors
 *
 * This program and the accompanying materials are made available under the
 * Eclipse Public License 2.0: https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package de.devprojekte.eclipsestyle;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.ToolItem;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

/**
 * Replaces the toolbar, view, perspective and menu icons of Eclipse with flat Codicons
 * (icons/codicons, CC BY 4.0, see THIRD-PARTY-NOTICES.md).
 *
 * Which icon belongs to which function is listed in icons/icon-map.txt, keyed by the id
 * of the view, command, action or contribution behind the item. The SVGs are recolored
 * once into the plugin's state folder and loaded the way Eclipse loads its own SVG icons,
 * so they stay sharp at every zoom level.
 *
 * Where possible the existing image object gets the new content (see
 * FolderIcons.Transplant): Eclipse keeps using its image when it refreshes an item,
 * and menus that share the image change too. Otherwise the item gets the new image.
 */
final class ModernIcons {

    private static final boolean DEBUG = Boolean.getBoolean("de.devprojekte.eclipsestyle.debug");
    private static final int SIZE = 16;
    private static final String DISABLED = "disabled";
    /**
     * Disabled icons: the normal icon color at reduced opacity (like IntelliJ), so they blend
     * with whatever is behind them (bar, accent gradient) and stay visible but muted.
     * Dark theme 0.6; the light theme needs 0.7, because the pastel accent behind it is light too.
     */
    private static final String DISABLED_OPACITY = Theme.dark() ? "0.6" : "0.7";
    private static final String MENU_KEY = "de.devprojekte.eclipsestyle.modernIcons";

    /** Icon colors as in IntelliJ's new UI: light icons on the dark theme, dark ones on the light theme. */
    private static final Map<String, String> DARK_COLORS = Map.ofEntries(
                    Map.entry("fg", "#CED0D6"), Map.entry("dim", "#8C9099"), Map.entry(DISABLED, "#CED0D6"),
                    Map.entry("green", "#5FB865"), Map.entry("red", "#E06C75"), Map.entry("blue", "#548AF7"),
                    Map.entry("amber", "#D9A343"), Map.entry("yellow", "#E5C07B"), Map.entry("purple", "#B07FE0"),
                    Map.entry("teal", "#4FB5A5"), Map.entry("orange", "#E08855"));
    private static final Map<String, String> LIGHT_COLORS = Map.ofEntries(
                    Map.entry("fg", "#4C5059"), Map.entry("dim", "#6C707E"), Map.entry(DISABLED, "#4C5059"),
                    Map.entry("green", "#208A3C"), Map.entry("red", "#DB3B4B"), Map.entry("blue", "#3574F0"),
                    Map.entry("amber", "#C27D04"), Map.entry("yellow", "#B88A00"), Map.entry("purple", "#834DF0"),
                    Map.entry("teal", "#0E8A7E"), Map.entry("orange", "#D9601A"));
    private static final Map<String, String> COLORS = Theme.dark() ? DARK_COLORS : LIGHT_COLORS;

    /** Color name of the icon each toolbar button got (for the hover, see ToolbarHover). */
    private static final Map<ToolItem, String> HUES = new java.util.WeakHashMap<>();

    /**
     * The icon color of a toolbar button, or null for the neutral gray icons
     * (and for buttons whose icon the plugin did not replace).
     */
    static org.eclipse.swt.graphics.RGB hue(ToolItem item) {
        String name = HUES.get(item);
        if (name == null || "fg".equals(name) || "dim".equals(name) || !COLORS.containsKey(name)) {
            return null;
        }
        int rgb = Integer.parseInt(COLORS.get(name).substring(1), 16);
        return new org.eclipse.swt.graphics.RGB(rgb >> 16, (rgb >> 8) & 0xFF, rgb & 0xFF);
    }

    private record Target(String icon, String color) {
    }

    private final Display display;
    private final Bundle bundle;
    private final File cache;
    private final Map<String, Target> map = new HashMap<>();
    /** "word:" entries in file order: a view, perspective or wizard whose name contains the word. */
    private final List<Map.Entry<java.util.regex.Pattern, Target>> words = new ArrayList<>();
    /** Our own images, by icon and color. */
    private final Map<String, Image> images = new HashMap<>();
    /** Images we created; never replaced again. */
    private final Map<Image, Boolean> own = new WeakHashMap<>();
    /** label: lines of the map, in file order: the last resort for buttons and menu entries. */
    private final List<Map.Entry<java.util.regex.Pattern, Target>> labels = new ArrayList<>();
    /** The running instance (for the debug dumps of IconDump). */
    private static ModernIcons current;

    /** Scans a control and everything in it now, without waiting for it to be painted (debug dumps). */
    static void scanNow(Control control) {
        if (current != null && control != null && !control.isDisposed()) {
            current.scanTree(control);
        }
    }

    private void scanTree(Control control) {
        try {
            scan(control);
        } catch (RuntimeException e) {
            if (DEBUG) {
                e.printStackTrace();
            }
        }
        if (control instanceof Composite composite) {
            for (Control child : composite.getChildren()) {
                scanTree(child);
            }
        }
    }

    /** Paints of a button or label whose image matched nothing yet (see scanImage). */
    private final Map<Control, Integer> misses = new WeakHashMap<>();

    /** true once the map has pixels: lines (only then images are hashed). */
    private final java.util.Set<String> pixelKeys = new java.util.HashSet<>();

    /**
     * A fingerprint of an image's pixels at 100 %, for buttons and labels that have nothing else
     * to recognize them by (no id, no text, no tooltip): pixels:<fingerprint> in the map. Only the
     * number is stored, never the foreign image itself.
     */
    static String pixelKey(Image image) {
        // Only the shape (which pixels are mostly opaque): some images come back with slightly
        // different colors each time they are read (SQL Monitor), so their colors never match twice.
        org.eclipse.swt.graphics.ImageData d = image.getImageData(100);
        int hash = 1;
        for (int y = 0; y < d.height; y++) {
            for (int x = 0; x < d.width; x++) {
                hash = 31 * hash + (d.getAlpha(x, y) >= 128 ? 1 : 0);
            }
        }
        return d.width + "x" + d.height + "-" + Integer.toHexString(hash);
    }

    /** The text next to an image label: the label, link or button right after it. */
    static String besideText(Control label) {
        Control[] siblings = label.getParent().getChildren();
        int at = java.util.Arrays.asList(siblings).indexOf(label);
        for (int i = at + 1; i < siblings.length && i <= at + 1; i++) {
            Control c = siblings[i];
            if (c instanceof org.eclipse.swt.widgets.Label l) {
                return l.getText();
            } else if (c instanceof org.eclipse.swt.widgets.Link l) {
                return l.getText().replaceAll("</?a[^>]*>", "");
            } else if (c instanceof org.eclipse.swt.widgets.Button b) {
                return b.getText();
            } else if (c instanceof org.eclipse.swt.custom.CLabel l) {
                return l.getText();
            } else if (c instanceof org.eclipse.swt.widgets.Text t) {
                return t.getMessage();
            }
            String text = call(c, "getText") instanceof String t ? t : null;
            if (text != null) {
                return text;
            }
        }
        return "";
    }

    /** true if the image is one of ours or already has our content (debug dumps). */
    static boolean isModern(Image image) {
        ModernIcons icons = current;
        return icons != null && image != null && (icons.own.containsKey(image) || icons.done.containsKey(image));
    }
    /** Eclipse images that already have our content, with the icon they show. */
    private final Map<Image, String> done = new WeakHashMap<>();
    /** What we last set on an item, so a repaint does not set it again. */
    private final Map<Object, Image> applied = new WeakHashMap<>();
    private final Map<Object, Image> appliedDisabled = new WeakHashMap<>();
    private final Set<Control> pending = new HashSet<>();
    private final boolean transplant = FolderIcons.Transplant.available();

    private ModernIcons(Display display, Bundle bundle, File cache) {
        this.display = display;
        this.bundle = bundle;
        this.cache = cache;
    }

    /** Call on the UI thread. */
    static void install(Display display) {
        Bundle bundle = FrameworkUtil.getBundle(ModernIcons.class);
        if (bundle == null) {
            return;
        }
        File cache;
        try {
            cache = Platform.getStateLocation(bundle).append("codicons-" + bundle.getVersion()).toFile();
        } catch (RuntimeException e) {
            cache = new File(System.getProperty("java.io.tmpdir"), "de.devprojekte.eclipsestyle-codicons");
        }
        ModernIcons icons = new ModernIcons(display, bundle, cache);
        current = icons;
        if (!icons.loadMap()) {
            return;
        }
        display.addFilter(SWT.Paint, icons::onPaint);
        display.addFilter(SWT.Show, icons::onShow);
        for (Shell shell : display.getShells()) {
            icons.scanAll(shell);
        }
    }

    // ------------------------------------------------------------ Map

    private boolean loadMap() {
        URL url = bundle.getEntry("icons/icon-map.txt");
        if (url == null) {
            return false;
        }
        try (BufferedReader in = new BufferedReader(new InputStreamReader(url.openStream(), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null;) {
                int hash = line.indexOf('#');
                if (hash >= 0) {
                    line = line.substring(0, hash);
                }
                int eq = line.indexOf('=');
                if (eq < 0) {
                    continue;
                }
                String key = line.substring(0, eq).trim();
                String[] value = line.substring(eq + 1).trim().split("\\s+");
                if (key.startsWith("pixels:")) {
                    pixelKeys.add(key);
                }
                if (key.startsWith("label:") && !value[0].isEmpty()) {
                    labels.add(Map.entry(java.util.regex.Pattern.compile("(^|[^\\p{L}\\p{N}])"
                            + java.util.regex.Pattern.quote(normalize(key.substring(6))) + "($|[^\\p{L}\\p{N}])"),
                            new Target(value[0], value.length > 1 ? value[1] : "fg")));
                } else if (key.startsWith("word:") && !value[0].isEmpty()) {
                    String word = normalize(key.substring(5));
                    words.add(Map.entry(java.util.regex.Pattern.compile("(^|[^\\p{L}\\p{N}])"
                            + java.util.regex.Pattern.quote(word)), new Target(value[0], value.length > 1 ? value[1] : "fg")));
                } else if (!key.isEmpty() && !value[0].isEmpty()) {
                    if (key.startsWith("registry:") && !map.containsKey(key)) {
                        registryKeys.add(key);
                    }
                    map.put(key.startsWith("tip:") ? "tip:" + normalize(key.substring(4))
                            : key.startsWith("menu:") ? "menu:" + normalize(key.substring(5)) : key,
                            new Target(value[0], value.length > 1 ? value[1] : "fg"));
                }
            }
        } catch (IOException e) {
            return false;
        }
        return !map.isEmpty();
    }

    // ------------------------------------------------------------ Finding

    private void onPaint(Event event) {
        if ((event.widget instanceof ToolBar || event.widget instanceof CTabFolder
                || event.widget instanceof Tree || event.widget instanceof Table
                || smallImage(event.widget) != null)
                && pending.add((Control) event.widget)) {
            Control control = (Control) event.widget;
            display.timerExec(80, () -> {
                pending.remove(control);
                if (!control.isDisposed()) {
                    scan(control);
                }
            });
        }
    }

    private void onShow(Event event) {
        if (event.widget instanceof Menu menu) {
            // Eclipse fills the menu in its own Show listener, which runs after this filter:
            // listen once on the menu itself, after Eclipse.
            if (menu.getData(MENU_KEY) == null) {
                menu.setData(MENU_KEY, Boolean.TRUE);
                menu.addListener(SWT.Show, e -> scan(menu));
            }
            scan(menu);
        } else if (event.widget instanceof Shell shell) {
            registries();
            display.timerExec(200, () -> {
                if (!shell.isDisposed()) {
                    scanAll(shell);
                }
            });
        }
    }


    /**
     * Images that are not on any button with an id, e.g. the "Link Prototype" icon in the
     * help text of Run Configurations: taken straight from the plug-in's image registry
     * ("registry:<bundle>/<class>/<key>" in the map) once that plug-in is running.
     */
    private void registries() {
        for (java.util.Iterator<String> it = registryKeys.iterator(); it.hasNext();) {
            String key = it.next();
            String[] parts = key.substring(9).split("/");
            Bundle owner = parts.length == 3 ? Platform.getBundle(parts[0]) : null;
            // A plug-in with its own start code: later, without starting it ourselves. Libraries
            // without one (JFace) are never "active"; they are ready once resolved.
            boolean library = owner != null && owner.getHeaders().get("Bundle-Activator") == null
                    && (owner.getState() & (Bundle.RESOLVED | Bundle.STARTING | Bundle.ACTIVE)) != 0;
            if (owner != null && owner.getState() != Bundle.ACTIVE && !library) {
                continue;
            }
            it.remove();
            if (owner == null) {
                continue;
            }
            Target target = map.get(key);
            try {
                Object image = registryImage(owner.loadClass(parts[1]), parts[2]);
                if (image instanceof Image i && !i.isDisposed() && !own.containsKey(i)) {
                    apply(i, target, target.color());
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
                if (DEBUG) {
                    ex.printStackTrace();
                }
            }
        }
    }

    /** registry: lines still to do (their plug-in is not running yet). */
    private final List<String> registryKeys = new ArrayList<>();

    /**
     * The image behind a registry key: getImage(String) or get(String) of the class
     * (e.g. DebugPluginImages, GitHubImages), or, for a constant holding an image
     * descriptor, getImage(descriptor) (e.g. CommonImages.FIND_CLEAR of Mylyn), or the image of a
     * field decoration (FieldDecorationRegistry.getDefault().getFieldDecoration(key)).
     */
    private static Object registryImage(Class<?> c, String key) throws ReflectiveOperationException {
        if (c == org.eclipse.jface.fieldassist.FieldDecorationRegistry.class) {
            org.eclipse.jface.fieldassist.FieldDecoration d = org.eclipse.jface.fieldassist.FieldDecorationRegistry
                    .getDefault().getFieldDecoration(key);
            return d != null ? d.getImage() : null;
        }
        for (String name : new String[] { "getImage", "get" }) {
            try {
                return c.getMethod(name, String.class).invoke(null, key);
            } catch (NoSuchMethodException e) {
                // next
            }
        }
        Object descriptor = c.getField(key).get(null);
        return c.getMethod("getImage", org.eclipse.jface.resource.ImageDescriptor.class).invoke(null, descriptor);
    }

    private void scan(Menu menu) {
        if (menu.isDisposed()) {
            return;
        }
        try {
            for (MenuItem item : menu.getItems()) {
                Image image = item.getImage();
                if (image == null || applied.get(item) == image) {
                    continue;
                }
                // Already one of ours (e.g. shared with a toolbar button): only the menu colors may differ
                String ours = done.get(image) != null ? done.get(image) : ownKey.get(image);
                if (ours != null) {
                    int space = ours.indexOf(' ');
                    Image inMenu = menuImage(ours.substring(0, space), ours.substring(space + 1));
                    if (inMenu != null) {
                        applied.put(item, inMenu);
                        item.setImage(inMenu);
                    }
                    continue;
                }
                if (own.containsKey(image)) {
                    continue;
                }
                Target target = find(item.getData(), null);
                if (target == null) {
                    target = byMenuText(item.getText());
                }
                if (target == null && item.getData() != null
                        && item.getData().getClass().getSimpleName().matches("ShowViewMenu|ShowInMenu|NewWizardMenu|.*Perspective.*")) {
                    target = byWords(item.getText());
                }
                if (target == null && isLaunch(item.getData())) {
                    // "1 ABAP Test Cockpit", "2 JUnit Test": by name without the number
                    target = byWords(item.getText().replaceFirst("^&?\\d+\\s+", ""));
                }
                if (target == null) {
                    target = byLabel(item.getText());
                }
                if (target != null) {
                    Image shown = apply(image, target, target.color());
                    Image inMenu = menuImage(target.icon(), target.color());
                    if (inMenu != null) {
                        shown = inMenu;
                    }
                    applied.put(item, shown);
                    if (shown == image) {
                        item.setImage(blank()); // the native item copies the image; SWT skips setting the same one
                    }
                    item.setImage(shown);
                }
            }
        } catch (RuntimeException e) {
            if (DEBUG) {
                e.printStackTrace();
            }
        }
    }

    private void scanAll(Control control) {
        if (control instanceof ToolBar || control instanceof CTabFolder) {
            scan(control);
        }
        if (control instanceof Composite composite) {
            for (Control child : composite.getChildren()) {
                scanAll(child);
            }
        }
    }

    /** Images changed in place so far; other widgets showing the same image need a repaint. */
    private int transplants;
    private final Set<Shell> repaint = new HashSet<>();

    private void scan(Control control) {
        int before = transplants;
        try {
            registries(); // a dialog page may just have started its plug-in (e.g. Task Search)
            scanControl(control);
        } finally {
            if (transplants != before && !control.isDisposed()) {
                // e.g. the help text of Run Configurations shows the toolbar's images as labels
                Shell shell = control.getShell();
                if (repaint.add(shell)) {
                    display.asyncExec(() -> {
                        repaint.remove(shell);
                        if (!shell.isDisposed()) {
                            org.eclipse.swt.graphics.Point size = shell.getSize();
                            shell.redraw(0, 0, size.x, size.y, true);
                        }
                    });
                }
            }
        }
    }

    private void scanControl(Control control) {
        try {
            if (control instanceof ToolBar bar) {
                for (ToolItem item : bar.getItems()) {
                    scan(item);
                }
            } else if (control instanceof CTabFolder folder) {
                for (CTabItem item : folder.getItems()) {
                    scan(item);
                }
            } else if (control instanceof Table table) {
                int top = table.getTopIndex();
                int end = Math.min(table.getItemCount(), top + 200);
                for (int i = top; i < end; i++) {
                    scanRow(table.getItem(i));
                }
            } else if (smallImage(control) != null) {
                scanImage(control);
            } else if (control instanceof Tree tree) {
                int[] budget = { 400 };
                for (TreeItem item : tree.getItems()) {
                    scanTree(item, budget);
                }
            }
        } catch (RuntimeException e) {
            if (DEBUG) {
                e.printStackTrace();
            }
        }
    }

    /**
     * The image of a button or label at icon size (up to 20 points), or null. Larger images
     * (the warning or question symbol of a message, wizard banners) are never touched.
     */
    private static Image smallImage(Object widget) {
        Image image = widget instanceof org.eclipse.swt.widgets.Button b ? b.getImage()
                : widget instanceof org.eclipse.swt.widgets.Label l ? l.getImage()
                : widget instanceof org.eclipse.swt.custom.CLabel l ? l.getImage()
                : isImageLink(widget) && call(widget, "getImage") instanceof Image i ? i : null;
        if (image == null || image.isDisposed()) {
            return null;
        }
        org.eclipse.swt.graphics.Rectangle r = image.getBounds();
        return r.width <= 20 && r.height <= 20 ? image : null;
    }

    /**
     * A button or label with a small image and no id: by its tooltip, its own text, or (for an
     * image label) the short text right next to it, e.g. "Clone a Git repository".
     */
    private void scanImage(Control control) {
        Image image = smallImage(control);
        if (image == null || own.containsKey(image) || applied.get(control) == image) {
            return;
        }
        Target target = byLabel(control.getToolTipText());
        if (target == null && control instanceof org.eclipse.swt.widgets.Button b) {
            target = byLabel(b.getText());
        } else if (target == null && control instanceof org.eclipse.swt.custom.CLabel l) {
            target = byLabel(l.getText());
        } else if (target == null && isImageLink(control)) {
            target = call(control, "getText") instanceof String text ? byLabel(text) : null;
        } else if (target == null) {
            String beside = besideText(control);
            if (beside.length() <= 48) { // a caption, not a message
                target = byLabel(beside);
            }
        }
        if (target == null && !pixelKeys.isEmpty()) {
            target = map.get("pixels:" + pixelKey(image));
        }
        if (target == null) {
            // No second look at this image, but only after a few paints: some views draw their
            // image after setting it (SQL Monitor), so its pixels are not final at first.
            if (misses.merge(control, 1, Integer::sum) >= 4) {
                applied.put(control, image);
            } else if (!pixelKeys.isEmpty()) {
                display.timerExec(700, () -> {
                    if (!control.isDisposed()) {
                        scanImage(control);
                    }
                });
            }
            return;
        }
        applied.put(control, image);
        Image shown = apply(image, target, target.color());
        applied.put(control, shown);
        if (control instanceof org.eclipse.swt.widgets.Button b) {
            if (shown == image) {
                b.setImage(blank()); // the native button copies the image; SWT skips setting the same one
            }
            b.setImage(shown);
        } else if (control instanceof org.eclipse.swt.widgets.Label l) {
            if (shown == image) {
                l.setImage(blank());
            }
            l.setImage(shown);
        } else if (control instanceof org.eclipse.swt.custom.CLabel l) {
            l.setImage(shown);
            l.redraw();
        } else if (isImageLink(control)) {
            try {
                control.getClass().getMethod("setImage", Image.class).invoke(control, shown);
                control.redraw();
            } catch (ReflectiveOperationException | RuntimeException e) {
                // keeps its image
            }
        }
    }

    /** An Eclipse Forms link with an image (Help view: Contents, Search, Index ...). */
    private static boolean isImageLink(Object widget) {
        return widget != null && widget.getClass().getSimpleName().equals("ImageHyperlink");
    }

    private void scan(ToolItem item) {
        Image image = item.getImage();
        if (image == null || own.containsKey(image) || applied.get(item) == image
                && (item.getDisabledImage() == null || appliedDisabled.get(item) == item.getDisabledImage())) {
            return;
        }
        Target target = find(item.getData(), item.getToolTipText());
        if (target == null && isModel(item.getData())) {
            Object label = call(item.getData(), "getLocalizedLabel");
            target = byWords(label instanceof String l ? l : item.getToolTipText());
        }
        if (target == null) {
            target = byLabel(item.getToolTipText());
        }
        if (target == null) {
            target = byLabel(item.getText());
        }
        if (target == null) {
            return;
        }
        HUES.put(item, target.color() == null ? "fg" : target.color());
        // The native button copies the image when it is set, so set it again after changing it.
        Image shown = apply(image, target, target.color());
        applied.put(item, shown);
        Image disabled = item.getDisabledImage();
        Image dim = disabled == null || own.containsKey(disabled) ? image(target.icon(), DISABLED)
                : apply(disabled, target, DISABLED);
        appliedDisabled.put(item, dim);
        if (dim == disabled) {
            item.setDisabledImage(blank()); // the native button copies the image; SWT skips setting the same one
        }
        item.setDisabledImage(dim);
        if (item.getHotImage() != null) {
            item.setHotImage(null);
        }
        if (shown == image) {
            item.setImage(blank());
        }
        item.setImage(shown);
    }

    private void scanTree(TreeItem item, int[] budget) {
        if (--budget[0] < 0) {
            return;
        }
        scanRow(item);
        if (item.getExpanded()) {
            for (TreeItem child : item.getItems()) {
                scanTree(child, budget);
            }
        }
    }

    /**
     * Rows of the dialogs that list perspectives, views and wizards (Open Perspective,
     * Show View, New, Quick Access). Other trees (Package Explorer & co.) are left alone:
     * only rows whose element is such a descriptor are touched.
     */
    private void scanRow(org.eclipse.swt.widgets.Item item) {
        Image image = item.getImage();
        if (image == null || own.containsKey(image) || applied.get(item) == image) {
            return;
        }
        Object data = item.getData();
        if (data == null) {
            return;
        }
        String type = data.getClass().getSimpleName();
        String dim = null;
        if (type.equals("QuickAccessEntry")) {
            data = field(data, "element");
            if (data == null) {
                return;
            }
        } else if (type.equals("DisplayItem")) {
            // Customize Perspective: only the groups (action sets) at the top; their entries
            // are commands with their own icons. Entries that are off are shown gray.
            if (!(item instanceof TreeItem t) || t.getParentItem() != null) {
                return;
            }
            if (!done.containsKey(image) && isGray(image)) { // Eclipse shows the icon of a group that is off in gray
                dim = DISABLED;
            }
        } else if (map.containsKey("type:" + type)) {
            // rows of other dialog lists named in the map by their element type
        } else if (!(type.contains("Descriptor") || type.contains("WizardElement") || type.contains("Perspective")
                || type.startsWith("LaunchConfiguration") || type.endsWith("IUElement")
                || type.equals("RollbackProfileElement"))
                || type.contains("Collection") || type.contains("Category")) {
            return;
        }
        Target target = find(data, null);
        if (target == null && !type.equals("QuickAccessEntry")) {
            target = byWords(item.getText());
        }
        if (target == null) {
            return;
        }
        Image shown = apply(image, target, dim != null ? dim : target.color());
        applied.put(item, shown);
        if (shown == image) {
            if (item instanceof TreeItem t) {
                t.setImage(blank());
            } else if (item instanceof TableItem t) {
                t.setImage(blank());
            }
        }
        if (item instanceof TreeItem t) {
            t.setImage(shown);
        } else if (item instanceof TableItem t) {
            t.setImage(shown);
        }
    }

    /** true if no visible pixel of the image has a color (the gray "disabled" variant). */
    private static boolean isGray(Image image) {
        org.eclipse.swt.graphics.ImageData data = image.getImageData();
        int seen = 0;
        for (int y = 0; y < data.height; y++) {
            for (int x = 0; x < data.width; x++) {
                if (data.getAlpha(x, y) < 128 && (data.alphaData != null || data.alpha >= 0)) {
                    continue;
                }
                org.eclipse.swt.graphics.RGB c = data.palette.getRGB(data.getPixel(x, y));
                if (Math.abs(c.red - c.green) > 16 || Math.abs(c.green - c.blue) > 16 || Math.abs(c.red - c.blue) > 16) {
                    return false;
                }
                seen++;
            }
        }
        return seen > 0;
    }

    private static Object field(Object o, String name) {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                java.lang.reflect.Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException e) {
                // superclass
            } catch (ReflectiveOperationException | RuntimeException e) {
                return null;
            }
        }
        return null;
    }

    /** The first "word:" entry found in a name, e.g. "ABAP Unit" -> beaker. */
    private Target byWords(String label) {
        if (label == null || label.isEmpty()) {
            return null;
        }
        int tab = label.indexOf('\t');
        String text = normalize(tab >= 0 ? label.substring(0, tab) : label);
        for (Map.Entry<java.util.regex.Pattern, Target> e : words) {
            if (e.getKey().matcher(text).find()) {
                return e.getValue();
            }
        }
        return null;
    }

    private static boolean isModel(Object data) {
        return data != null && data.getClass().getName().startsWith("org.eclipse.e4.ui.model");
    }

    private void scan(CTabItem item) {
        Image image = item.getImage();
        if (image == null || own.containsKey(image) || applied.get(item) == image) {
            return; // done already: the redraw below would otherwise scan it again, endlessly
        }
        Object model = item.getData("modelElement");
        if (model == null) {
            Target session = terminalTab(item.getData());
            if (session != null) {
                Image shown = apply(image, session, session.color());
                applied.put(item, shown);
                if (shown == image) {
                    item.getParent().redraw();
                } else {
                    item.setImage(shown);
                }
            }
            Target tab = session == null && item.getParent().getShell().getParent() != null
                    ? map.get("tab:" + normalize(item.getText())) : null;
            if (tab != null) {
                // Tabs of a dialog without an id of their own (Search: ABAP Object Search, Java
                // Build Path: Source, Projects ...). Our own copy: such tabs often show an image
                // that trees share (a source folder, a project), and those stay as they are.
                Image shown = image(tab.icon(), tab.color());
                if (shown != null) {
                    applied.put(item, shown);
                    item.setImage(shown);
                }
            }
            return; // editors keep their file type icon (see FolderIcons)
        }
        String id = elementId(model);
        if (id != null && id.equals("org.eclipse.e4.ui.compatibility.editor")) {
            return;
        }
        Target target = find(model, null);
        if (target == null) {
            target = byWords(item.getText());
        }
        if (target != null) {
            Image shown = apply(image, target, target.color());
            applied.put(item, shown);
            if (shown == image) {
                item.getParent().redraw(); // tabs are drawn from the image object, which now has our content
            } else {
                item.setImage(shown);
            }
        }
    }

    /**
     * A session tab in the Terminal view: its data is the terminal control. The icon
     * follows the connection (local, SSH, Telnet ...), see "terminal-tab:" in the map.
     */
    private Target terminalTab(Object data) {
        if (data == null || !data.getClass().getSimpleName().endsWith("TerminalControl")) {
            return null;
        }
        Object connector = call(data, "getTerminalConnector");
        Object id = connector == null ? null : call(connector, "getId");
        Target t = id == null ? null : map.get("terminal-tab:" + id);
        if (DEBUG) {
            System.out.println("ModernIcons terminal tab " + id);
        }
        return t != null ? t : map.get("terminal-tab");
    }

    /**
     * The image an item should show: the Eclipse image itself once it has our content,
     * otherwise one of our images (or, if loading failed, the unchanged image).
     */
    private Image apply(Image image, Target target, String color) {
        String key = target.icon() + " " + color;
        String before = done.get(image);
        if (before != null) {
            if (before.equals(key)) {
                return image;
            }
            // Eclipse uses one image for several functions (e.g. a generic view icon):
            // the first one changed the image itself, the others get their own copy.
            Image ours = image(target.icon(), color);
            return ours != null ? ours : image;
        }
        if (transplant && !image.isDisposed()) {
            // a small mark (e.g. next to an input field) stays as small as it was
            org.eclipse.swt.graphics.Rectangle b = image.getBounds();
            int side = Math.max(b.width, b.height);
            Image donor = create(target.icon(), color, side < SIZE && side >= 6 ? side : SIZE);
            if (donor != null) {
                FolderIcons.Transplant.into(image, donor);
                done.put(image, key);
                transplants++;
                return image;
            }
        }
        Image ours = image(target.icon(), color);
        return ours != null ? ours : image;
    }

    // ------------------------------------------------------------ Keys

    /** The map entry for an item: by its ids first, then by its tooltip. */
    private Target find(Object data, String tooltip) {
        if (data != null) {
            for (String key : keys(data)) {
                Target t = map.get(key);
                if (t == null && key.indexOf(':') > 0) {
                    t = map.get(key.substring(0, key.indexOf(':'))); // view with secondary id
                }
                if (t != null) {
                    return t;
                }
            }
        }
        if (tooltip != null) {
            String tip = normalize(tooltip);
            Target t = map.get("tip:" + tip);
            if (t == null && tip.endsWith(")") && tip.lastIndexOf(" (") > 0) {
                t = map.get("tip:" + tip.substring(0, tip.lastIndexOf(" (")).trim());
            }
            return t;
        }
        return null;
    }

    static List<String> keys(Object data) {
        List<String> keys = new ArrayList<>();
        add(keys, call(data, "getId"));
        Object id = elementId(data);
        add(keys, id);
        // E4 placeholder of a view: the view itself has the id.
        Object ref = call(data, "getRef");
        if (ref != null) {
            add(keys, elementId(ref));
        }
        // Handled tool/menu items: their command.
        Object model = call(data, "getModel");
        if (model != null) {
            add(keys, elementId(model));
            Object command = call(model, "getCommand");
            if (command != null) {
                add(keys, elementId(command));
            }
        }
        Object command = call(data, "getCommand");
        if (command != null) {
            add(keys, elementId(command));
            add(keys, call(command, "getId"));
            Object inner = call(command, "getCommand"); // ParameterizedCommand -> Command
            if (inner != null) {
                add(keys, call(inner, "getId"));
            }
        }
        // JFace actions: definition id, then id.
        Object action = call(data, "getAction");
        if (action != null) {
            add(keys, call(action, "getActionDefinitionId"));
            add(keys, call(action, "getId"));
            launchKeys(keys, action);
            // Actions without any id (view menus, the Search drop-down): by their class and
            // label, e.g. "action:DebugViewModeAction/tree", "action:SearchPageAction/java search".
            String kind = "action:" + action.getClass().getSimpleName();
            if (call(action, "getText") instanceof String text) {
                int tab = text.indexOf('\t');
                add(keys, kind + "/" + normalize(tab >= 0 ? text.substring(0, tab) : text).replaceFirst("^\\d+\\s+", ""));
            }
            add(keys, kind);
        }
        // Launch configuration types (Run Configurations) and launch configurations: by type id.
        add(keys, call(data, "getIdentifier"));
        Object type = call(data, "getType");
        if (type != null && data.getClass().getSimpleName().startsWith("LaunchConfiguration")) {
            add(keys, call(type, "getIdentifier"));
        }
        // Elements that have no id at all (e.g. installed features): by their kind.
        keys.add("type:" + data.getClass().getSimpleName());
        return keys;
    }

    /**
     * Entries of Run As / Debug As (a launch shortcut) and of the launch history (a launch
     * configuration): the launch configuration type they start, e.g. JUnit or ABAP Unit.
     */
    private static void launchKeys(List<String> keys, Object action) {
        Object shortcut = field(action, "fShortcut");
        if (shortcut != null) {
            add(keys, call(shortcut, "getId"));
            if (call(shortcut, "getAssociatedConfigurationTypes") instanceof java.util.Collection<?> types) {
                for (Object t : types) {
                    add(keys, t);
                }
            }
        }
        Object configuration = field(action, "fConfiguration");
        if (configuration != null) {
            Object type = call(configuration, "getType");
            if (type != null) {
                add(keys, call(type, "getIdentifier"));
            }
        }
    }

    /** A Run As / Debug As entry or a launch history entry. */
    private static boolean isLaunch(Object data) {
        Object action = data == null ? null : call(data, "getAction");
        return action != null && action.getClass().getSimpleName().matches(".*Launch.*Action.*");
    }

    private static void add(List<String> keys, Object value) {
        if (value instanceof String s && !s.isEmpty() && !keys.contains(s)) {
            keys.add(s);
        }
    }

    private static String elementId(Object o) {
        Object v = call(o, "getElementId");
        return v instanceof String s ? s : null;
    }

    private static Object call(Object o, String method) {
        try {
            return o.getClass().getMethod(method).invoke(o);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    private Map<String, String> viewsByLabel;

    /**
     * Menu entries without an id of their own (Show View, Show In, New): the view with
     * that name, else a "menu:" entry of the map.
     */
    private Target byMenuText(String text) {
        if (text == null) {
            return null;
        }
        int tab = text.indexOf('\t');
        String label = normalize(tab >= 0 ? text.substring(0, tab) : text);
        if (viewsByLabel == null) {
            viewsByLabel = new HashMap<>();
            try {
                for (org.eclipse.ui.views.IViewDescriptor view : org.eclipse.ui.PlatformUI.getWorkbench()
                        .getViewRegistry().getViews()) {
                    viewsByLabel.putIfAbsent(normalize(view.getLabel()), view.getId());
                }
            } catch (RuntimeException | LinkageError e) {
                // no workbench: only the map entries
            }
        }
        String view = viewsByLabel.get(label);
        Target t = view == null ? null : map.get(view);
        return t != null ? t : map.get("menu:" + label);
    }

    /**
     * The last resort for a button or menu entry without any known id: the first label: line
     * of the map (in file order) whose words appear in its label or tooltip, e.g.
     * "Refresh Tasks for All Projects" -> label:refresh. Keyboard shortcuts and a leading
     * number ("1 ...") are ignored.
     */
    private Target byLabel(String text) {
        if (text == null || text.isBlank() || labels.isEmpty()) {
            return null;
        }
        int tab = text.indexOf('\t');
        String t = normalize(tab >= 0 ? text.substring(0, tab) : text).replaceFirst("^\\d+ ", "")
                .replaceAll("\\s*\\([^)]*\\)$", "");
        for (Map.Entry<java.util.regex.Pattern, Target> e : labels) {
            if (e.getKey().matcher(t).find()) {
                return e.getValue();
            }
        }
        return null;
    }

    /** "&Collapse All...  (⇧⌘X)" -> "collapse all (⇧⌘x)" */
    static String normalize(String text) {
        return text.replace("&", "").replace("...", "").replace("\u2026", "").replaceAll("\\s+", " ").trim()
                .toLowerCase(Locale.ROOT);
    }

    // ------------------------------------------------------------ Images

    private Image blank;

    /** Transparent 16x16 image, set for a moment so SWT hands the changed image to macOS again. */
    private Image blank() {
        if (blank == null || blank.isDisposed()) {
            org.eclipse.swt.graphics.ImageData data = new org.eclipse.swt.graphics.ImageData(SIZE, SIZE, 24,
                    new org.eclipse.swt.graphics.PaletteData(0xFF0000, 0xFF00, 0xFF));
            data.alphaData = new byte[SIZE * SIZE];
            blank = new Image(display, data);
            own.put(blank, Boolean.TRUE);
        }
        return blank;
    }

    /** Our shared image for an icon in a color (owned by us, never replaced). */
    private Image image(String icon, String color) {
        String key = icon + " " + color;
        Image image = images.get(key);
        if (image == null || image.isDisposed()) {
            image = create(icon, color);
            if (image == null) {
                return null;
            }
            images.put(key, image);
            own.put(image, Boolean.TRUE);
            ownKey.put(image, key);
        }
        return image;
    }

    /** Icon and color of the images from image(...), for menus that need the other palette. */
    private final Map<Image, String> ownKey = new WeakHashMap<>();

    /**
     * An icon for a menu entry, in the colors of the menu. macOS draws menus in the system
     * appearance, whatever the Eclipse theme: with the Light theme on a dark Mac the menus are
     * dark, and icons in the theme's colors (dark gray) would only show on hover. Null when the
     * menu has the theme's appearance anyway.
     */
    private Image menuImage(String icon, String color) {
        boolean darkMenus = systemDark();
        if (darkMenus == Theme.dark()) {
            return null;
        }
        String key = "menu " + darkMenus + " " + icon + " " + color;
        Image image = images.get(key);
        if (image == null || image.isDisposed()) {
            File svg = recolored(icon, color, SIZE, darkMenus ? DARK_COLORS : LIGHT_COLORS);
            if (svg == null) {
                return null;
            }
            try {
                image = ImageDescriptor.createFromURL(svg.toURI().toURL()).createImage(false, display);
            } catch (IOException | RuntimeException e) {
                return null;
            }
            images.put(key, image);
            own.put(image, Boolean.TRUE);
        }
        return image;
    }

    private static java.lang.reflect.Method systemDark;

    /** Whether macOS is in dark mode (SWT's own check; false elsewhere or if it is missing). */
    private static boolean systemDark() {
        try {
            if (systemDark == null) {
                systemDark = Class.forName("org.eclipse.swt.internal.cocoa.OS").getMethod("isSystemDarkAppearance");
            }
            return (Boolean) systemDark.invoke(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return Theme.dark();
        }
    }

    private Image create(String icon, String color) {
        return create(icon, color, SIZE);
    }

    private Image create(String icon, String color, int size) {
        File svg = recolored(icon, color, size);
        if (svg == null) {
            return null;
        }
        try {
            return ImageDescriptor.createFromURL(svg.toURI().toURL()).createImage(false, display);
        } catch (IOException | RuntimeException e) {
            if (DEBUG) {
                e.printStackTrace();
            }
            return null;
        }
    }

    /** The Codicon with our color and a size of 16 (or smaller), written once to the state folder. */
    private File recolored(String icon, String color, int size) {
        return recolored(icon, color, size, COLORS);
    }

    private File recolored(String icon, String color, int size, Map<String, String> palette) {
        String hex = palette.getOrDefault(color, palette.get("fg"));
        boolean faded = DISABLED.equals(color);
        File file = new File(cache, icon + "-" + hex.substring(1).toLowerCase(Locale.ROOT)
                + (faded ? "-a" + DISABLED_OPACITY.substring(2) : "") + (size != SIZE ? "-s" + size : "") + ".svg");
        if (file.isFile()) {
            return file;
        }
        URL url = bundle.getEntry("icons/codicons/" + icon + ".svg");
        if (url == null) {
            return null;
        }
        try (InputStream in = url.openStream()) {
            String svg = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            svg = svg.replace("currentColor", hex);
            // Some Codicons are drawn on 24x24; Eclipse expects 16x16 at 100 %.
            int end = svg.indexOf('>');
            if (end > 0) {
                String head = svg.substring(0, end)
                        .replaceFirst("\\swidth=\"[^\"]*\"", " width=\"" + size + "\"")
                        .replaceFirst("\\sheight=\"[^\"]*\"", " height=\"" + size + "\"");
                svg = head + svg.substring(end);
                if (faded) {
                    int close = svg.lastIndexOf("</svg>");
                    if (close > end) {
                        svg = svg.substring(0, end + 1) + "<g opacity=\"" + DISABLED_OPACITY + "\">"
                                + svg.substring(end + 1, close) + "</g>" + svg.substring(close);
                    }
                }
            }
            cache.mkdirs();
            File tmp = new File(cache, file.getName() + ".tmp");
            Files.writeString(tmp.toPath(), svg, StandardCharsets.UTF_8);
            if (!tmp.renameTo(file)) {
                Files.deleteIfExists(tmp.toPath());
            }
            return file.isFile() ? file : null;
        } catch (IOException | RuntimeException e) {
            if (DEBUG) {
                e.printStackTrace();
            }
            return null;
        }
    }
}
