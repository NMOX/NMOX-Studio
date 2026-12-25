package org.nmox.studio.apiclient.api;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.nmox.studio.core.util.PersonalState;

/**
 * Secret variables: where a value is kept, how a send gets it, and how it
 * is kept out of everything else.
 *
 * <p>An environment used to be a plain map written whole to
 * {@code .nmoxapi.json}, a file the guide tells people to commit. A
 * migrating developer's {@code api_key} therefore had one home, and the
 * 3.14.0 import could only NAME it in a report. Now a variable can be
 * secret: the file records its name ({@code Environment.secrets}), and its
 * value is in the OS keychain.
 *
 * <p><b>The slot.</b> {@code var.<where>.<environment id>.<name>}, under
 * {@link ApiSecrets}'s prefix. {@code where} is
 * {@link PersonalState#key}, a hash of the workspace folder's real path on
 * THIS machine: the file cannot supply it, so a cloned repository that
 * copies another repository's ids still asks for its own values instead of
 * sending the other one's wherever its requests point. The environment's
 * id is not its name, so a rename moves nothing. The price is that a second
 * checkout of the same repository (a git worktree, a moved folder) asks
 * for its values again; the refusal at Send says where to set them.
 *
 * <p><b>The value's whole life.</b> It is read here, off the EDT, for the
 * secrets ONE request names, into a {@link Resolved} that lives for that
 * send. It never enters the model, so the file, the history, Copy curl,
 * Copy fetch and the {@code .http} export cannot hold it: they print
 * {@code {{name}}} as written. A failure message that quotes the resolved
 * URL is the one place a value could reach the screen, and
 * {@link SecretRedaction} takes it back out, there and in what Explain
 * is given of a response that echoed the request.
 */
public final class SecretVariables {

    private SecretVariables() {
    }

    /**
     * The keychain slot of one secret variable of one environment of one
     * workspace folder. Disk work. The parts are joined by dots and a name
     * may hold dots, so the environment id's own are written {@code %2E}:
     * environment {@code A} with the name {@code B.C} and environment
     * {@code A.B} with the name {@code C} were one slot (a review measured
     * it). An id the window mints has no dot, so no stored value moves.
     */
    public static String slot(File workspaceDir, String environmentId, String name) {
        String id = environmentId == null ? "" : environmentId.replace("%", "%25").replace(".", "%2E");
        return ApiSecrets.VARIABLE + PersonalState.key(workspaceDir) + "." + id + "." + name;
    }

    /**
     * What a send needs of an environment, copied on the EDT (the model is
     * EDT-confined) so the worker that reads the keychain never touches the
     * model. A name the model holds both ways is a secret here: the plain
     * copy does not shadow it.
     */
    public record Snapshot(File workspaceDir, String environmentId, Map<String, String> plain,
            Set<String> secrets, Set<String> kept) {

        public Snapshot(File workspaceDir, String environmentId, Map<String, String> plain, Set<String> secrets) {
            this(workspaceDir, environmentId, plain, secrets, Set.of());
        }

        /**
         * The same with these names filled in from answers ({@link
         * KeptValues}): a plain variable of the name stands back for one, a
         * secret does not.
         */
        public Snapshot keeping(Set<String> names) {
            Set<String> mine = new LinkedHashSet<>(names);
            mine.removeAll(secrets);
            Map<String, String> rest = new LinkedHashMap<>(plain);
            rest.keySet().removeAll(mine);
            return new Snapshot(workspaceDir, environmentId, rest, secrets, mine);
        }

        public static Snapshot of(File workspaceDir, Environment env) {
            if (env == null) {
                return new Snapshot(workspaceDir, "", Map.of(), Set.of());
            }
            Map<String, String> plain = new LinkedHashMap<>(env.variables);
            plain.keySet().removeAll(env.secrets);
            return new Snapshot(workspaceDir, env.id, plain, new LinkedHashSet<>(env.secrets));
        }
    }

    /**
     * One send's variables.
     *
     * @param vars every plain variable, plus each secret the request names
     *        that has a value on this machine
     * @param missing the secrets the request names that have none: the send
     *        is refused, never sent with an empty string or the literal
     *        {@code {{name}}}
     * @param secretValues name to value for the secrets in {@code vars};
     *        what {@link #redaction} removes
     * @param kept name to value for what this request sends of {@link
     *        KeptValues}, in {@code vars} as well. A server wrote them: such
     *        a request does not follow a redirect to another origin
     */
    public record Resolved(Map<String, String> vars, List<String> missing,
            Map<String, String> secretValues, Map<String, String> kept) {

        public Resolved(Map<String, String> vars, List<String> missing, Map<String, String> secretValues) {
            this(vars, missing, secretValues, Map.of());
        }

        /** The same with these filled in as well. */
        public Resolved with(Map<String, KeptValues.One> used) {
            Map<String, String> all = new LinkedHashMap<>(vars);
            Map<String, String> mine = new LinkedHashMap<>();
            used.forEach((name, one) -> mine.put(name, one.value()));
            all.putAll(mine);
            return new Resolved(all, missing, secretValues, mine);
        }

        /** No secrets at all: the plain variables as given. */
        public static Resolved plain(Map<String, String> vars) {
            return new Resolved(vars == null ? Map.of() : vars, List.of(), Map.of());
        }

        /**
         * What takes these values back out of text, for the request they
         * were sent in (null: the values' own forms only). See
         * {@link SecretRedaction}.
         */
        public SecretRedaction redaction(Request sent) {
            return redaction(sent, CookieJar.Sent.NOTHING);
        }

        /** The same, for a send that carried these cookies as well. */
        public SecretRedaction redaction(Request sent, CookieJar.Sent cookies) {
            return SecretRedaction.of(this, sent, cookies, Map.of());
        }

        /** The same, for a send whose answer held these credentials, name to value. */
        public SecretRedaction redaction(Request sent, CookieJar.Sent cookies, Map<String, String> answered) {
            return SecretRedaction.of(this, sent, cookies, answered);
        }

        /** Names, never values: a record's own toString would print the map. */
        @Override
        public String toString() {
            return "Resolved[secrets=" + secretValues.keySet() + ", missing=" + missing
                    + ", kept=" + kept.keySet() + "]";
        }
    }

    /**
     * Off the EDT (the keychain may block): the variables one request is
     * sent with. Only the secrets the request NAMES are read, so a send
     * consults the keychain for what it uses and nothing else.
     */
    public static Resolved resolve(Snapshot snapshot, Request request) {
        Map<String, String> vars = new LinkedHashMap<>(snapshot.plain());
        List<String> missing = new ArrayList<>();
        Map<String, String> values = new LinkedHashMap<>();
        List<String> named = named(request, snapshot.secrets());
        // a slot is read only for a name THIS machine stored a value under:
        // a name the shared file introduced (an import, a teammate's commit)
        // must not adopt what an older variable left in the same slot
        Set<String> defined = SecretLedger.defined(snapshot.workspaceDir(), snapshot.environmentId(), named);
        for (String name : named) {
            String value = !defined.contains(name) ? null : ApiSecrets.readVariable(
                    slot(snapshot.workspaceDir(), snapshot.environmentId(), name));
            if (value == null || value.isEmpty()) {
                missing.add(name);
            } else {
                vars.put(name, value);
                values.put(name, value);
            }
        }
        return new Resolved(vars, missing, values);
    }

    /**
     * The secrets a SEND of this request puts on the wire, in the order they
     * stand in it: its URL, the rows that are switched on, the body when
     * this method sends one, and the Auth field when an Auth type uses it.
     * A row that is switched off costs no keychain read and no question
     * (each of those can be a system prompt).
     */
    public static List<String> named(Request request, Set<String> secrets) {
        if (request == null || secrets == null || secrets.isEmpty()) {
            return new ArrayList<>();
        }
        Set<String> names = new LinkedHashSet<>(places(request, secrets).keySet());
        names.addAll(inHeaderNames(request, secrets));
        return new ArrayList<>(names);
    }

    /** Every secret the request's text names, on the wire or not: what a copy of it leaves as {@code {{name}}}. */
    public static List<String> mentioned(Request request, Set<String> secrets) {
        List<String> names = new ArrayList<>();
        if (request == null || secrets == null || secrets.isEmpty()) {
            return names;
        }
        List<String> texts = new ArrayList<>();
        texts.add(request.url);
        for (Pair p : request.params) {
            if (p != null) {
                texts.add(p.name);
                texts.add(p.value);
            }
        }
        for (Pair h : request.headers) {
            if (h != null) {
                texts.add(h.name);
                texts.add(h.value);
            }
        }
        texts.add(request.body);
        if (request.sendsSignIn()) {
            texts.add(OAuth.asSent(request).body);
        }
        for (org.nmox.studio.apiclient.model.ApiModel.Part p : request.form) {
            texts.add(p.name);
            if (!p.file) {
                texts.add(p.value); // a file's path is never filled in
            }
        }
        if (request.authType != AuthType.NONE) {
            texts.add(request.authToken);
        }
        for (String text : texts) {
            for (String name : Variables.referenced(text)) {
                if (secrets.contains(name) && !names.contains(name)) {
                    names.add(name);
                }
            }
        }
        return names;
    }

    /**
     * Where each secret would be PUT by a send of this request: what the
     * person is asked about, because a yes to a secret as a header is not a
     * yes to the same secret in a body the server stores or passes on.
     * Unlike {@link #named} this follows {@link ApiClient#build} exactly (a
     * switched-off row and a body the method does not send put nothing
     * anywhere), and {@code SecretPlacesFollowTheWireTest} sends a marker
     * from every field to hold the two together: a place this missed would
     * be a secret sent somewhere nobody was asked about.
     *
     * <p>A header's NAME is not a place a secret may go at all
     * ({@link #inHeaderNames}); it is not in this map.
     */
    public static Map<String, Set<SecretLedger.Place>> places(Request request, Set<String> secrets) {
        Map<String, Set<SecretLedger.Place>> out = new LinkedHashMap<>();
        if (request == null || secrets == null || secrets.isEmpty()) {
            return out;
        }
        put(out, secrets, request.url, SecretLedger.Place.URL);
        for (Pair p : request.params) {
            if (sent(p)) {
                put(out, secrets, p.name, SecretLedger.Place.URL);
                put(out, secrets, p.value, SecretLedger.Place.URL);
            }
        }
        for (Pair h : request.headers) {
            if (sent(h)) {
                put(out, secrets, h.value, SecretLedger.Place.CREDENTIAL);
            }
        }
        if (ApiClient.sendsBody(request.method) && request.sendsForm) {
            for (org.nmox.studio.apiclient.model.ApiModel.Part p : request.form) {
                if (FormBody.sent(p)) {
                    put(out, secrets, p.name, SecretLedger.Place.BODY);
                    if (!p.file) {
                        put(out, secrets, p.value, SecretLedger.Place.BODY);
                    }
                }
            }
        } else if (ApiClient.sendsBody(request.method) && request.sendsText() && request.body != null && !request.body.isBlank()) {
            put(out, secrets, request.body, SecretLedger.Place.BODY);
        }
        if (request.authType == AuthType.BEARER || request.authType == AuthType.BASIC) {
            put(out, secrets, request.authToken, SecretLedger.Place.CREDENTIAL);
        }
        return out;
    }

    /** The secrets a header row that would be sent names in its NAME. */
    public static List<String> inHeaderNames(Request request, Set<String> secrets) {
        List<String> out = new ArrayList<>();
        if (request == null || secrets == null) {
            return out;
        }
        for (Pair h : request.headers) {
            if (sent(h)) {
                for (String name : Variables.referenced(h.name)) {
                    if (secrets.contains(name) && !out.contains(name)) {
                        out.add(name);
                    }
                }
            }
        }
        return out;
    }

    /** A Params or Headers row {@link ApiClient#build} puts on the wire. */
    private static boolean sent(Pair row) {
        return row != null && row.enabled && row.name != null && !row.name.isBlank();
    }

    private static void put(Map<String, Set<SecretLedger.Place>> out, Set<String> secrets, String text,
            SecretLedger.Place place) {
        for (String name : Variables.referenced(text)) {
            if (secrets.contains(name)) {
                out.computeIfAbsent(name, k -> java.util.EnumSet.noneOf(SecretLedger.Place.class)).add(place);
            }
        }
    }

    /** {@code {{a}}, {{b}}}: the names as the user typed them in a request. */
    public static String braced(List<String> names) {
        List<String> out = new ArrayList<>();
        for (String n : names) {
            out.add("{{" + n + "}}");
        }
        return String.join(", ", out);
    }

    /**
     * The plain variables of a workspace whose names say credential, each
     * once, in the order met. A workspace an older release wrote keeps its
     * {@code api_key} in the file; a load must not move it on its own, so
     * the window says how many there are and offers the door.
     */
    public static List<String> plainCredentials(Workspace w) {
        List<String> names = new ArrayList<>();
        if (w == null) {
            return names;
        }
        for (Environment e : w.environments) {
            for (String name : e.variables.keySet()) {
                if (!e.secrets.contains(name) && CredentialNames.looksLikeCredential(name)
                        && !names.contains(name)) {
                    names.add(name);
                }
            }
        }
        return names;
    }

    // ---- writes ----

    /** One change to a secret's value in the keychain. */
    public record Op(Kind kind, String name, String to, String value) {

        public enum Kind {
            /** Set {@code name} to {@code value}; a blank value clears it. */
            SAVE,
            /** Forget {@code name}. */
            DELETE,
            /** {@code name} is now called {@code to}: its value follows it. */
            MOVE,
            /**
             * {@code name} is new to this environment and came with no
             * value: this machine forgets that it ever stored one, so what
             * an older variable of that name left in the slot is never read
             * as this one's. The slot itself is not emptied: nobody asked.
             */
            CLEAR
        }

        public static Op save(String name, String value) {
            return new Op(Kind.SAVE, name, null, value);
        }

        public static Op delete(String name) {
            return new Op(Kind.DELETE, name, null, null);
        }

        public static Op move(String from, String to) {
            return new Op(Kind.MOVE, from, to, null);
        }

        public static Op clear(String name) {
            return new Op(Kind.CLEAR, name, null, null);
        }

        /** Names, never the value: a record's own toString would print it. */
        @Override
        public String toString() {
            return kind + " " + name + (to == null ? "" : " -> " + to);
        }
    }

    /**
     * What {@link #store} left undone on purpose, for after the file is
     * written: the slots to empty ({@code leaving}), and, for the rare edit
     * that reuses a name it is also leaving, the values those slots held
     * ({@code overwritten}) so a refused write can put them back.
     * {@code stored} names the slots that were given a value, so a write
     * that did not happen can say where those values are. {@code
     * hostsBefore} is where each {@code overwritten} value had been sent,
     * so a refused write gives it its own approvals back and not the other
     * value's.
     */
    public record Pending(File workspaceDir, String environmentId, List<String> leaving,
            Map<String, String> overwritten, List<String> stored,
            Map<String, Map<String, Set<SecretLedger.Place>>> hostsBefore) {

        /** True when nothing waits on the file write. */
        public boolean isEmpty() {
            return leaving.isEmpty() && overwritten.isEmpty();
        }

        /** Names, never values. */
        @Override
        public String toString() {
            return "Pending[leaving=" + leaving + ", overwritten=" + overwritten.keySet()
                    + ", stored=" + stored + "]";
        }
    }

    /**
     * Off the EDT, BEFORE the file is written: the half of an edit that
     * only adds. Every value a rename carries is read, new values and the
     * renamed copies are written, and nothing the file still names is
     * removed.
     *
     * <p>The first cut did all of it at once, ahead of a file write 800 ms
     * away that could still be refused or fail. A review measured the
     * result: a secret made plain while the file had changed on disk was
     * deleted from the keychain, its value went into a file that was then
     * not written, and the reload brought the secret back with no value at
     * all. So an edit is three steps, in this order: {@code store}, the
     * file write, and only when that write succeeded {@link #finish}. A
     * write that did not happen deletes nothing ({@link #undo}).
     *
     * <p><b>No slot is emptied, or written over by a rename, unless what it
     * held was read back from its new place.</b> A keychain that is locked
     * or whose prompt was denied answers nothing for a value that is there;
     * the rename then wrote nothing under the new name and {@code finish}
     * deleted the old one, which was the only copy. So a secret this machine
     * has a value for, and cannot read, stops the whole edit here, before
     * anything is written ({@link NotGivenException}).
     *
     * <p><b>A different value is a different secret.</b> Where the old one
     * was sent is forgotten ({@link SecretLedger#record}), before the
     * keychain has the new one; when that cannot be written down the edit
     * stops ({@link NotStoredException}).
     *
     * @return what {@link #finish} must do once the file is written
     */
    public static Pending store(File workspaceDir, String environmentId, List<Op> ops) {
        // every name whose slot this edit moves, or puts another value in
        Set<String> touched = new LinkedHashSet<>();
        for (Op op : ops) {
            touched.add(op.name());
            if (op.kind() == Op.Kind.MOVE) {
                touched.add(op.to());
            }
        }
        Set<String> defined = SecretLedger.defined(workspaceDir, environmentId, touched);
        Set<String> left = new LinkedHashSet<>();
        Map<String, String> renames = new LinkedHashMap<>();
        Map<String, String> writes = new LinkedHashMap<>();
        Set<String> forget = new LinkedHashSet<>();
        for (Op op : ops) {
            switch (op.kind()) {
                case SAVE -> {
                    if (op.value() == null || op.value().isEmpty()) {
                        left.add(op.name());
                    } else {
                        writes.put(op.name(), op.value());
                    }
                }
                case MOVE -> {
                    if (defined.contains(op.name())) {
                        left.add(op.name());
                        renames.put(op.name(), op.to());
                    } else {
                        // a name with no value here (a teammate's secret) is
                        // renamed in the file; nothing is in the keychain
                        // for it, and nothing there becomes its value
                        forget.add(op.to());
                    }
                }
                case DELETE -> left.add(op.name());
                case CLEAR -> forget.add(op.name());
            }
        }
        // what the slots of these names hold, read before any write
        Map<String, String> before = new LinkedHashMap<>();
        for (String name : defined) {
            if (renames.containsKey(name) || renames.containsValue(name) || writes.containsKey(name)) {
                before.put(name, ApiSecrets.readVariable(slot(workspaceDir, environmentId, name)));
            }
        }
        List<String> notGiven = new ArrayList<>();
        for (Map.Entry<String, String> e : before.entrySet()) {
            // a retyped value replaces the old one, seen or not; a rename may not write over one it cannot see
            if (e.getValue().isEmpty() && (renames.containsKey(e.getKey()) || renames.containsValue(e.getKey()))) {
                notGiven.add(e.getKey());
            }
        }
        if (!notGiven.isEmpty()) {
            throw new NotGivenException(notGiven);
        }
        renames.forEach((from, to) -> writes.put(to, before.get(from)));
        // a slot that is given another value: a rename's target, and a name
        // that is left and used again. A refused write puts these back
        Map<String, String> overwritten = new LinkedHashMap<>();
        Map<String, Map<String, Set<SecretLedger.Place>>> hostsBefore = new LinkedHashMap<>();
        List<String> replaced = new ArrayList<>();
        List<String> kept = new ArrayList<>();
        for (Map.Entry<String, String> e : writes.entrySet()) {
            String name = e.getKey();
            String had = before.getOrDefault(name, "");
            if (!had.isEmpty() && (left.contains(name) || renames.containsValue(name))) {
                overwritten.put(name, had);
                hostsBefore.put(name, SecretLedger.places(workspaceDir, environmentId, name));
            }
            if (!renames.containsValue(name)) {
                (e.getValue().equals(had) ? kept : replaced).add(name);
            }
        }
        forget.removeAll(writes.keySet());
        forget.removeAll(left);
        if (!SecretLedger.record(workspaceDir, environmentId, forget, renames, replaced, kept)) {
            throw new NotStoredException(String.join(", ", writes.keySet()));
        }
        writes.forEach((name, value) -> ApiSecrets.saveVariable(slot(workspaceDir, environmentId, name), value));
        // The platform's Keyring.save only QUEUES the write and reports
        // nothing back (read from its bytecode: save and delete post to a
        // private lane and return; read waits on that same lane). So each
        // value is read back. The read waits for the write queued ahead of
        // it, which makes "the keychain first, then the file" true and not
        // merely the order of two calls; and a keychain that did not keep
        // the value is known HERE, while the file still holds whatever it
        // held, instead of at the next Send.
        for (Map.Entry<String, String> e : writes.entrySet()) {
            if (!e.getValue().equals(ApiSecrets.readVariable(slot(workspaceDir, environmentId, e.getKey())))) {
                // the slots may hold what they held: so must the ledger, or a
                // renamed secret's approvals would stand beside another value
                Set<String> fresh = new LinkedHashSet<>(writes.keySet());
                fresh.removeAll(defined);
                SecretLedger.forget(workspaceDir, environmentId, fresh);
                SecretLedger.restoreHosts(workspaceDir, environmentId, hostsBefore);
                // the name only: never what was being stored
                throw new NotStoredException(e.getKey());
            }
        }
        List<String> leaving = new ArrayList<>(left);
        leaving.removeAll(writes.keySet());
        return new Pending(workspaceDir, environmentId, leaving, overwritten, new ArrayList<>(writes.keySet()),
                hostsBefore);
    }

    /**
     * The keychain gave no value for a secret this machine has stored one
     * for: it is locked, or its prompt was denied. Nothing was changed. The
     * message carries NAMES and nothing else.
     */
    public static final class NotGivenException extends IllegalStateException {

        private static final long serialVersionUID = 1L;
        private final String names;

        NotGivenException(List<String> names) {
            super("secret variable not given by the keychain: " + String.join(", ", names));
            this.names = braced(names);
        }

        /** {@code {{a}}, {{b}}}. */
        public String names() {
            return names;
        }
    }

    /**
     * A value {@link #store} wrote did not read back: this machine's
     * keychain did not keep it. The message carries the variable's NAME and
     * nothing else.
     */
    public static final class NotStoredException extends IllegalStateException {

        private static final long serialVersionUID = 1L;

        NotStoredException(String name) {
            super("secret variable not kept by the keychain: " + name);
        }
    }

    /**
     * Off the EDT, AFTER the file was written without these names: the
     * slots the edit left are emptied, and where each had been sent is
     * forgotten with it.
     */
    public static void finish(Pending pending) {
        for (String name : pending.leaving()) {
            ApiSecrets.deleteVariable(slot(pending.workspaceDir(), pending.environmentId(), name));
        }
        SecretLedger.forget(pending.workspaceDir(), pending.environmentId(), pending.leaving());
    }

    /**
     * Off the EDT, when the file write was REFUSED and the workspace read
     * again from disk: nothing is deleted, and a slot this edit wrote over
     * with ANOTHER secret's value, or while also leaving it (a rename plus a
     * new secret of the old name), gets the value it had and where that
     * value had been. Not for a write that merely failed: the edit
     * is still on screen then, and a later write completes it.
     */
    public static void undo(Pending pending) {
        // the ledger first: a value may not come back while another one's approvals stand under its name
        if (SecretLedger.restoreHosts(pending.workspaceDir(), pending.environmentId(), pending.hostsBefore())) {
            pending.overwritten().forEach((name, value) -> ApiSecrets.saveVariable(
                    slot(pending.workspaceDir(), pending.environmentId(), name), value));
        }
    }

    /**
     * Off the EDT, when the file was not written AND does not hold this
     * environment's id. An environment that never had a secret has no id in
     * the file, so the id is minted afresh at every load: a value stored
     * under this load's id is under a name nothing will ever read again,
     * and a review measured the notice "the values set in this edit are in
     * this machine's keychain" telling a person to rely on exactly that.
     * So the values this edit stored are taken back out, each read back to
     * see that it is gone.
     *
     * @return the names whose values are verifiably no longer kept
     */
    public static List<String> discard(Pending pending) {
        List<String> gone = new ArrayList<>();
        for (String name : pending.stored()) {
            String slot = slot(pending.workspaceDir(), pending.environmentId(), name);
            ApiSecrets.deleteVariable(slot);
            if (ApiSecrets.readVariable(slot).isEmpty()) {
                gone.add(name);
            }
        }
        SecretLedger.forget(pending.workspaceDir(), pending.environmentId(), pending.stored());
        return gone;
    }

    /**
     * The names whose values a not-written edit put in the keychain and
     * left there: what it stored, less what {@link #undo} put back.
     */
    public static List<String> storedAnyway(Pending pending, boolean undone) {
        List<String> names = new ArrayList<>(pending.stored());
        if (undone) {
            names.removeAll(pending.overwritten().keySet());
        }
        return names;
    }

    /**
     * Off the EDT: the values of the named secrets, for the Variables dialog
     * when the user asks to SEE them or makes one plain. The other reader is
     * {@link #resolve}, for a send. There is no third. Like the send, it
     * reads a slot only for a name this machine stored a value under.
     */
    public static Map<String, String> read(File workspaceDir, String environmentId, List<String> names) {
        Map<String, String> values = new LinkedHashMap<>();
        Set<String> defined = SecretLedger.defined(workspaceDir, environmentId, names);
        for (String name : names) {
            values.put(name, !defined.contains(name) ? null
                    : ApiSecrets.readVariable(slot(workspaceDir, environmentId, name)));
        }
        return values;
    }

    /** The ops that forget every secret an environment has: it is being deleted. */
    public static List<Op> forgetAll(Environment env) {
        List<Op> ops = new ArrayList<>();
        if (env != null) {
            for (String name : env.secrets) {
                ops.add(Op.delete(name));
            }
        }
        return ops;
    }
}
