package org.nmox.studio.rack.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.util.AbstractMap;
import java.util.Map;
import java.util.Set;
import org.eclipse.jgit.attributes.FilterCommand;
import org.eclipse.jgit.attributes.FilterCommandFactory;
import org.eclipse.jgit.attributes.FilterCommandRegistry;

/**
 * Stands in the place of JGit's table of its own filters, so that
 * {@link FilterGate} is asked before a filter program starts (ledger 187).
 *
 * <p>Right before JGit starts a filter it asks this table, on the thread that
 * will start it, whether the command is one of its own. What the former table
 * holds is answered as before. For any other command a yes of the person is
 * "not here", and JGit starts the program itself; without one the answer is
 * "here", and JGit is handed a filter that changes nothing.
 *
 * <p>JGit has no way in for that, and the field is private. That it is there,
 * that it is a map, and that JGit asks at each of its three places is held by
 * {@code GitFiltersPlatformTest}.
 */
final class FilterRegistry extends AbstractMap<String, FilterCommandFactory> {

    /** JGit's name for it. */
    static final String FIELD = "filterCommandRegistry";

    private final Map<String, FilterCommandFactory> former;

    private FilterRegistry(Map<String, FilterCommandFactory> former) {
        this.former = former;
    }

    /** Puts one in the place of the table that is there, unless it is one already. */
    @SuppressWarnings("unchecked")
    static void stand() throws ReflectiveOperationException {
        Field field = FilterCommandRegistry.class.getDeclaredField(FIELD);
        field.setAccessible(true);
        Map<String, FilterCommandFactory> now = (Map<String, FilterCommandFactory>) field.get(null);
        if (!(now instanceof FilterRegistry)) {
            field.set(null, new FilterRegistry(now));
        }
    }

    @Override
    public boolean containsKey(Object command) {
        return former.containsKey(command) || !(command instanceof String line && FilterGate.mayRun(line));
    }

    /** JGit asks for one only after it was told that the command is here. */
    @Override
    public FilterCommandFactory get(Object command) {
        FilterCommandFactory theirs = former.get(command);
        return theirs != null ? theirs : (repository, in, out) -> new Unchanged(in, out);
    }

    @Override
    public FilterCommandFactory put(String command, FilterCommandFactory factory) {
        return former.put(command, factory);
    }

    @Override
    public FilterCommandFactory remove(Object command) {
        return former.remove(command);
    }

    @Override
    public Set<String> keySet() {
        return former.keySet();
    }

    @Override
    public Set<Entry<String, FilterCommandFactory>> entrySet() {
        return former.entrySet();
    }

    /** Lets the content through as it is. */
    private static final class Unchanged extends FilterCommand {

        Unchanged(InputStream in, OutputStream out) {
            super(in, out);
        }

        @Override
        public int run() throws IOException {
            try (InputStream from = in; OutputStream to = out) {
                from.transferTo(to);
            }
            return -1; // JGit's word for the end
        }
    }
}
