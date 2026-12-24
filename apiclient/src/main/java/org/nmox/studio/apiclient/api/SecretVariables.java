package org.nmox.studio.apiclient.api;

import java.io.File;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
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
 * {@link Resolved#redact} takes it back out.
 */
public final class SecretVariables {

    private SecretVariables() {
    }

    /** The keychain slot of one secret variable of one environment of one workspace folder. Disk work. */
    public static String slot(File workspaceDir, String environmentId, String name) {
        return ApiSecrets.VARIABLE + PersonalState.key(workspaceDir) + "." + environmentId + "." + name;
    }

    /**
     * What a send needs of an environment, copied on the EDT (the model is
     * EDT-confined) so the worker that reads the keychain never touches the
     * model. A name the model holds both ways is a secret here: the plain
     * copy does not shadow it.
     */
    public record Snapshot(File workspaceDir, String environmentId, Map<String, String> plain,
            Set<String> secrets) {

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
     *        what {@link #redact} removes
     */
    public record Resolved(Map<String, String> vars, List<String> missing,
            Map<String, String> secretValues) {

        /** No secrets at all: the plain variables as given. */
        public static Resolved plain(Map<String, String> vars) {
            return new Resolved(vars == null ? Map.of() : vars, List.of(), Map.of());
        }

        /**
         * The text with every secret value put back to {@code {{name}}}, as
         * typed and as a query string carries it. {@code URI.create} quotes
         * its whole input in the exception it throws, and that message is
         * what the response pane and the status strip show.
         */
        public String redact(String text) {
            if (text == null || text.isEmpty() || secretValues.isEmpty()) {
                return text;
            }
            List<Map.Entry<String, String>> longestFirst = new ArrayList<>(secretValues.entrySet());
            longestFirst.sort(Comparator.comparingInt((Map.Entry<String, String> e) -> e.getValue().length())
                    .reversed());
            String out = text;
            for (Map.Entry<String, String> e : longestFirst) {
                String value = e.getValue();
                if (value.isEmpty()) {
                    continue;
                }
                String placeholder = "{{" + e.getKey() + "}}";
                out = out.replace(value, placeholder);
                String encoded = URLEncoder.encode(value, StandardCharsets.UTF_8);
                if (!encoded.equals(value)) {
                    out = out.replace(encoded, placeholder);
                }
            }
            return out;
        }

        /**
         * The exception as it may be logged: itself when no secret was in
         * play, otherwise a stand-in with the same stack whose text is
         * redacted and whose causes (which may quote the same URL) are
         * left behind.
         */
        public Throwable redact(Throwable t) {
            if (t == null || secretValues.isEmpty()) {
                return t;
            }
            RuntimeException safe = new RuntimeException(redact(String.valueOf(t)));
            safe.setStackTrace(t.getStackTrace());
            return safe;
        }

        /** The response with its failure text redacted; what a server sent back is the server's. */
        public ApiResponse redact(ApiResponse r) {
            if (r == null || r.error() == null || secretValues.isEmpty()) {
                return r;
            }
            String clean = redact(r.error());
            return clean.equals(r.error()) ? r : new ApiResponse(r.status(), r.millis(), r.bytes(),
                    r.headers(), r.body(), clean, r.truncated(), r.headStatus());
        }

        /**
         * The response as it may be DISCLOSED to someone other than the
         * user. A server can send a request back (an echo or debug endpoint
         * does exactly that), and then a secret's value is in the body or a
         * header. On screen that is the server's answer and the user's to
         * read; Explain, though, sends a prefix of the body to an AI
         * service, so what it is given has every value put back to
         * {@code {{name}}}. The same instance when nothing was echoed, so
         * the common case copies nothing.
         */
        public ApiResponse redactEcho(ApiResponse r) {
            if (r == null || secretValues.isEmpty()) {
                return r;
            }
            String body = redact(r.body());
            String error = redact(r.error());
            boolean changed = !java.util.Objects.equals(body, r.body())
                    || !java.util.Objects.equals(error, r.error());
            Map<String, List<String>> headers = new LinkedHashMap<>();
            for (Map.Entry<String, List<String>> h : r.headers().entrySet()) {
                List<String> values = new ArrayList<>();
                for (String v : h.getValue()) {
                    String clean = redact(v);
                    changed |= !java.util.Objects.equals(clean, v);
                    values.add(clean);
                }
                headers.put(h.getKey(), values);
            }
            return changed ? new ApiResponse(r.status(), r.millis(), r.bytes(), headers, body, error,
                    r.truncated(), r.headStatus()) : r;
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
        for (String name : named(request, snapshot.secrets())) {
            String value = ApiSecrets.readVariable(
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
     * The secrets a request names, in the order met. EVERY place a
     * {@code {{name}}} can be typed is read, switched-off rows and a body
     * the method would not send included: what is sent is decided in
     * {@link ApiClient#build}, and a list kept in step with it by hand
     * would one day leave a secret unresolved and on the wire as
     * {@code {{name}}}. The Auth field is read only while auth is on,
     * because its text is not on screen otherwise.
     */
    public static List<String> named(Request request, Set<String> secrets) {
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
            MOVE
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
    }

    /**
     * Off the EDT: applies one environment's changes. Every value a rename
     * carries is read first, every slot being left is emptied second, and
     * only then is anything written, so {@code a} and {@code b} can swap
     * names, and a new {@code a} can replace a deleted one, in one batch.
     */
    public static void run(File workspaceDir, String environmentId, List<Op> ops) {
        Map<Op, String> carried = new LinkedHashMap<>();
        for (Op op : ops) {
            if (op.kind() == Op.Kind.MOVE) {
                carried.put(op, ApiSecrets.readVariable(slot(workspaceDir, environmentId, op.name())));
            }
        }
        for (Op op : ops) {
            if (op.kind() != Op.Kind.SAVE) {
                ApiSecrets.deleteVariable(slot(workspaceDir, environmentId, op.name()));
            }
        }
        for (Op op : ops) {
            if (op.kind() == Op.Kind.SAVE) {
                ApiSecrets.saveVariable(slot(workspaceDir, environmentId, op.name()), op.value());
            } else if (op.kind() == Op.Kind.MOVE) {
                ApiSecrets.saveVariable(slot(workspaceDir, environmentId, op.to()), carried.get(op));
            }
        }
    }

    /**
     * Off the EDT: the values of the named secrets, for the Variables dialog
     * when the user asks to SEE them or makes one plain. The other reader is
     * {@link #resolve}, for a send. There is no third.
     */
    public static Map<String, String> read(File workspaceDir, String environmentId, List<String> names) {
        Map<String, String> values = new LinkedHashMap<>();
        for (String name : names) {
            values.put(name, ApiSecrets.readVariable(slot(workspaceDir, environmentId, name)));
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
