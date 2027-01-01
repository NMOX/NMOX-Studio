package org.nmox.studio.rack.service;

import java.lang.reflect.Field;
import java.util.AbstractMap;
import java.util.Map;
import java.util.Set;
import org.eclipse.jgit.attributes.FilterCommandFactory;
import org.eclipse.jgit.attributes.FilterCommandRegistry;

/**
 * Stands in the place of JGit's table of its own filters, so that
 * {@link FilterGate} is asked before a filter program starts (ledger 187).
 *
 * <p>Right before JGit starts a filter it asks this table, on the thread that
 * will start it, whether the command is one of its own. What the former table
 * holds is answered as before. For any other command a yes is "not here", and
 * JGit starts the program itself. Everything else is "here", and JGit asks
 * for the filter and hands over the repository it works in: that is the
 * first place where it is known for a submodule and for what the platform
 * does without a command of the git window ({@link FilterGate#filter}).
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
        return theirs != null ? theirs : (repository, in, out) -> FilterGate.filter((String) command, repository, in, out);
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
}
