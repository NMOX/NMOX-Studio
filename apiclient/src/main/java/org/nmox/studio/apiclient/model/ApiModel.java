package org.nmox.studio.apiclient.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The API Studio data model: a workspace holds collections of saved
 * requests and named environments of variables. Everything here is a
 * plain mutable bean - the UI edits it directly and {@code WorkspaceIO}
 * serializes it to {@code .nmoxapi.json} beside the project.
 */
public final class ApiModel {

    private ApiModel() {
    }

    /** One header or query parameter: a name, a value, and an on/off. */
    public static final class Pair {

        public String name;
        public String value;
        public boolean enabled = true;

        public Pair() {
        }

        public Pair(String name, String value) {
            this.name = name;
            this.value = value;
        }
    }

    /** How a request authenticates. NONE, or a bearer token, or basic. */
    public enum AuthType {
        NONE, BEARER, BASIC
    }

    /** A single assertion run against the response after a request. */
    public static final class Assertion {

        public enum Kind {
            STATUS_IS, TIME_UNDER_MS, BODY_CONTAINS, JSON_HAS_PATH, HEADER_PRESENT
        }

        public Kind kind = Kind.STATUS_IS;
        public String target = "200";

        public Assertion() {
        }

        public Assertion(Kind kind, String target) {
            this.kind = kind;
            this.target = target;
        }
    }

    /**
     * One value a request keeps from its answer, for the requests after it
     * to name as {@code {{name}}}. The row is the author's and is shared;
     * what it keeps is one person's, in memory ({@code KeptValues}).
     */
    public static final class Keep {

        public String name = "";
        /** {@code data.token} in a JSON body, or a header's name. */
        public String from = "";
        public boolean header;
        public boolean enabled = true;

        public Keep() {
        }

        public Keep(String name, String from, boolean header) {
            this.name = name;
            this.from = from;
            this.header = header;
        }

        public Keep copy() {
            Keep k = new Keep(name, from, header);
            k.enabled = enabled;
            return k;
        }

        /** True for a row that says this and is switched on: one nobody has changed since it was made. */
        public boolean says(String name, String from) {
            return enabled && !header && name.equals(this.name) && from.equals(this.from);
        }
    }

    /**
     * One row of a form body ({@code multipart/form-data}): a text, or a
     * file named by its path. The path is as somebody typed or chose it,
     * from the workspace's folder when the file is inside it.
     */
    public static final class Part {

        public String name = "";
        /** The text, or the file's path. */
        public String value = "";
        public boolean enabled = true;
        public boolean file;
        /** The part's own content type, or "" for the usual one. */
        public String type = "";
        /**
         * In-memory only, for the length of one send: the file itself, once
         * the person agreed to where it goes ({@code FormFiles}). Never
         * written, never copied, and without it the row is not sent.
         */
        public java.nio.file.Path onDisk;
        /** Its size when it was looked up; no more than this is sent. */
        public long bytes;

        public Part() {
        }

        public Part(String name, String value, boolean file) {
            this.name = name;
            this.value = value;
            this.file = file;
        }

        /** The row, without the file it stood for in a send. */
        public Part copy() {
            Part copy = new Part(name, value, file);
            copy.enabled = enabled;
            copy.type = type;
            return copy;
        }
    }

    /**
     * How a request asks for an OAuth 2 token: what the Body tab has when it
     * says OAuth 2. The request's own URL is the address that gives the
     * token, and what goes there is made of these ({@code api.OAuth}). The
     * token is kept from the answer by a Keep row, like any other.
     */
    public static final class SignIn {

        /** True: a person signs in in the browser. False: the app asks with its own ID and secret. */
        public boolean browser = true;
        /** The page the browser opens; for a person only. */
        public String address = "";
        public String clientId = "";
        /**
         * The NAME of the variable that holds the client secret, or "". A
         * name and not a value, so the file has nowhere to put a secret.
         */
        public String secretVariable = "";
        public String scope = "";
        /** Where on this machine the browser brings the answer, or "" for any free port. */
        public String redirect = "";

        public SignIn copy() {
            SignIn s = new SignIn();
            s.browser = browser;
            s.address = address;
            s.clientId = clientId;
            s.secretVariable = secretVariable;
            s.scope = scope;
            s.redirect = redirect;
            return s;
        }
    }

    /** A saved request: everything needed to fire it and judge the result. */
    public static final class Request {

        /**
         * Stable identity for the life of this request, minted once on
         * creation and persisted. It is the Keyring key under which the
         * auth secret lives ({@code nmox.api.<id>}) — the {@code
         * authToken} field below is the in-memory working copy and is
         * NEVER serialized to {@code .nmoxapi.json} (v1.97.0, the
         * secrets law the other studios have always honored).
         */
        public String id = java.util.UUID.randomUUID().toString();
        public String name = "New request";
        public String method = "GET";
        public String url = "";
        public final List<Pair> params = new ArrayList<>();
        public final List<Pair> headers = new ArrayList<>();
        public String body = "";
        /** The rows of the form, sent instead of {@link #body} when {@link #sendsForm}. Neither is lost to the other. */
        public final List<Part> form = new ArrayList<>();
        public boolean sendsForm;
        /** The one file that is the whole body when {@link #sendsBodyFile}; its value is the path. */
        public Part bodyFile = new Part("", "", true);
        /** The Body tab's File choice. A form wins over it: a merge can leave both set. */
        public boolean sendsFile;
        /** What the Body tab's OAuth 2 choice holds. */
        public SignIn signIn = new SignIn();
        /** The Body tab's OAuth 2 choice. A form and a file win over it: a merge can leave more than one set. */
        public boolean signsIn;
        /**
         * In-memory only: {@link #body} was made from {@link #signIn} for one
         * send or one copy ({@code api.OAuth.asSent}), and what its variables
         * stand for is percent-encoded as it is filled in.
         */
        public boolean bodyEncoded;
        /** In-memory only, beside {@link #bodyEncoded}: the headers somebody wrote, before the made body's own. */
        public List<Pair> headersWritten;
        public AuthType authType = AuthType.NONE;
        /** In-memory only — the real secret lives in the OS keychain via
         *  {@code ApiSecrets}, keyed by {@link #id}. Never written to disk. */
        public String authToken = "";  // bearer token, or "user:password" for basic
        /**
         * In-memory only (3.4): the auth type a NEWER NMOX Studio wrote for
         * this request, which this version cannot model ({@link #authType}
         * reads NONE meanwhile). Non-null means Send refuses — the request
         * must not go out without the authentication its author chose — and
         * the workspace is bound read-only, so no save turns it into NONE.
         */
        public String foreignAuthType;
        public final List<Assertion> tests = new ArrayList<>();
        public final List<Keep> keeps = new ArrayList<>();

        /** True when the body is {@link #body}, and neither the form nor a file nor a sign-in still to be made into one. */
        public boolean sendsText() {
            return !sendsForm && !sendsFile && (!signsIn || bodyEncoded);
        }

        /** True when the body is a request for an OAuth 2 token. */
        public boolean sendsSignIn() {
            return signsIn && !sendsForm && !sendsFile;
        }

        /** True when the body is the one file, whether or not one is chosen. */
        public boolean sendsBodyFile() {
            return sendsFile && !sendsForm;
        }

        /**
         * A deep copy for the duplicate-and-tweak workflow: every field
         * the user authored, under a FRESH id — the id is a keychain
         * key, and two requests must never share one. The in-memory
         * authToken rides along; persisting it under the new id is the
         * caller's job (a keyring write does not belong in the model).
         */
        public static Request duplicate(Request src) {
            Request copy = new Request();
            copy.name = src.name + " (copy)";
            copy.method = src.method;
            copy.url = src.url;
            for (Pair p : src.params) {
                Pair q = new Pair(p.name, p.value);
                q.enabled = p.enabled;
                copy.params.add(q);
            }
            for (Pair p : src.headers) {
                Pair q = new Pair(p.name, p.value);
                q.enabled = p.enabled;
                copy.headers.add(q);
            }
            copy.body = src.body;
            for (Part p : src.form) {
                copy.form.add(p.copy());
            }
            copy.sendsForm = src.sendsForm;
            copy.bodyFile = src.bodyFile.copy();
            copy.sendsFile = src.sendsFile;
            copy.signIn = src.signIn.copy();
            copy.signsIn = src.signsIn;
            copy.bodyEncoded = src.bodyEncoded;
            copy.headersWritten = src.headersWritten;
            copy.authType = src.authType;
            copy.foreignAuthType = src.foreignAuthType;
            copy.authToken = src.authToken;
            for (Assertion a : src.tests) {
                copy.tests.add(new Assertion(a.kind, a.target));
            }
            for (Keep k : src.keeps) {
                copy.keeps.add(k.copy());
            }
            return copy;
        }

        /**
         * The request as it is at this moment, under its OWN id and name:
         * what a send works from. The model object is edited on the EDT
         * while a send's worker runs, so a worker that read it twice could
         * ask about one URL and dial another; it reads this copy, taken
         * once on the EDT, and nothing else.
         */
        public static Request snapshot(Request src) {
            Request copy = duplicate(src);
            copy.id = src.id;
            copy.name = src.name;
            return copy;
        }
    }

    /** A named group of requests - Postman's "collection". */
    public static final class Collection {

        public String name = "New collection";
        public final List<Request> requests = new ArrayList<>();
    }

    /**
     * A named set of variables; {@code {{var}}} resolves against the active one.
     *
     * <p>A variable is either plain or secret, never both. A plain one is a
     * name and a value in {@link #variables}, written whole to the committable
     * {@code .nmoxapi.json}. A SECRET one is only a name here, in
     * {@link #secrets}: its value lives in the OS keychain and is fetched for
     * the length of one send. The model has nowhere to put a secret's value,
     * so nothing that reads the model (the file, the history, Copy curl, the
     * {@code .http} export) can write one.
     */
    public static final class Environment {

        /**
         * Stable identity, and half of the keychain slot a secret variable's
         * value is filed under (the other half is where the workspace is on
         * this machine: see {@code SecretVariables.slot}). It is not the
         * name, so renaming an environment, here or by a teammate, neither
         * strands the values nor hands them to the next environment that
         * takes the old name. Written to the file only once the environment
         * has a secret: until then nothing is keyed by it.
         */
        public String id = java.util.UUID.randomUUID().toString();
        public String name = "New environment";
        public final Map<String, String> variables = new LinkedHashMap<>();
        /** The names of the secret variables, in the order they were made. */
        public final java.util.Set<String> secrets = new java.util.LinkedHashSet<>();

        /** True when the name is one of this environment's variables, plain or secret. */
        public boolean has(String name) {
            return variables.containsKey(name) || secrets.contains(name);
        }

    }

    /** The persisted root: collections, environments, and the active one. */
    public static final class Workspace {

        public final List<Collection> collections = new ArrayList<>();
        public final List<Environment> environments = new ArrayList<>();
        /** Send history, newest first (v1.197.0) — see {@link SendHistory}. */
        public final List<SendHistory.Entry> history = new ArrayList<>();
        public String activeEnvironment = "";
        /**
         * One person's state, like the history: the names of the plain
         * variables this person has already been told look like credentials.
         * The notice is said once per name, not once per launch, so a
         * variable left plain on purpose ({@code auth_url}) is not raised
         * again every time the window opens.
         */
        public final java.util.Set<String> credentialsSaid = new java.util.LinkedHashSet<>();
        /**
         * Set by the parse, never written: the file has secret variables
         * but did not say version 2, or an environment that has them came
         * without the id its values are filed under. A git merge yields
         * both (one side's {@code "version": 1} with the other side's
         * {@code "secrets"}). The window writes the file back once, so an
         * older release binds it read-only instead of dropping the names,
         * and the id this load minted is the one the next load reads.
         * A file with a form that does not say version 3 is written back
         * for the same reason.
         */
        public boolean rewriteSecrets;

        public Environment active() {
            for (Environment e : environments) {
                if (e.name.equals(activeEnvironment)) {
                    return e;
                }
            }
            return null;
        }

        /**
         * A first-run workspace: one collection, one request, one
         * environment — named by its caller.
         *
         * <p>The names are PARAMETERS because a first-run workspace is chrome
         * until the moment the user edits it, and a model has no business
         * holding chrome: a German walk found this one reading My API /
         * Health check / Local in a fully translated build. The core returns
         * data, the consumer renders it (the v2.101.0 rule).
         *
         * <p>{@code base_url} is NOT translated and never should be: it is an
         * identifier the user types inside {@code {{…}}}, not prose. The
         * environment's name and {@code activeEnvironment} move together
         * because the active one is resolved by name.
         */
        public static Workspace starter(String collectionName, String requestName,
                String environmentName) {
            Workspace w = new Workspace();
            Collection c = new Collection();
            c.name = collectionName;
            Request r = new Request();
            r.name = requestName;
            r.url = "{{base_url}}/health";
            r.tests.add(new Assertion(Assertion.Kind.STATUS_IS, "200"));
            c.requests.add(r);
            w.collections.add(c);
            Environment local = new Environment();
            local.name = environmentName;
            local.variables.put("base_url", "http://localhost:3000");
            w.environments.add(local);
            w.activeEnvironment = environmentName;
            return w;
        }
    }
}
