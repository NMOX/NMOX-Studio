package org.nmox.studio.apiclient.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.api.SecretVariables.Op;

/**
 * The Variables dialog's model half: its rows, and what an OK means for the
 * environment and for the keychain.
 *
 * <p>A row is a name, a value and whether it is secret. A secret's value is
 * NOT loaded when the dialog opens (a keychain read can raise an OS prompt,
 * and opening a dialog is not asking for one): the row's value is
 * {@code null}, meaning "whatever the keychain holds stands", until the user
 * types a new one or asks to see them.
 *
 * <p>{@link #plan} turns the rows into the environment's new plain map, its
 * new secret names, and the keychain changes that go with them:
 * <ul>
 * <li>a plain variable marked secret: its value is SAVED to the keychain,
 *     and it is in the plain map no more, so the next save of the file
 *     drops it;</li>
 * <li>a secret made plain: its value (which the dialog fetched, after the
 *     user confirmed) goes into the plain map and the keychain entry is
 *     deleted;</li>
 * <li>a secret renamed: its value MOVES; removed: it is deleted;</li>
 * <li>a secret left alone: nothing is read and nothing is written.</li>
 * </ul>
 * Pure: no keychain, no Swing. {@link SecretVariables#store} and {@link
 * SecretVariables#finish} carry the ops out off the EDT, on either side of
 * the file write.
 */
public final class VariableEdits {

    private VariableEdits() {
    }

    /** One row of the dialog. */
    public static final class Row {

        /** The name this row had in the environment; null for a row added in the dialog. */
        public final String originalName;
        /** It was a secret when the dialog opened. */
        public final boolean wasSecret;
        public String name;
        /**
         * The value; for a secret that was neither retyped nor shown,
         * {@code null}: the keychain's value stands.
         */
        public String value;
        public boolean secret;
        /** What the keychain held when the values were shown; null when they never were. */
        public String loaded;

        public Row(String originalName, boolean wasSecret, String value) {
            this.originalName = originalName;
            this.wasSecret = wasSecret;
            this.name = originalName == null ? "" : originalName;
            this.value = value;
            this.secret = wasSecret;
        }

        /**
         * Nothing is known of the value here: it was not loaded, or there
         * was none to load, and none was typed. An empty text then is not a
         * value somebody emptied, so it asks nothing of the keychain.
         */
        private boolean unknown() {
            return value == null || (value.isEmpty() && loaded == null);
        }

        /** True when this secret's value is in the keychain only: nothing here can show or write it. */
        public boolean hidden() {
            return secret && value == null;
        }

        /** The name and the kind, never the value. */
        @Override
        public String toString() {
            return "Row[" + name + (secret ? ", secret" : ", plain") + "]";
        }
    }

    /** The environment as rows: the plain variables, then the secrets, each in its own order. */
    public static List<Row> rows(Environment env) {
        List<Row> rows = new ArrayList<>();
        for (Map.Entry<String, String> e : env.variables.entrySet()) {
            if (!env.secrets.contains(e.getKey())) {
                rows.add(new Row(e.getKey(), false, e.getValue()));
            }
        }
        for (String name : env.secrets) {
            rows.add(new Row(name, true, null));
        }
        return rows;
    }

    /**
     * @param plain the environment's plain variables after the edit
     * @param secrets its secret names after the edit
     * @param ops what the keychain owes the edit, for {@link SecretVariables#store}
     */
    public record Plan(Map<String, String> plain, Set<String> secrets, List<Op> ops) {

        /**
         * Does this edit store, move, remove or unmark a secret? Such an
         * edit needs the keychain AND a file that can be written, so a
         * read-only workspace refuses it whole, before anything is changed.
         */
        public boolean touchesSecrets(Environment env) {
            return !ops.isEmpty() || !secrets.equals(env.secrets);
        }

        /**
         * Names, never values: the plain map holds the value of a secret
         * that is being made plain, and a record's own toString prints it.
         */
        @Override
        public String toString() {
            return "Plan[plain=" + plain.keySet() + ", secrets=" + secrets + ", ops=" + ops + "]";
        }
    }

    /**
     * What an OK means. A row with no name is not a variable; of two rows
     * with one name the first is kept (the dialog refuses the second name
     * as it is typed, this is the floor).
     */
    public static Plan plan(Environment env, List<Row> rows) {
        Map<String, String> plain = new LinkedHashMap<>();
        Set<String> secrets = new LinkedHashSet<>();
        List<Op> ops = new ArrayList<>();
        Set<String> survivors = new LinkedHashSet<>();
        for (Row row : rows) {
            String name = row.name == null ? "" : row.name.trim();
            if (name.isEmpty() || plain.containsKey(name) || secrets.contains(name)) {
                continue;
            }
            if (row.wasSecret) {
                survivors.add(row.originalName);
            }
            if (!row.secret) {
                String value = row.value == null ? "" : row.value;
                plain.put(name, value);
                if (row.wasSecret) {
                    // its value is in the plain map now, or the person saw
                    // it and emptied it: the slot can go. A value that never
                    // came out of the keychain stays there
                    boolean hadIt = !value.isEmpty() || (row.loaded != null && !row.loaded.isEmpty());
                    ops.add(hadIt ? Op.delete(row.originalName) : Op.clear(row.originalName));
                }
                continue;
            }
            secrets.add(name);
            if (!row.wasSecret) {
                // newly secret. With a value, the keychain gets it; without,
                // the ledger forgets the name, so a value left in the slot
                // by anything else cannot become this variable's
                ops.add(row.value == null || row.value.isEmpty()
                        ? Op.clear(name) : Op.save(name, row.value));
            } else if (!name.equals(row.originalName)) {
                if (row.unknown()) {
                    ops.add(Op.move(row.originalName, name));
                } else {
                    ops.add(Op.delete(row.originalName));
                    ops.add(Op.save(name, row.value));
                }
            } else if (!row.unknown() && !row.value.equals(row.loaded)) {
                ops.add(Op.save(name, row.value));
            }
        }
        for (String had : env.secrets) {
            if (!survivors.contains(had)) {
                ops.add(Op.delete(had));
            }
        }
        return new Plan(plain, secrets, ops);
    }

    /** EDT: the model half of the plan. The keychain half is the caller's, off the EDT. */
    public static void apply(Environment env, Plan plan) {
        env.variables.clear();
        env.variables.putAll(plan.plain());
        env.secrets.clear();
        env.secrets.addAll(plan.secrets());
    }
}
