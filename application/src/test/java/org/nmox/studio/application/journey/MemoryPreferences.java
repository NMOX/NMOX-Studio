package org.nmox.studio.application.journey;

import java.util.Map;
import java.util.TreeMap;
import java.util.prefs.AbstractPreferences;
import java.util.prefs.Preferences;
import java.util.prefs.PreferencesFactory;

/**
 * The preference store of an app under a journey: in memory, gone with it.
 *
 * <p>Workspace Trust keeps its answers in {@code java.util.prefs}, which on
 * a developer's machine is their real store whatever {@code user.home} says.
 * A journey answers the trust question, and that answer must neither stay
 * behind nor be there before it is given.
 */
public final class MemoryPreferences implements PreferencesFactory {

    /**
     * Made when first asked for, as the JDK's own stores are. The JDK makes
     * this factory while it initialises {@code Preferences}; a root made then
     * needs {@code AbstractPreferences}, and a second thread that came from
     * that end waits for {@code Preferences}: neither goes on, and the app
     * hung before its window (once, 2026-12-27).
     */
    private static final class Roots {
        static final Preferences USER = new Node(null, "", true);
        static final Preferences SYSTEM = new Node(null, "", false);
    }

    @Override
    public Preferences userRoot() {
        return Roots.USER;
    }

    @Override
    public Preferences systemRoot() {
        return Roots.SYSTEM;
    }

    private static final class Node extends AbstractPreferences {

        private final Map<String, String> values = new TreeMap<>();
        private final Map<String, Node> children = new TreeMap<>();
        private final boolean user;

        Node(AbstractPreferences parent, String name, boolean user) {
            super(parent, name);
            this.user = user;
        }

        @Override
        public boolean isUserNode() {
            return user;
        }

        @Override
        protected void putSpi(String key, String value) {
            values.put(key, value);
        }

        @Override
        protected String getSpi(String key) {
            return values.get(key);
        }

        @Override
        protected void removeSpi(String key) {
            values.remove(key);
        }

        @Override
        protected void removeNodeSpi() {
            values.clear();
        }

        @Override
        protected String[] keysSpi() {
            return values.keySet().toArray(String[]::new);
        }

        @Override
        protected String[] childrenNamesSpi() {
            return children.keySet().toArray(String[]::new);
        }

        @Override
        protected AbstractPreferences childSpi(String name) {
            return children.computeIfAbsent(name, n -> new Node(this, n, user));
        }

        @Override
        protected void syncSpi() {
            // nothing outside memory to agree with
        }

        @Override
        protected void flushSpi() {
            // nothing outside memory to write to
        }
    }
}
