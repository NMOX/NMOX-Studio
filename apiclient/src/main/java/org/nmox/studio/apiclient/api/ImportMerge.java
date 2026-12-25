package org.nmox.studio.apiclient.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
 * <p><b>Secrets.</b> An imported variable whose name says credential
 * ({@link CredentialNames}), or that its source marked secret (Postman's
 * {@code "type":"secret"}), arrives AS a secret variable: its name goes into
 * {@code Environment.secrets}, and its value into {@link Outcome#secretValues}
 * for the window to put in the keychain. It never touches
 * {@code Environment.variables}, so it is never in the file. 3.14.0 could
 * only import such a value as plain text and name it in the report.
 * <ul>
 * <li>A secret the target already has is never overwritten, and the report
 *     says so.</li>
 * <li>A secret the ACTIVE environment already has counts as a
 *     disagreement (rule 2). Its value cannot be compared here (it is in
 *     the keychain, and this is the EDT), and joining would send the
 *     imported requests out with the old secret: one service's key to
 *     another service's host.</li>
 * <li>A plain variable the user already has stays plain, whatever its
 *     name: an import does not move what was there before it.</li>
 * </ul>
 *
 * <p>Pure model work: EDT-confined like the model, no IO.
 */
@org.openide.util.NbBundle.Messages({
    "ImportMerge_createdEnvironment=No environment was active, so the imported variables went into a new one, \"{0}\", now selected.",
    "ImportMerge_ownEnvironment=\"{0}\" already gives a different value to: {1}. So the imported variables went into their own environment, \"{2}\", now selected; \"{0}\" was not changed.",
    "ImportMerge_ownEnvironmentSecrets=\"{0}\" already has secret variables of these names, and a secret''s value cannot be compared: {1}. So the imported variables went into their own environment, \"{2}\", now selected; \"{0}\" was not changed.",
    "ImportMerge_keptExisting=Environment \"{0}\" kept the values it already had for: {1}. The imported values for those names were NOT used.",
    "ImportMerge_keptSecrets=Environment \"{0}\" already had these secret variables, and they were not overwritten: {1}. The imported values for those names were NOT used.",
    "ImportMerge_storedAsSecrets=Stored as secret variables: {0}. Their values are in this machine''s keychain, not in .nmoxapi.json. The file records the names only: each teammate sets their own in Variables…",
    "# {0} - the variables, separated by commas",
    "ImportMerge_fromAnswers={0}: the value in the file was not used, because a request keeps a new one from its answer (the Keep tab).",
    "ImportMerge_secretsWithoutValue=Secret variables the import had no value for: {0}. They start empty here: nothing this machine''s keychain already held under those names is used. Before sending, set them in Variables…"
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
     * @param secretValues name to value for each new secret that came with
     *        a value: the caller owes the keychain these, under
     *        {@code target}, before the file is written
     */
    public record Outcome(Environment target, int added, boolean created,
            boolean environmentsChanged, List<String> notes, Map<String, String> secretValues,
            List<String> valueless) {

        /**
         * What the keychain owes this import: each value saved, and the
         * slot of each secret that came WITHOUT a value emptied. A review
         * measured the second: the report said "no value for: token" and
         * the next send went out with what an older variable of that name
         * had left in the keychain.
         */
        public List<SecretVariables.Op> ops() {
            List<SecretVariables.Op> ops = new ArrayList<>();
            secretValues.forEach((name, value) -> ops.add(SecretVariables.Op.save(name, value)));
            valueless.forEach(name -> ops.add(SecretVariables.Op.clear(name)));
            return ops;
        }

        /** Names, never values: a record's own toString would print the map. */
        @Override
        public String toString() {
            return "Outcome[target=" + (target == null ? null : target.name) + ", added=" + added
                    + ", secrets=" + secretValues.keySet() + ", valueless=" + valueless + "]";
        }
    }

    /**
     * The names this import would bring as secrets. Asked BEFORE {@link #variables} or
     * {@link #environment} touches the workspace, by a window whose file
     * cannot be written: a secret's name lives in that file, so the value
     * would be kept for a name that exists nowhere.
     */
    public static List<String> secretNames(Map<String, String> incoming, Set<String> markedSecret) {
        List<String> names = new ArrayList<>();
        if (incoming != null) {
            for (String name : incoming.keySet()) {
                if (secret(name, markedSecret)) {
                    names.add(name);
                }
            }
        }
        return names;
    }

    /** A collection import's variables: see the class comment for the rule. */
    public static Outcome variables(Workspace w, String sourceName, Map<String, String> incoming) {
        return variables(w, sourceName, incoming, Set.of());
    }

    /**
     * The same, for a source that marks some of its variables secret itself.
     *
     * @param markedSecret names that are secret whatever they are called
     */
    public static Outcome variables(Workspace w, String sourceName, Map<String, String> incoming,
            Set<String> markedSecret) {
        List<String> notes = new ArrayList<>();
        if (incoming == null || incoming.isEmpty()) {
            return new Outcome(null, 0, false, false, notes, Map.of(), List.of());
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
        } else if (!active.name.equals(ownName)) {
            List<String> disputed = disputed(active, incoming);
            List<String> secretsThere = secretsThere(active, incoming);
            if (!disputed.isEmpty()) {
                target = named(w, ownName);
                notes.add(Bundle.ImportMerge_ownEnvironment(active.name,
                        String.join(", ", disputed), target.name));
                changed = true;
            } else if (!secretsThere.isEmpty()) {
                target = named(w, ownName);
                notes.add(Bundle.ImportMerge_ownEnvironmentSecrets(active.name,
                        String.join(", ", secretsThere), target.name));
                changed = true;
            }
        }
        if (changed) {
            w.activeEnvironment = target.name;
        }
        return place(w, target, incoming, markedSecret, w.environments.size() > before, changed, notes);
    }

    /**
     * An imported ENVIRONMENT: it keeps its own name (a second import of the
     * same file merges into the first, never clobbering), and it becomes the
     * active one — it is what the user just went and fetched.
     */
    public static Outcome environment(Workspace w, String name, Map<String, String> values) {
        return environment(w, name, values, Set.of());
    }

    /** The same, with the names the source itself marked secret. */
    public static Outcome environment(Workspace w, String name, Map<String, String> values,
            Set<String> markedSecret) {
        int before = w.environments.size();
        Environment target = named(w, ownName(name));
        w.activeEnvironment = target.name;
        return place(w, target, values, markedSecret, w.environments.size() > before, true, new ArrayList<>());
    }

    private static String ownName(String sourceName) {
        return sourceName == null || sourceName.isBlank() ? "env" : sourceName.trim();
    }

    /** Does this import bring the name as a secret? */
    static boolean secret(String name, Set<String> markedSecret) {
        return (markedSecret != null && markedSecret.contains(name))
                || CredentialNames.looksLikeCredential(name);
    }

    /**
     * Never overwrites. A new name is added, as a secret when the import
     * brings it as one; a name the target has keeps what it has, and is
     * reported when that means the imported value was not used.
     */
    private static Outcome place(Workspace w, Environment target, Map<String, String> incoming,
            Set<String> markedSecret, boolean created, boolean changed, List<String> notes) {
        // a login token's blank variable: a request of this workspace fills it from its answer (the Keep
        // tab), and a secret of the name would stand in the way, since no answer replaces one
        Set<String> answered = KeptValues.keepers(w).keySet();
        List<String> fromAnswers = new ArrayList<>();
        int added = 0;
        List<String> kept = new ArrayList<>();
        List<String> keptSecrets = new ArrayList<>();
        List<String> stored = new ArrayList<>();
        List<String> valueless = new ArrayList<>();
        Map<String, String> secretValues = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : incoming.entrySet()) {
            String name = e.getKey();
            String value = e.getValue() == null ? "" : e.getValue();
            if (target.secrets.contains(name)) {
                keptSecrets.add(name);
            } else if (target.variables.containsKey(name)) {
                if (!target.variables.get(name).equals(value)) {
                    kept.add(name);
                }
            } else if (secret(name, markedSecret) && answered.contains(name)) {
                if (!value.isEmpty()) {
                    fromAnswers.add(name);
                }
            } else if (secret(name, markedSecret)) {
                target.secrets.add(name);
                added++;
                if (value.isEmpty()) {
                    valueless.add(name);
                } else {
                    secretValues.put(name, value);
                    stored.add(name);
                }
            } else {
                target.variables.put(name, value);
                added++;
            }
        }
        if (!stored.isEmpty()) {
            notes.add(Bundle.ImportMerge_storedAsSecrets(String.join(", ", stored)));
        }
        if (!fromAnswers.isEmpty()) {
            notes.add(Bundle.ImportMerge_fromAnswers(String.join(", ", fromAnswers)));
        }
        if (!valueless.isEmpty()) {
            notes.add(Bundle.ImportMerge_secretsWithoutValue(String.join(", ", valueless)));
        }
        if (!keptSecrets.isEmpty()) {
            notes.add(Bundle.ImportMerge_keptSecrets(target.name, String.join(", ", keptSecrets)));
        }
        if (!kept.isEmpty()) {
            notes.add(Bundle.ImportMerge_keptExisting(target.name, String.join(", ", kept)));
        }
        return new Outcome(target, added, created, changed, notes, secretValues, valueless);
    }

    /** The names both hold as plain variables, with different values. */
    private static List<String> disputed(Environment env, Map<String, String> incoming) {
        List<String> names = new ArrayList<>();
        for (Map.Entry<String, String> e : incoming.entrySet()) {
            String had = env.variables.get(e.getKey());
            if (had != null && !env.secrets.contains(e.getKey()) && !had.equals(e.getValue())) {
                names.add(e.getKey());
            }
        }
        return names;
    }

    /** The imported names the environment already holds as secrets. */
    private static List<String> secretsThere(Environment env, Map<String, String> incoming) {
        List<String> names = new ArrayList<>();
        for (String name : incoming.keySet()) {
            if (env.secrets.contains(name)) {
                names.add(name);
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
