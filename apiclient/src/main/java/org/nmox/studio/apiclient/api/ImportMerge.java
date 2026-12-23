package org.nmox.studio.apiclient.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

/**
 * Where an import's variables go — the one rule every importer shares.
 *
 * <p>Three things used to happen without a word. With no active
 * environment, every imported variable was dropped. With one, a name it
 * already held kept its old value, so a Postman collection whose
 * {@code base_url} said {@code https://api.example.com} was sent to the
 * starter workspace's {@code http://localhost:3000}. And nothing said
 * which of the two had happened.
 *
 * <p>The rule now, in order:
 * <ol>
 * <li>No active environment: one is made, named after what was imported,
 *     and selected.</li>
 * <li>The active environment disagrees with the import about ANY name: the
 *     import's variables go, whole, into an environment of their own named
 *     after what was imported, and it is selected. The imported requests
 *     then resolve exactly as they did where they came from, and the
 *     environment the user already had is not touched. (Merging the rest
 *     and keeping the old value for the disputed name would send the
 *     imported requests somewhere their author never meant.)</li>
 * <li>Otherwise they join the active environment.</li>
 * </ol>
 * A value is never overwritten in any branch. If the import's own
 * environment already exists from an earlier import and holds different
 * values, those stay too — and the names are reported, because then the
 * imported value really was not used.
 *
 * <p>Pure model work: EDT-confined like the model, no IO.
 */
@org.openide.util.NbBundle.Messages({
    "ImportMerge_createdEnvironment=No environment was active, so the imported variables went into a new one, \"{0}\", now selected.",
    "ImportMerge_ownEnvironment=\"{0}\" already gives a different value to: {1}. So the imported variables went into their own environment, \"{2}\", now selected; \"{0}\" was not changed.",
    "ImportMerge_keptExisting=Environment \"{0}\" kept the values it already had for: {1}. The imported values for those names were NOT used."
})
public final class ImportMerge {

    private ImportMerge() {
    }

    /**
     * @param target the environment the variables went into; null when
     *        there were none to place
     * @param added how many names were new to it
     * @param created the target did not exist before this import
     * @param environmentsChanged an environment was created or the active
     *        one changed — the selector must be rebuilt
     * @param notes what the user must be told, possibly none
     */
    public record Outcome(Environment target, int added, boolean created,
            boolean environmentsChanged, List<String> notes) {
    }

    /** A collection import's variables: see the class comment for the rule. */
    public static Outcome variables(Workspace w, String sourceName, Map<String, String> incoming) {
        List<String> notes = new ArrayList<>();
        if (incoming == null || incoming.isEmpty()) {
            return new Outcome(null, 0, false, false, notes);
        }
        String ownName = ownName(sourceName);
        Environment active = w.active();
        Environment target = active;
        int before = w.environments.size();
        boolean changed = false;
        if (active == null) {
            target = named(w, ownName);
            notes.add(Bundle.ImportMerge_createdEnvironment(target.name));
            changed = true;
        } else {
            List<String> disputed = disputed(active, incoming);
            if (!disputed.isEmpty() && !active.name.equals(ownName)) {
                target = named(w, ownName);
                notes.add(Bundle.ImportMerge_ownEnvironment(active.name,
                        String.join(", ", disputed), target.name));
                changed = true;
            }
        }
        if (changed) {
            w.activeEnvironment = target.name;
        }
        return place(target, incoming, w.environments.size() > before, changed, notes);
    }

    /**
     * An imported ENVIRONMENT: it keeps its own name (a second import of the
     * same file merges into the first, never clobbering), and it becomes the
     * active one — it is what the user just went and fetched.
     */
    public static Outcome environment(Workspace w, String name, Map<String, String> values) {
        int before = w.environments.size();
        Environment target = named(w, ownName(name));
        w.activeEnvironment = target.name;
        return place(target, values, w.environments.size() > before, true, new ArrayList<>());
    }

    private static String ownName(String sourceName) {
        return sourceName == null || sourceName.isBlank() ? "env" : sourceName.trim();
    }

    /** putIfAbsent, counted; a name that kept a DIFFERENT value is reported. */
    private static Outcome place(Environment target, Map<String, String> incoming,
            boolean created, boolean changed, List<String> notes) {
        int added = 0;
        List<String> kept = new ArrayList<>();
        for (Map.Entry<String, String> e : incoming.entrySet()) {
            String had = target.variables.putIfAbsent(e.getKey(), e.getValue());
            if (had == null) {
                added++;
            } else if (!had.equals(e.getValue())) {
                kept.add(e.getKey());
            }
        }
        if (!kept.isEmpty()) {
            notes.add(Bundle.ImportMerge_keptExisting(target.name, String.join(", ", kept)));
        }
        return new Outcome(target, added, created, changed, notes);
    }

    /** The names both hold with different values. */
    private static List<String> disputed(Environment env, Map<String, String> incoming) {
        List<String> names = new ArrayList<>();
        for (Map.Entry<String, String> e : incoming.entrySet()) {
            String had = env.variables.get(e.getKey());
            if (had != null && !had.equals(e.getValue())) {
                names.add(e.getKey());
            }
        }
        return names;
    }

    /** The environment of that name, made (and added) when the workspace has none. */
    private static Environment named(Workspace w, String name) {
        for (Environment e : w.environments) {
            if (e.name.equals(name)) {
                return e;
            }
        }
        Environment fresh = new Environment();
        fresh.name = name;
        w.environments.add(fresh);
        return fresh;
    }
}
