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
    private static final Map<String, String> COLORS = Theme.dark()
            ? Map.ofEntries(
                    Map.entry("fg", "#CED0D6"), Map.entry("dim", "#8C9099"), Map.entry(DISABLED, "#CED0D6"),
                    Map.entry("green", "#5FB865"), Map.entry("red", "#E06C75"), Map.entry("blue", "#548AF7"),
                    Map.entry("amber", "#D9A343"), Map.entry("yellow", "#E5C07B"), Map.entry("purple", "#B07FE0"),
                    Map.entry("teal", "#4FB5A5"), Map.entry("orange", "#E08855"))
            : Map.ofEntries(
                    Map.entry("fg", "#4C5059"), Map.entry("dim", "#6C707E"), Map.entry(DISABLED, "#4C5059"),
                    Map.entry("green", "#208A3C"), Map.entry("red", "#DB3B4B"), Map.entry("blue", "#3574F0"),
                    Map.entry("amber", "#C27D04"), Map.entry("yellow", "#B88A00"), Map.entry("purple", "#834DF0"),
                    Map.entry("teal", "#0E8A7E"), Map.entry("orange", "#D9601A"));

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
                if (key.startsWith("word:") && !value[0].isEmpty()) {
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
                || event.widget instanceof Tree || event.widget instanceof Table)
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
            if (owner != null && owner.getState() != Bundle.ACTIVE) {
                continue; // later, without starting it ourselves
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
     * descriptor, getImage(descriptor) (e.g. CommonImages.FIND_CLEAR of Mylyn).
     */
    private static Object registryImage(Class<?> c, String key) throws ReflectiveOperationException {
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
                if (image == null || own.containsKey(image) || applied.get(item) == image) {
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
                if (target != null) {
                    Image shown = apply(image, target, target.color());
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
        if (type.equals("QuickAccessEntry")) {
            data = field(data, "element");
            if (data == null) {
                return;
            }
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
        Image shown = apply(image, target, target.color());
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
                // tabs of a dialog without an id of their own (Search: ABAP Object Search ...)
                Image shown = apply(image, tab, tab.color());
                applied.put(item, shown);
                if (shown == image) {
                    item.getParent().redraw();
                } else {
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
            Image donor = create(target.icon(), color);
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
        }
        return image;
    }

    private Image create(String icon, String color) {
        File svg = recolored(icon, color);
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

    /** The Codicon with our color and a size of 16, written once to the state folder. */
    private File recolored(String icon, String color) {
        String hex = COLORS.getOrDefault(color, COLORS.get("fg"));
        boolean faded = DISABLED.equals(color);
        File file = new File(cache, icon + "-" + hex.substring(1).toLowerCase(Locale.ROOT)
                + (faded ? "-a" + DISABLED_OPACITY.substring(2) : "") + ".svg");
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
                        .replaceFirst("\\swidth=\"[^\"]*\"", " width=\"" + SIZE + "\"")
                        .replaceFirst("\\sheight=\"[^\"]*\"", " height=\"" + SIZE + "\"");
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
