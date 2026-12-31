package org.nmox.studio.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import javax.swing.Action;
import javax.swing.SwingUtilities;
import org.openide.awt.Actions;
import org.openide.windows.CloneableTopComponent;
import org.openide.windows.Mode;
import org.openide.windows.TopComponent;
import org.openide.windows.WindowManager;

/**
 * How the docs forge arranges the main window for a picture (3.24.16), with
 * a user's own gestures: the window's size, the divider beside the dock
 * dragged with the mouse, a window maximised, a tab dropped on a side of
 * the editor area. A picture is one real window of the product, so nothing
 * here can show an arrangement a user could not make.
 *
 * <p>Forge-only: reached from {@code DocsShots} under {@code -Dnmox.shots.dir}.
 */
final class DocsWindow {

    private static final Logger LOG = Logger.getLogger(DocsWindow.class.getName());

    /** The size every main-window picture has had since 2.141.0. */
    static final Dimension USUAL = new Dimension(1600, 1000);

    /** The window the rack fills alone: its shelf, its width, and eleven units of devices. */
    static final Dimension THE_RACK_ALONE = new Dimension(1280, 930);

    /** The dock this wide leaves the rack its shelf and its whole width in a window of the usual size. */
    static final int DOCK_BESIDE_THE_RACK = 340;

    private static final String DOCK = "ProjectExplorerTopComponent";

    private int dockWas;
    private boolean maximised;
    private final List<TopComponent> dropped = new ArrayList<>();
    private final List<TopComponent> closed = new ArrayList<>();
    private boolean noNavigator;

    /** Undoes what an earlier picture arranged. */
    void asAtFirst() {
        if (maximised) {
            maximised = false;
            pressMaximise();
        }
        size(USUAL);
        Mode editor = WindowManager.getDefault().findMode("editor");
        for (TopComponent window : dropped) {
            if (editor != null) {
                editor.dockInto(window);
                window.open();
            }
        }
        dropped.clear();
        noNavigator = false;
        closed.forEach(TopComponent::open);
        closed.clear();
        if (dockWas > 0) {
            dragDock(dockWas);
            dockWas = 0;
        }
    }

    static void size(Dimension size) {
        java.awt.Frame main = WindowManager.getDefault().getMainWindow();
        if (!size.equals(main.getSize())) {
            main.setSize(size);
            main.validate();
        }
    }

    /** Maximises the window that has the focus, as a double click on its tab does. */
    void maximise() {
        maximised = pressMaximise();
    }

    /** Closes an open window for one picture, as its close button does; {@link #asAtFirst} opens it again. */
    void without(String id) {
        TopComponent window = WindowManager.getDefault().findTopComponent(id);
        if (window != null && window.isOpened() && window.close()) {
            closed.add(window);
        }
    }

    /** Closes every file that is open in the editor area. */
    static void withoutFiles() {
        for (TopComponent open : TopComponent.getRegistry().getOpened().toArray(TopComponent[]::new)) {
            if (open instanceof CloneableTopComponent) {
                open.close();
            }
        }
    }

    /**
     * A window as wide as its content needs, beside a narrow dock that shows
     * the project. The Navigator is closed: it has nothing to say about a
     * rack or a canvas.
     */
    void besideTheDock() {
        noNavigator = true;
        without("navigatorTC");
        without("favorites");
        dock(DOCK_BESIDE_THE_RACK);
    }

    /**
     * Closes the Navigator again: the platform opens it when a project has
     * opened, which is after the picture was arranged. The window that is
     * photographed gets the focus back.
     */
    void asArranged() {
        TopComponent navigator = noNavigator ? WindowManager.getDefault().findTopComponent("navigatorTC") : null;
        if (navigator != null && navigator.isOpened()) {
            navigator.close();
            Mode editor = WindowManager.getDefault().findMode("editor");
            TopComponent shown = editor == null ? null : editor.getSelectedTopComponent();
            if (shown != null) {
                shown.requestActive();
            }
        }
    }

    /**
     * Two files that were just opened beside each other, and a window under
     * both. A moment later, because a file's window opens after the call that
     * asked for it, and the platform's Favorites with it.
     */
    void sideBySide(String first, String second, String under) {
        TopComponent below = WindowManager.getDefault().findTopComponent(under);
        javax.swing.Timer opened = new javax.swing.Timer(3_000, e -> {
            without("favorites");
            dock(DOCK_BESIDE_THE_RACK);
            dropOnEditor(below, "bottom");
            dropOnEditor(file(second), "right");
            TopComponent left = file(first);
            if (left != null) {
                left.requestActive();
            }
        });
        opened.setRepeats(false);
        opened.start();
    }

    private static TopComponent file(String name) {
        for (TopComponent open : TopComponent.getRegistry().getOpened()) {
            if (open instanceof CloneableTopComponent && name.equals(open.getName())) {
                return open;
            }
        }
        return null;
    }

    /** Drags the divider beside the dock until the dock is {@code width} wide. */
    void dock(int width) {
        // the Workbench is the narrowest of the dock's windows; the divider stops at what the front one needs
        TopComponent front = WindowManager.getDefault().findTopComponent(DOCK);
        if (front != null) {
            front.requestVisible();
        }
        int was = dragDock(width);
        if (dockWas == 0) {
            dockWas = was;
        }
    }

    private static int dragDock(int width) {
        TopComponent dock = WindowManager.getDefault().findTopComponent(DOCK);
        Container split = dock == null ? null : rowAround(dock);
        Component mine = split == null ? null : childHolding(split, dock);
        Component other = mine == null ? null : neighbour(split, mine);
        if (other == null) {
            LOG.warning("no divider beside the dock: the picture keeps the dock's width");
            return 0;
        }
        int was = mine.getWidth();
        Point from = divider(mine.getBounds(), other.getBounds());
        Point to = new Point(from.x + (mine.getX() < other.getX() ? width - was : was - width), from.y);
        mouse(split, MouseEvent.MOUSE_PRESSED, from);
        mouse(split, MouseEvent.MOUSE_DRAGGED, to);
        mouse(split, MouseEvent.MOUSE_RELEASED, to);
        split.validate();
        return was;
    }

    /** The middle of the gap between two neighbours in a row. */
    static Point divider(Rectangle a, Rectangle b) {
        Rectangle left = a.x < b.x ? a : b;
        Rectangle right = left == a ? b : a;
        return new Point((left.x + left.width + right.x) / 2, left.y + left.height / 2);
    }

    /** The platform's split that has the dock's column beside something else. */
    private static Container rowAround(Component inside) {
        for (Container c = inside.getParent(); c != null; c = c.getParent()) {
            if ("MultiSplitPane".equals(c.getClass().getSimpleName())
                    && neighbour(c, childHolding(c, inside)) != null) {
                return c;
            }
        }
        return null;
    }

    private static Component childHolding(Container c, Component inside) {
        for (Component child : c.getComponents()) {
            if (child == inside || child instanceof Container cc && SwingUtilities.isDescendingFrom(inside, cc)) {
                return child;
            }
        }
        return null;
    }

    private static Component neighbour(Container c, Component of) {
        for (Component child : c.getComponents()) {
            if (child != of && child.isVisible() && child.getWidth() > 0 && child.getY() == of.getY()) {
                return child;
            }
        }
        return null;
    }

    private static void mouse(Component on, int id, Point at) {
        on.dispatchEvent(new MouseEvent(on, id, System.currentTimeMillis(),
                InputEvent.BUTTON1_DOWN_MASK, at.x, at.y, 1, false, MouseEvent.BUTTON1));
    }

    private static boolean pressMaximise() {
        Action action = Actions.forID("Window", "org.netbeans.core.windows.actions.MaximizeWindowAction");
        if (action == null) {
            LOG.warning("the platform has no Maximize action");
            return false;
        }
        action.actionPerformed(new ActionEvent(WindowManager.getDefault().getMainWindow(),
                ActionEvent.ACTION_PERFORMED, "docs-shot"));
        return true;
    }

    /**
     * Drops an open window on a side of the editor area, as dragging its tab
     * there does. The platform has the gesture and no public call for it, so
     * this hands the window system what its own drop handler hands it.
     */
    void dropOnEditor(TopComponent window, String side) {
        if (window == null) {
            LOG.warning("a window for the editor's " + side + " is not open");
            return;
        }
        try {
            WindowManager windows = WindowManager.getDefault();
            java.lang.reflect.Field field = windows.getClass().getDeclaredField("central");
            field.setAccessible(true);
            Object central = field.get(windows);
            ClassLoader platform = windows.getClass().getClassLoader();
            Class<?> dragged = platform.loadClass("org.netbeans.core.windows.view.dnd.TopComponentDraggable");
            Class<?> mode = platform.loadClass("org.netbeans.core.windows.ModeImpl");
            java.lang.reflect.Method drop =
                    central.getClass().getDeclaredMethod("userDroppedTopComponents", mode, dragged, String.class);
            drop.setAccessible(true);
            java.lang.reflect.Constructor<?> hand = dragged.getDeclaredConstructor(TopComponent.class);
            hand.setAccessible(true);
            drop.invoke(central, windows.findMode("editor"), hand.newInstance(window), side);
            dropped.add(window);
        } catch (ReflectiveOperationException | RuntimeException moved) {
            LOG.warning("the window was not dropped on the editor's " + side + ": " + moved);
        }
    }

    /**
     * The toolbar's search field shows its hint only while the cursor is
     * elsewhere, and it is the first field of the window: a run that
     * paints one scene alone leaves the cursor there.
     */
    static void leaveTheSearchField() {
        java.awt.KeyboardFocusManager focus = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager();
        java.awt.Component owner = focus.getFocusOwner();
        if (owner instanceof javax.swing.text.JTextComponent
                && javax.swing.SwingUtilities.getAncestorOfClass(org.openide.windows.TopComponent.class, owner) == null) {
            focus.clearFocusOwner();
        }
    }
}
