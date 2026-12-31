package org.nmox.studio.apiclient.api;

import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.SecretRedaction.Disclosable;
import org.nmox.studio.apiclient.api.SecretVariables.Resolved;
import org.nmox.studio.apiclient.api.SecretVariables.Snapshot;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.nmox.studio.apiclient.model.SendHistory;
import org.nmox.studio.core.util.PersonalState;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The census: a secret variable's value is in the keychain and, for the
 * length of one send, on the wire. Nowhere else.
 *
 * <p>Two populations, both read off what was BUILT, so that a class
 * written next year is in them before anyone remembers this test:
 * <ol>
 * <li><b>Every text made from the model</b>: each static method of the
 *     {@code api} and {@code model} packages that returns a String, or
 *     writes under a folder, from a request, a collection, a workspace, an
 *     environment, a response, a history row or a variable map. Found by
 *     reflection. Each must be in {@link #PROBES}: run on the fixture and
 *     its output searched for the marker, or excused with a reason.</li>
 * <li><b>Every method that reads a value</b>: from the compiled classes of
 *     the WHOLE module, each method whose bytecode calls a value accessor
 *     ({@link #ACCESSORS}: the keychain doors, the resolved map, an
 *     environment's variables, the value components of the records that
 *     carry one). Each is a row in {@link #READERS} with the reason its
 *     output cannot leave the machine, and a caller that is not a row
 *     fails the build.
 *
 *     <p>The first cut counted five literal strings in the source. A
 *     review added a {@code ui/DebugDump.java} that read every secret
 *     through the public {@code ApiSecrets.read(SecretVariables.slot(..))}
 *     and the count stayed green: the count was of spellings, and that
 *     spelling was not one of them. The bytecode has no spellings. It is
 *     read with {@code javap} (the JDK's own disassembler, through {@code
 *     ToolProvider}), not with a pattern over source.
 *
 *     <p>A second review got four more classes past that scan, and each
 *     is a fixture here now ({@link #theScanSeesTheSecondReviewsPlants}):
 *     a row was keyed by a class's simple name and a method's name, so
 *     the same two names in another package, a new overload and a new
 *     lambda all rode a listed row; a lookup by reflection named its
 *     accessor in a string; and the keyring could be reached without
 *     {@code ApiSecrets}. Rows carry the package, the descriptor and the
 *     number of call sites ({@link ValueReaders}); reflection, and any
 *     mention of the keyring outside its one class, fail outright.
 *
 *     <p><b>The limit, stated:</b> a caller scan sees calls. A method
 *     that is HANDED a value as a parameter calls no accessor and is no
 *     row; what fails is the method that fetched the value to hand over.
 *     See {@link #READERS}.</li>
 * </ol>
 * The fixture is not hand-built with the value "left out": the value goes
 * in the way a user's does, through an import, through the Variables
 * dialog's plan, and through a real send against an in-JVM server, and
 * only then is everything serialized and searched. The keychain is the
 * in-memory one.
 */
class SecretNeverLeaksCensusTest {

    /** Unmistakable, and safe to search for raw and URL-encoded. */
    private static final String IMPORTED = "MARKER-9a41c7-imported";
    private static final String MARKED = "MARKER-2be8f0-marked";
    private static final List<String> MARKERS = List.of(IMPORTED, MARKED);

    private static final Path MAIN = Path.of("src", "main", "java", "org", "nmox", "studio", "apiclient");
    private static final Path CLASSES = Path.of("target", "classes");
    private static final String MODULE = "org/nmox/studio/apiclient/";

    /** The model types a text can be made from. */
    private static final Set<Class<?>> MODEL = Set.of(Request.class, Collection.class, Workspace.class,
            Environment.class, ApiResponse.class, SendHistory.Entry.class, Map.class, Resolved.class,
            Snapshot.class, Disclosable.class);

    /** What the probes run on: built by {@link #fixture}. */
    private record Fixture(File dir, Workspace workspace, Environment env, Request request,
            ApiResponse response, Resolved resolved) {

        Disclosable disclosable() {
            return resolved.redaction(request).disclosable(response);
        }
    }

    /** One classified method: its output for the fixture, or why it has none worth searching. */
    private record Probe(Function<Fixture, String> output, String excuse) {

        static Probe run(Function<Fixture, String> output) {
            return new Probe(output, null);
        }

        static Probe excused(String why) {
            return new Probe(null, why);
        }
    }

    /** The request with a form that names every secret the fixture has, in a name and in a text. */
    private static Request withForm(Request request) {
        Request r = Request.snapshot(request);
        r.sendsForm = true;
        for (String name : List.of("api_key", "marked")) {
            r.form.add(new org.nmox.studio.apiclient.model.ApiModel.Part("f{{" + name + "}}", "v{{" + name + "}}", false));
        }
        r.form.add(new org.nmox.studio.apiclient.model.ApiModel.Part("photo", "a.png", true));
        return r;
    }

    private static final Map<String, Probe> PROBES = new TreeMap<>();

    static {
        // ---- the committable file, and one person's state ----
        PROBES.put("WorkspaceIO.sent(Request)", Probe.run(f -> WorkspaceIO.sent(f.request())));
        PROBES.put("WorkspaceIO.toJson(Workspace)", Probe.run(f -> WorkspaceIO.toJson(f.workspace())));
        PROBES.put("WorkspaceIO.personalJson(Workspace)", Probe.run(f -> WorkspaceIO.personalJson(f.workspace())));
        PROBES.put("WorkspaceIO.save(File,Workspace)", Probe.run(f -> {
            try {
                WorkspaceIO.save(f.dir(), f.workspace());
                WorkspaceIO.save(f.dir(), f.workspace()); // twice: a .bak or a temp file would show now
                return everythingUnder(f.dir().toPath());
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }));
        // ---- the copies and the export: given what the window gives them ----
        PROBES.put("CurlCodec.render(Request,Map)", Probe.run(f ->
                CurlCodec.render(f.request(), Snapshot.of(f.dir(), f.env()).plain())));
        PROBES.put("FetchCodec.render(Request,Map)", Probe.run(f ->
                FetchCodec.render(f.request(), Snapshot.of(f.dir(), f.env()).plain())));
        PROBES.put("HttpFileCodec.render(Collection)", Probe.run(f ->
                HttpFileCodec.render(f.workspace().collections.get(0))));
        PROBES.put("KeptValues.notYet(Request,Map,Set)", Probe.run(f -> KeptValues.notYet(f.request(),
                f.env().secrets.stream().collect(java.util.stream.Collectors.toMap(n -> n, n -> "Log in")),
                Set.of())));
        PROBES.put("FormBody.written(Request)", Probe.run(f -> FormBody.written(withForm(f.request()))));
        PROBES.put("FormFiles.absolute(Request,File)", Probe.run(f -> CurlCodec.render(
                FormFiles.absolute(withForm(f.request()), f.dir()), Snapshot.of(f.dir(), f.env()).plain())));
        PROBES.put("FormFiles.find(Request,File)", Probe.excused(
                "looks for the files a form names; what it returns holds a row and a path, and a path is never filled in"));
        PROBES.put("FormFiles.attach(Request,File,List)", Probe.excused(
                "gives each row its file; what it returns is a refusal that names a row and a path as they are written"));
        PROBES.put("CurlCodec.leftOut(Request,Map)", Probe.run(f -> {
            Request r = withForm(f.request());
            r.form.forEach(p -> p.name += "="); // a name curl cannot write, so each is in the text
            return CurlCodec.leftOut(r, Snapshot.of(f.dir(), f.env()).plain());
        }));
        PROBES.put("ApiClient.appendParamsForCopy(String,List,Map)", Probe.run(f ->
                ApiClient.appendParamsForCopy(f.request().url, f.request().params,
                        Snapshot.of(f.dir(), f.env()).plain())));
        // ---- what Explain sends to an AI service: the response a server echoed both values into ----
        PROBES.put("ResponseDisclosure.body(String,String,Disclosable)", Probe.run(f ->
                ResponseDisclosure.body(f.request().method, f.request().url, f.disclosable())));
        PROBES.put("ResponseDisclosure.included(String,String,Disclosable)", Probe.run(f ->
                ResponseDisclosure.included(f.request().method, f.request().url, f.disclosable())));
        PROBES.put("ResponseDisclosure.body(String,String,ApiResponse)", Probe.run(f ->
                ResponseDisclosure.body(f.request().method, f.request().url, f.disclosable().response())));
        // ---- excused, in writing ----
        PROBES.put("SecretLedger.record(File,String,Collection,Map,Collection,Collection)", Probe.excused(
                "an edit's half of the ledger: NAMES, and a map of old NAME to new NAME; writes the ledger, which is searched for"
                + " the values on its own (noSerializerHoldsAValue)"));
        PROBES.put("SecretLedger.restoreHosts(File,String,Map)", Probe.excused(
                "puts back where a name had been sent after a refused write: NAMES to origins, into the same ledger"));
        PROBES.put("Variables.resolve(String,Map)", Probe.excused(
                "the resolver: its output holds what its map holds. Who may hand it a secret's value is the"
                + " readers census below"));
        PROBES.put("ApiClient.appendParams(String,List,Map)", Probe.excused(
                "builds the URL a send puts on the wire; returned to build() and resolvedUrl() and to nothing"
                + " that keeps it"));
        PROBES.put("ApiClient.resolvedUrl(Request,Map)", Probe.excused(
                "the URL a send dials, for the host question and the redirect verdict: read for its host, and"
                + " shown only after SecretRedaction.text (the window's send)"));
        PROBES.put("ApiClient.redirectTarget(String,ApiResponse)", Probe.excused(
                "a Location header resolved against the URL that was asked; the window shows it only after"
                + " SecretRedaction.text, because a server can put a key in it"));
        PROBES.put("ApiClient.unlistedHeader(Request,Map)", Probe.excused(
                "the NAME of a header the request sets, for the redirect verdict's sentence. A header name built"
                + " from a secret variable never gets this far (refused before the send:"
                + " SecretPlaceWindowTest.aSecretInAHeaderNameIsRefused), and the window shows it only after"
                + " SecretRedaction.text"));
        PROBES.put("Variables.resolveEncoded(String,Map,UnaryOperator)", Probe.excused(
                "the resolver, for a body whose values are percent-encoded as they are filled in: its output holds"
                + " what its map holds, like resolve"));
        PROBES.put("ApiClient.text(Request,Map)", Probe.excused(
                "the text body a send puts on the wire: read by build(), by the codecs with the PLAIN variables"
                + " (probed above), and by SecretRedaction to know what to look for"));
        PROBES.put("OAuth.keeps(Request)", Probe.excused("returns the NAME a sign-in keeps its token as"));
        PROBES.put("BaseUrlOffer.keyFor(Environment)", Probe.excused("returns a variable's NAME"));
        PROBES.put("BaseUrlOffer.shouldOffer(List,File,Workspace,Set)", Probe.excused(
                "decides whether to offer a running server's URL: reads variable NAMES and plain base URLs,"
                + " compares the folder, writes nothing"));
        PROBES.put("Snapshot.of(File,Environment)", Probe.excused(
                "copies an environment's PLAIN variables and its secrets' NAMES for a worker thread; the"
                + " folder is carried, not written to"));
    }

    // ---- population 2: what counts as reading a value, and who may ----

    /**
     * The accessors, as the bytecode names them ({@code owner.member}): a
     * method that calls one of these, or reads one of these fields, can
     * hold a secret variable's value in its hands.
     */
    private static final Set<String> ACCESSORS = Set.of(
            // the keychain's doors
            "org/netbeans/api/keyring/Keyring.read",
            "org/nmox/studio/core/secrets/SecretStore.read",
            "org/nmox/studio/core/secrets/SecretStore.readText",
            "org/nmox/studio/core/secrets/SecretStore.readKeychain",
            "org/nmox/studio/core/secrets/SecretStore.readMemory",
            MODULE + "api/ApiSecrets.fetch",
            MODULE + "api/ApiSecrets.read",
            MODULE + "api/ApiSecrets.readVariable",
            MODULE + "api/ApiSecrets.readToken",
            MODULE + "api/ApiSecrets.adoptLegacyToken",
            // what a send puts on the wire, made from a map of values: a method that is HANDED the values
            // (a parameter is not a call the scan can see) still has to come here to use them as a request
            MODULE + "api/ApiClient.build",
            MODULE + "api/ApiClient.resolvedUrl",
            // the two readers above them, and what a send resolved
            MODULE + "api/SecretVariables.resolve",
            MODULE + "api/SecretVariables.read",
            MODULE + "api/SecretVariables$Resolved.vars",
            MODULE + "api/SecretVariables$Resolved.secretValues",
            // an edit on its way to the keychain
            MODULE + "api/SecretVariables$Op.value",
            MODULE + "api/SecretVariables$Pending.overwritten",
            MODULE + "api/VariableEdits$Plan.plain",
            MODULE + "api/VariableEdits$Row.value",
            MODULE + "api/VariableEdits$Row.loaded",
            // an import on its way to the keychain
            MODULE + "api/ImportMerge$Outcome.secretValues",
            MODULE + "api/PostmanCodec$ImportedEnvironment.values",
            MODULE + "api/PostmanCodec$Imported.variables",
            MODULE + "api/HttpFileCodec$Imported.variables",
            MODULE + "api/InsomniaCodec$Imported.variables",
            MODULE + "api/OpenApiCodec$Imported.variables",
            // an environment's variables: plain by the model's rule, and where a value is while it is being made plain
            MODULE + "model/ApiModel$Environment.variables");

    private static final String TO_MERGE = "hands the import's variables to applyCollectionImport, which gives them"
            + " to ImportMerge: a credential-named one goes to the keychain, the rest into the plain map";
    private static final String NAMES_ONLY = "reads variable NAMES (keySet, containsKey, size); no value leaves it";

    /** One classified reader: how many call sites of the accessor it holds, and why what they read goes no further. */
    private record Reader(int sites, String why) {
    }

    /**
     * {@code caller -> accessor}: every method of the module that reads a
     * value, how many times, and why what it reads goes no further than
     * the keychain, the wire or the screen of the person whose value it is.
     *
     * <p>The caller is spelled as the bytecode spells it, from the
     * module's root: package, class, method and descriptor. The first key
     * was {@code SecretVariables.resolve}, and a review hid a planted
     * {@code ui/SecretVariables.resolve} behind the listed {@code api} one,
     * and noted that a new overload, or a new lambda inside a listed
     * method, rode the old row. So an overload is its own row, a lambda's
     * reads count for the method it is written in, and the number of call
     * sites is part of the row: a new read in a listed method fails until
     * somebody has looked at where its value goes.
     *
     * <p><b>What this scan cannot see, stated:</b> a method that is HANDED
     * a value. {@code log(Map<String, String> vars)} calls no accessor;
     * its caller does, and the caller is what fails here (its count
     * changes, or it is a new row). A value that has already reached a
     * listed reader can be passed on from there without a new row if the
     * passing adds no accessor call: the row's reason is a reviewer's
     * statement about that method's body, and a change to the body is
     * theirs to read. {@code ApiClient.build} and {@code resolvedUrl},
     * which turn a map of values into what goes on the wire, are counted
     * as accessors for that reason. Reflection and a second door to the
     * keychain are closed outright ({@link #noReflectionAndOneKeychainClass}).
     * A record's generated {@code toString} prints its components: the
     * records that carry a value write their own
     * ({@link #noValueCarrierPrintsItself}; what each prints instead is
     * {@code SecretVariablesTest.toStringNeverPrintsAValue}).
     */
    private static final Map<String, Reader> READERS = new TreeMap<>();

    private static final String M = "L" + MODULE;

    private static void row(String caller, String accessor, int sites, String why) {
        READERS.put(caller + " -> " + accessor, new Reader(sites, why));
    }

    private static final String REQUEST = M + "model/ApiModel$Request;";
    private static final String ENVIRONMENT = M + "model/ApiModel$Environment;";
    private static final String RESOLVED = M + "api/SecretVariables$Resolved;";
    private static final String PENDING = M + "api/SecretVariables$Pending;";
    private static final String STRING = "Ljava/lang/String;";
    private static final String KEYRING_READ = "org/nmox/studio/core/secrets/SecretStore.readText";
    private static final String VARIABLES = "model/ApiModel$Environment.variables";
    private static final String WINDOW = "ui/ApiClientTopComponent.";
    private static final String IMPORTS = "ui/ImportExport.";
    private static final String SEND = "ui/SendPath.";
    private static final String ENVIRONMENTS = "ui/Environments.";
    private static final String OFFERS = "ui/ServingOffers.";

    static {
        // ---- the keychain's doors ----
        row("api/ApiSecrets.fetch(" + STRING + ")" + STRING, KEYRING_READ, 1,
                "THE read: the only call to the keychain for this studio (core's SecretStore, which asks the platform). Returns to the four doors below");
        row("api/ApiSecrets.read(" + STRING + ")" + STRING, "api/ApiSecrets.fetch", 1,
                "what an older release kept under a request's bare id; refuses an id that names a variable's or"
                + " a workspace's slot, so it cannot return either (ApiSecretsTest)");
        row("api/ApiSecrets.readVariable(" + STRING + ")" + STRING, "api/ApiSecrets.fetch", 1,
                "a secret variable's value; its callers are the SecretVariables rows below");
        row("api/ApiSecrets.readToken(Ljava/io/File;" + STRING + ")" + STRING, "api/ApiSecrets.fetch", 1,
                "a request's Auth-tab token from THIS workspace folder's own slot; never the bare-id slot");
        row("api/ApiSecrets.adoptLegacyToken(Ljava/io/File;" + STRING + ")" + STRING, "api/ApiSecrets.fetch", 1,
                "COPIES an older release's token to this workspace's slot: one read, one store, and the bare-id"
                + " slot is left as it was (ApiSecretsTest.anOlderTokenIsAdopted). Keychain to keychain");
        row("api/ApiSecrets.holds(" + STRING + ")Z", "api/ApiSecrets.fetch", 1,
                "THE yes-or-no: reads a slot, compares it with nothing and returns a boolean. The platform keyring"
                + " has no exists-query, so this is the one place a value is read to learn only that there is"
                + " one; it is private, and its two doors (holdsToken, holdsOlderToken) pick the slot and return"
                + " the same boolean (ApiSecretsTest.holdsIsAYesOrANo)");
        row(WINDOW + "hydrateAuthNow(" + REQUEST + "Ljava/io/File;)" + STRING, "api/ApiSecrets.readToken", 1,
                "a request's own token, from THIS folder's slot, into its own Auth field, off the EDT: the"
                + " selection, a Copy or Duplicate the user asked for, and a Send (before its question, so the"
                + " variables the token names are asked about; LazyHydrationGateTest)");
        row(WINDOW + "adoptOlderToken(" + REQUEST + "Ljava/io/File;)" + STRING, "api/ApiSecrets.adoptLegacyToken", 1,
                "the bare-id slot's VALUE, read in this ONE place: a Send the person said yes to"
                + " (SecretHostQuestionWindowTest.aReusedRequestIdElsewhereIsAskedAndReadsNothing). It goes to"
                + " this workspace's slot, the request's own Auth field and that send");
        row("api/SavedTokens.store(Ljava/io/File;" + STRING + STRING + STRING + ")" + M + "api/SavedTokens$Result;",
                "api/ApiSecrets.readToken", 2,
                "compares the slot with the token the person typed: before, to know whether it is another value (the"
                + " old one's approvals end then); after, to know the keychain kept it. An enum comes back");
        row("api/SavedTokens.copy(Ljava/io/File;" + STRING + STRING + STRING + ")V", "api/ApiSecrets.readToken", 1,
                "Duplicate: compares the original's slot with the token being copied, so approvals go only with"
                + " the value they are for");
        // ---- the readers of a variable's slot ----
        row("api/CollectionRun.copy(L" + MODULE + "model/ApiModel$Environment;)L" + MODULE + "model/ApiModel$Environment;",
                "model/ApiModel$Environment.variables", 2,
                "a run: its own copy of the environment, in memory while it goes on, handed to dispatch and to nothing"
                        + " else. A secret is a name in it, as in the model");
        row("api/SecretVariables.resolve(" + M + "api/SecretVariables$Snapshot;" + REQUEST + ")" + RESOLVED,
                "api/ApiSecrets.readVariable", 1,
                "a send: the values of the secrets this one request names, into Resolved, for this one send");
        row("api/SecretVariables.read(Ljava/io/File;" + STRING + "Ljava/util/List;)Ljava/util/Map;",
                "api/ApiSecrets.readVariable", 1,
                "the Variables dialog, when the user asks to SEE values or makes one plain");
        row("api/SecretVariables.store(Ljava/io/File;" + STRING + "Ljava/util/List;)" + PENDING,
                "api/ApiSecrets.readVariable", 2,
                "once for each name whose slot the edit moves or writes over: to write a renamed one under its new"
                + " name, to know whether a retyped one is another value, and to keep in Pending what a refused"
                + " write puts back; and once to know the keychain kept what was written");
        row("api/SecretVariables.discard(" + PENDING + ")Ljava/util/List;", "api/ApiSecrets.readVariable", 1,
                "reads a slot back after deleting it, to know the delete took: compared with empty, returned"
                + " as the NAMES that are gone");
        row(SEND + "dispatch(L" + MODULE + "model/ApiModel$Request;L" + MODULE + "model/ApiModel$Environment;L"
                        + MODULE + "ui/SendPath$Landing;)V", "api/SecretVariables.resolve", 1,
                "Send, on the send worker, after every refusal that needs no value and after the host question");
        row(ENVIRONMENTS + "secretReader(" + ENVIRONMENT + ")Ljava/util/function/BiConsumer;", "api/SecretVariables.read", 1,
                "the Variables dialog's reader: off the EDT, answered into the dialog's own rows");
        // ---- what a send resolved ----
        row("api/ApiClient.follow(" + REQUEST + RESOLVED + M + "api/CookieJar;)" + M + "api/ApiClient$Outcome;",
                "api/SecretVariables$Resolved.vars", 1,
                "the send itself: the values go on the wire, to the origin the user approved, and on from there"
                + " only by the redirect rule (RedirectCarriesSecretsTest)");
        row("api/ApiClient.follow(" + REQUEST + RESOLVED + M + "api/CookieJar;)" + M + "api/ApiClient$Outcome;",
                "api/ApiClient.resolvedUrl", 1, "the URL the first hop dials");
        row("api/ApiClient.follow(" + REQUEST + RESOLVED + M + "api/CookieJar;)" + M + "api/ApiClient$Outcome;",
                "api/ApiClient.build", 1,
                "one wire request per hop, to the URL the rule allowed; sent, never kept");
        row("api/ApiClient.build(" + REQUEST + "Ljava/util/Map;)Ljava/net/http/HttpRequest;",
                "api/ApiClient.build", 1, "the public door to the same builder, for the first hop's URL");
        row("api/ApiClient.build(" + REQUEST + "Ljava/util/Map;)Ljava/net/http/HttpRequest;",
                "api/ApiClient.resolvedUrl", 1, "that URL. Callers of this door are rows themselves");
        row("api/ApiClient.carriesCredential(" + REQUEST + RESOLVED + STRING + ")Z",
                "api/SecretVariables$Resolved.secretValues", 1,
                "asks only whether the map is empty: a request with any secret is not redirected off its origin");
        row("api/ApiClient.stop(" + REQUEST + RESOLVED + STRING + STRING + "ZI)" + M + "api/ApiClient$Stop;",
                "api/SecretVariables$Resolved.vars", 1,
                "hands the map to unlistedHeader, which resolves each header's NAME to ask whether it is on the"
                + " safe list; an enum comes back");
        row("api/SecretRedaction.sentToken(" + REQUEST + RESOLVED + ")" + STRING,
                "api/SecretVariables$Resolved.vars", 1,
                "the Auth tab's credential as it was sent, to know that one WAS sent and how long it is: what"
                + " makes Explain's default names-only. Returned to SecretRedaction.of and no further");
        row(SEND + "dispatch(L" + MODULE + "model/ApiModel$Request;L" + MODULE + "model/ApiModel$Environment;L"
                        + MODULE + "ui/SendPath$Landing;)V", "api/SecretVariables$Resolved.vars", 3,
                "twice for the credential refusal (a boolean and fixed words come back), once for the URL's origin"
                + " in the row below: the sender takes the Resolved itself");
        row(SEND + "dispatch(L" + MODULE + "model/ApiModel$Request;L" + MODULE + "model/ApiModel$Environment;L"
                        + MODULE + "ui/SendPath$Landing;)V", "api/ApiClient.resolvedUrl", 1,
                "only when the request sends a value kept from an answer: the URL as it will be dialled, read for its"
                + " origin and dropped. A mismatch is refused in fixed words and the variables' names");
        row(SEND + "keptMisplaced(L" + MODULE + "api/SecretVariables$Snapshot;L" + MODULE
                        + "model/ApiModel$Request;Ljava/util/Map;)Ljava/lang/String;", "api/ApiClient.resolvedUrl", 1,
                "a URL with one value kept from an answer in it and every secret a letter: read for its origin and"
                + " dropped. The words that come back have the variable's name");
        row("ui/SecretHosts.refusalAfterKeychain(" + RESOLVED + ")" + STRING, "api/SecretVariables$Resolved.vars", 1,
                "resolves the URL as it will be dialled, to compare its ORIGIN with the one that was approved");
        row("ui/SecretHosts.refusalAfterKeychain(" + RESOLVED + ")" + STRING, "api/ApiClient.resolvedUrl", 2,
                "that URL: read for its origin and dropped. A mismatch is refused in fixed words, and the origin"
                + " a value made is neither shown nor stored (SecretHostQuestionWindowTest.aValueThatMovesTheHostIsRefused)."
                + " The second: the URL with ONE secret's real value, to say which secret's value it was");
        row("ui/SecretHosts.refusalAfterKeychain(" + RESOLVED + ")" + STRING,
                "api/SecretVariables$Resolved.secretValues", 1,
                "each secret's value, one at a time, into that second URL: asked only whether it parses and where"
                + " it goes. The refusal names the VARIABLE (SecretValueInUrlWindowTest)");
        row("ui/SecretHosts.originNow(" + M + "api/SecretVariables$Snapshot;" + REQUEST + ")" + STRING,
                "api/ApiClient.resolvedUrl", 1,
                "a token's home: the URL with a stand-in letter for every secret, reduced to its origin");
        String lineBreak = "ui/SecretHosts.withALineBreak(" + STRING + RESOLVED + "Z)Ljava/util/List;";
        row(lineBreak, "api/SecretVariables$Resolved.vars", 1,
                "resolves one header's text to ask whether it has a line break in it; the text is dropped");
        row(lineBreak, "api/SecretVariables$Resolved.secretValues", 1,
                "asks of each secret in it whether the break is its own: the refusal names the VARIABLE"
                + " (SecretQuestionShapeTest)");
        row("ui/SecretHosts.schemeRefusal()" + STRING, "api/ApiClient.resolvedUrl", 1,
                "the URL with a stand-in letter for every secret, before anything is read: its scheme's own text"
                + " (ws, ftp) is what the refusal quotes");
        row("ui/SecretHosts.refusalBeforeKeychain(" + M + "ui/SecretHosts$Asker;)" + STRING,
                "api/ApiClient.resolvedUrl", 1,
                "the URL with a stand-in letter for every secret: no value has been read yet. Its origin is what"
                + " the question shows");
        row("api/SecretRedaction.of(" + RESOLVED + REQUEST + M + "api/CookieJar$Sent;Ljava/util/Map;)" + M + "api/SecretRedaction;",
                "api/SecretVariables$Resolved.secretValues", 1,
                "builds what to take OUT of any text: this is the redaction");
        row("api/SecretRedaction.wireForms(" + REQUEST + RESOLVED + "Ljava/util/Map;)V",
                "api/SecretVariables$Resolved.secretValues", 1,
                "the secrets' names, to find the request fields that used one");
        row("api/SecretRedaction.wireForms(" + REQUEST + RESOLVED + "Ljava/util/Map;)V",
                "api/SecretVariables$Resolved.vars", 1,
                "resolves each field as it went on the wire, to take that text out of what Explain is given");
        row("api/SecretRedaction.tokenForms(" + REQUEST + RESOLVED + "Ljava/util/Map;)V",
                "api/SecretVariables$Resolved.secretValues", 1,
                "asks whether the Auth field named a secret variable (then wireForms has it already)");
        row("api/SecretRedaction.tokenForms(" + REQUEST + RESOLVED + "Ljava/util/Map;)V",
                "api/SecretVariables$Resolved.vars", 1,
                "resolves a typed Auth-tab token as it went on the wire, to take it out of what Explain is given");
        // ---- an edit on its way to the keychain ----
        row("api/SecretVariables.store(Ljava/io/File;" + STRING + "Ljava/util/List;)" + PENDING,
                "api/SecretVariables$Op.value", 3,
                "writes it to the keychain; twice more it only asks whether there is one. The only reader of an"
                + " Op's value");
        row("api/SecretVariables.undo(" + PENDING + ")V", "api/SecretVariables$Pending.overwritten", 1,
                "puts a value back in the keychain slot it came from");
        row("api/SecretVariables.storedAnyway(" + PENDING + "Z)Ljava/util/List;",
                "api/SecretVariables$Pending.overwritten", 1,
                "reads the NAMES (keySet) for the words a not-written edit says");
        row("api/VariableEdits.plan(" + ENVIRONMENT + "Ljava/util/List;)" + M + "api/VariableEdits$Plan;",
                "api/VariableEdits$Row.value", 8,
                "the dialog's OK: a secret row's value becomes an Op for the keychain, a plain row's goes into"
                + " the plain map, by the user's own tick");
        row("api/VariableEdits.plan(" + ENVIRONMENT + "Ljava/util/List;)" + M + "api/VariableEdits$Plan;",
                "api/VariableEdits$Row.loaded", 3,
                "compares with what the keychain held, to skip a save of an unchanged value; and asks whether it was"
                + " ever shown and held anything, to know that an empty one was emptied by the person");
        row("api/VariableEdits.apply(" + ENVIRONMENT + M + "api/VariableEdits$Plan;)V", "api/VariableEdits$Plan.plain", 1,
                "the plain variables into the model; a value is in this map only because the user made it plain");
        row("ui/VariablesPanel.unmark(" + M + "api/VariableEdits$Row;)V", "api/VariableEdits$Row.value", 1,
                "Secret unticked on a row whose value is already on screen or was typed: it stays in the row");
        row("ui/VariablesTableModel.getValueAt(II)Ljava/lang/Object;", "api/VariableEdits$Row.value", 2,
                "the dialog's Value cell: a secret's is drawn masked unless the user chose Show secret values");
        row("ui/VariablesTableModel.setValueAt(Ljava/lang/Object;II)V", "api/VariableEdits$Row.loaded", 1,
                "asks whether the value was ever shown (null or not): an empty commit over one that was not is no edit");
        // ---- an import on its way to the keychain ----
        row(IMPORTS + "applyEnvironmentImport(" + M + "api/PostmanCodec$ImportedEnvironment;)V",
                "api/PostmanCodec$ImportedEnvironment.values", 2,
                "hands a Postman environment's values to ImportMerge (credential-named and marked ones go to"
                + " the keychain), and asks which names those are to refuse a read-only workspace");
        row(IMPORTS + "importPostmanFrom(Ljava/io/File;)V", "api/PostmanCodec$Imported.variables", 1, TO_MERGE);
        row(IMPORTS + "applyHttpImport(Ljava/io/File;" + M + "api/HttpFileCodec$Imported;)V",
                "api/HttpFileCodec$Imported.variables", 1, TO_MERGE);
        row(IMPORTS + "importInsomniaFrom(Ljava/io/File;)V", "api/InsomniaCodec$Imported.variables", 1, TO_MERGE);
        row(IMPORTS + "importOpenApiFrom(Ljava/io/File;)V", "api/OpenApiCodec$Imported.variables", 1, TO_MERGE);
        // ---- an environment's plain variables ----
        row("api/WorkspaceIO.toJson(" + M + "model/ApiModel$Workspace;)" + STRING, VARIABLES, 1,
                "writes the PLAIN variables to the committable file, which is what plain means; probed above"
                + " for the two markers");
        row("api/WorkspaceIO.environment(Lorg/json/JSONObject;)" + ENVIRONMENT, VARIABLES, 2,
                "parse: fills the plain map from the file, and asks of each listed secret whether a plain"
                + " variable has its name (containsKey)");
        row("model/ApiModel$Workspace.starter(" + STRING + STRING + STRING + ")" + M + "model/ApiModel$Workspace;",
                VARIABLES, 1, "the starter workspace: puts its sample base_url");
        row("api/SecretVariables$Snapshot.of(Ljava/io/File;" + ENVIRONMENT + ")" + M + "api/SecretVariables$Snapshot;",
                VARIABLES, 1, "copies the plain variables for a worker thread, leaving out any name that is a secret");
        row("api/SecretVariables.plainCredentials(" + M + "model/ApiModel$Workspace;)Ljava/util/List;",
                VARIABLES, 1, NAMES_ONLY);
        row("api/VariableEdits.rows(" + ENVIRONMENT + ")Ljava/util/List;", VARIABLES, 1,
                "the Variables dialog's rows: the plain variables, which the file already shows");
        row("api/VariableEdits.apply(" + ENVIRONMENT + M + "api/VariableEdits$Plan;)V", VARIABLES, 2,
                "the dialog's OK: replaces the plain map");
        row("api/ImportMerge.place(" + M + "model/ApiModel$Workspace;" + ENVIRONMENT + "Ljava/util/Map;Ljava/util/Set;ZZLjava/util/List;)"
                + M + "api/ImportMerge$Outcome;", VARIABLES, 3,
                "an import's PLAIN variables into the plain map; the credential-named ones were routed to"
                + " secretValues first and never reach this put");
        row(SEND + "signInCheck(" + M + "api/SecretVariables$Snapshot;" + M + "model/ApiModel$Request;)"
                + M + "api/OAuth$Checked;", "api/ApiClient.resolvedUrl", 1,
                "the address a sign-in's code goes to, for the question: every secret in it is a stand-in letter");
        row("api/ImportMerge.disputed(" + ENVIRONMENT + "Ljava/util/Map;)Ljava/util/List;", VARIABLES, 1,
                "compares an imported plain value with the one already there; returns the NAMES that differ");
        row("api/BaseUrlOffer.hasBaseUrl(" + ENVIRONMENT + ")Z", VARIABLES, 1, NAMES_ONLY);
        row("api/BaseUrlOffer.keyFor(" + ENVIRONMENT + ")" + STRING, VARIABLES, 1, NAMES_ONLY);
        row(OFFERS + "applyOffer(" + M + "api/BaseUrlOffer$Offer;)V", VARIABLES, 2,
                "puts a running dev server's URL under base_url; reads no value");
        row(ENVIRONMENTS + "applyVariableEdits(" + ENVIRONMENT + M + "api/VariableEdits$Plan;)V", VARIABLES, 1,
                "asks of each name that becomes a secret whether it HAD a plain value (blank or not), to say"
                + " that the file's history may hold it; the value goes into nothing");
        row(ENVIRONMENTS + "deleteEnvironment()V", VARIABLES, 1, "counts them for the delete confirmation");
        row(ENVIRONMENTS + "editPlainCredentials()V", VARIABLES, 1, NAMES_ONLY);
    }

    private boolean was;
    private HttpServer server;

    @BeforeEach
    void start(@TempDir Path personal) throws Exception {
        was = MemoryKeyring.force();
        PersonalState.setBaseForTest(personal);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // a debug endpoint: the request comes straight back, key and all
        server.createContext("/", ex -> {
            String key = ex.getRequestHeaders().getFirst("X-Api-Key");
            byte[] body = ("{\"uri\":\"" + ex.getRequestURI() + "\",\"key\":\"" + key + "\",\"auth\":\""
                    + ex.getRequestHeaders().getFirst("Authorization") + "\"}").getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.getResponseHeaders().set("X-Echo", String.valueOf(key));
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
        PersonalState.setBaseForTest(null);
        MemoryKeyring.restore(was);
    }

    // ---- the fixture: the value arrives the way a user's does ----

    private Fixture fixture(File dir) {
        Workspace w = new Workspace();
        Collection c = new Collection();
        c.name = "Pets";
        Request r = new Request();
        r.name = "List";
        r.method = "POST";
        r.url = "{{base_url}}/pets?key={{api_key}}";
        r.params.add(new Pair("also", "{{client_secret}}"));
        r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));
        r.body = "{\"secret\":\"{{client_secret}}\"}";
        r.authType = AuthType.BASIC;
        r.authToken = "deploy:{{api_key}}";
        c.requests.add(r);
        w.collections.add(c);

        // 1. an import brings api_key: ImportMerge names it, and the window
        //    stores what ImportMerge hands it (store, the write, finish)
        Map<String, String> incoming = new LinkedHashMap<>();
        incoming.put("base_url", "http://127.0.0.1:" + server.getAddress().getPort());
        incoming.put("api_key", IMPORTED);
        ImportMerge.Outcome merged = ImportMerge.variables(w, "Pets", incoming);
        Environment env = merged.target();
        StoredSecrets.written(dir, env.id, merged.ops());
        assertThat(String.join("\n", merged.notes())).as("an import's report names variables, never values")
                .contains("api_key").doesNotContain(IMPORTED);

        // 2. the Variables dialog: client_secret is typed plain, then ticked Secret
        env.variables.put("client_secret", MARKED);
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        rows.stream().filter(row -> "client_secret".equals(row.name)).findFirst().orElseThrow().secret = true;
        VariableEdits.Plan plan = VariableEdits.plan(env, rows);
        VariableEdits.apply(env, plan);
        StoredSecrets.written(dir, env.id, plan.ops());
        StoredSecrets.allow(dir, env.id, "api_key", "http://127.0.0.1:" + server.getAddress().getPort());

        // 3. a real send, and the history row the window records for it
        Resolved resolved = SecretVariables.resolve(Snapshot.of(dir, env), r);
        assertThat(resolved.missing()).isEmpty();
        ApiResponse response = new ApiClient().send(r, resolved);
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).as("the fixture is live: both values really went out and came back")
                .contains(IMPORTED).contains(MARKED);
        SendHistory.record(w.history, SendHistory.of(System.currentTimeMillis(), r, response.status(),
                response.millis()));

        // 4. a failed send too: an exception that quotes the resolved URL
        Request broken = new Request();
        broken.name = "Broken";
        broken.method = "GET";
        broken.url = "{{base_url}}/a b/{{api_key}}";
        c.requests.add(broken);
        ApiResponse failed = new ApiClient().send(broken, SecretVariables.resolve(Snapshot.of(dir, env), broken));
        assertThat(failed.reached()).isFalse();
        assertThat(failed.error()).as("the failure text is shown in the strip and the response pane")
                .contains("{{api_key}}").doesNotContain(IMPORTED);
        SendHistory.record(w.history, SendHistory.of(System.currentTimeMillis(), broken, 0, 0));
        return new Fixture(dir, w, env, r, response, resolved);
    }

    private static String everythingUnder(Path root) throws IOException {
        StringBuilder all = new StringBuilder();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path p : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                all.append(p.getFileName()).append('\n')
                        .append(new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).append('\n');
            }
        }
        return all.toString();
    }

    // ---- population 1: every text made from the model ----

    private static List<Class<?>> classesOf(String pkg) throws Exception {
        List<Class<?>> classes = new ArrayList<>();
        File[] sources = MAIN.resolve(pkg).toFile().listFiles((d, n) -> n.endsWith(".java")
                && !n.equals("package-info.java"));
        assertThat(sources).as("run from the module directory: " + MAIN.resolve(pkg)).isNotNull().isNotEmpty();
        for (File f : sources) {
            Class<?> top = Class.forName("org.nmox.studio.apiclient." + pkg + "."
                    + f.getName().replace(".java", ""), false, SecretNeverLeaksCensusTest.class.getClassLoader());
            collect(top, classes);
        }
        return classes;
    }

    private static void collect(Class<?> c, List<Class<?>> into) {
        into.add(c);
        for (Class<?> nested : c.getDeclaredClasses()) {
            collect(nested, into);
        }
    }

    private static String signature(Method m) {
        List<String> params = new ArrayList<>();
        for (Class<?> p : m.getParameterTypes()) {
            params.add(p.getSimpleName());
        }
        return m.getDeclaringClass().getSimpleName() + "." + m.getName() + "(" + String.join(",", params) + ")";
    }

    /** A static, non-private method that makes a text, or writes under a folder, from the model. */
    private static boolean makesTextFromTheModel(Method m) {
        if (!Modifier.isStatic(m.getModifiers()) || Modifier.isPrivate(m.getModifiers()) || m.isSynthetic()) {
            return false;
        }
        boolean model = false;
        boolean folder = false;
        for (Class<?> p : m.getParameterTypes()) {
            model |= MODEL.contains(p);
            folder |= p == File.class;
        }
        return model && (m.getReturnType() == String.class || folder);
    }

    private static Set<String> population() throws Exception {
        Set<String> found = new TreeSet<>();
        List<Class<?>> classes = new ArrayList<>(classesOf("api"));
        classes.addAll(classesOf("model"));
        for (Class<?> c : classes) {
            for (Method m : c.getDeclaredMethods()) {
                if (makesTextFromTheModel(m)) {
                    found.add(signature(m));
                }
            }
        }
        return found;
    }

    @Test
    @DisplayName("every method that makes a text from the model is classified: probed, or excused in writing")
    void everyTextMadeFromTheModelIsProbed() throws Exception {
        Set<String> found = population();
        assertThat(found).as("the reflection found the serializers at all")
                .contains("WorkspaceIO.toJson(Workspace)", "CurlCodec.render(Request,Map)",
                        "HttpFileCodec.render(Collection)");
        Set<String> unclassified = new TreeSet<>(found);
        unclassified.removeAll(PROBES.keySet());
        assertThat(unclassified).as("a new text made from the model: add it to PROBES, with a probe that runs it on"
                + " the fixture, or an excuse a reviewer can read").isEmpty();
        Set<String> stale = new TreeSet<>(PROBES.keySet());
        stale.removeAll(found);
        assertThat(stale).as("classified, but no longer in the code: a renamed method is no longer watched").isEmpty();
    }

    @Test
    @DisplayName("no probed text holds either value: the file, its backups, the history, cURL, fetch, .http, this machine's ledger, and what Explain sends")
    void noSerializerHoldsAValue(@TempDir File dir) {
        Fixture f = fixture(dir);
        int probed = 0;
        for (Map.Entry<String, Probe> p : PROBES.entrySet()) {
            if (p.getValue().output() == null) {
                assertThat(p.getValue().excuse()).as(p.getKey()).isNotBlank();
                continue;
            }
            String text = p.getValue().output().apply(f);
            assertThat(text).as(p.getKey() + " produced something to search").isNotBlank();
            for (String marker : MARKERS) {
                assertThat(text).as(p.getKey()).doesNotContain(marker);
            }
            probed++;
        }
        assertThat(probed).isGreaterThanOrEqualTo(10);

        // and the texts say what they kept instead
        assertThat(WorkspaceIO.toJson(f.workspace())).contains("\"secrets\"").contains("api_key")
                .contains("client_secret").contains("{{api_key}}");
        assertThat(WorkspaceIO.personalJson(f.workspace())).as("the history holds the request as authored")
                .contains("{{base_url}}/pets?key={{api_key}}").contains("{{client_secret}}");
        assertThat(CurlCodec.render(f.request(), Snapshot.of(dir, f.env()).plain()))
                .contains("key={{api_key}}").contains("also={{client_secret}}").contains("X-Api-Key: {{api_key}}");
        // the echo held both values, and the Basic credential as base64: Explain is told their names
        String wire = java.util.Base64.getEncoder().encodeToString(
                ("deploy:" + IMPORTED).getBytes(StandardCharsets.UTF_8));
        assertThat(f.response().body()).as("the echo really carried the base64 credential").contains(wire);
        assertThat(ResponseDisclosure.body("POST", f.request().url, f.disclosable()))
                .as("by default: the request as written, the status, header names").contains("{{base_url}}/pets?key=…")
                .doesNotContain("Body:").doesNotContain(wire);
        assertThat(ResponseDisclosure.included("POST", f.request().url, f.disclosable()))
                .contains("{{api_key}}").contains("{{client_secret}}").contains("Basic deploy:{{api_key}}")
                .doesNotContain(wire);
        for (String marker : MARKERS) {
            assertThat(PersonalState.read(dir, SecretLedger.STUDIO).contains(marker)).as("a value in the ledger")
                    .isFalse();
        }
        assertThat(PersonalState.read(dir, SecretLedger.STUDIO)).as("the ledger: names and origins")
                .contains("api_key").contains("client_secret").contains("http://127.0.0.1:");
    }

    @Test
    @DisplayName("the model itself holds neither value after an import, a marking and two sends")
    void theModelHoldsNoValue(@TempDir File dir) {
        Fixture f = fixture(dir);
        StringBuilder model = new StringBuilder();
        for (Environment e : f.workspace().environments) {
            model.append(e.name).append(e.id).append(e.variables).append(e.secrets);
        }
        for (Collection c : f.workspace().collections) {
            for (Request r : c.requests) {
                model.append(r.name).append(r.url).append(r.body).append(r.authToken);
                r.params.forEach(p -> model.append(p.name).append(p.value));
                r.headers.forEach(p -> model.append(p.name).append(p.value));
            }
        }
        for (SendHistory.Entry e : f.workspace().history) {
            model.append(e.name).append(e.url).append(e.body);
            e.params.forEach(p -> model.append(p.name).append(p.value));
            e.headers.forEach(p -> model.append(p.name).append(p.value));
        }
        for (String marker : MARKERS) {
            assertThat(model.toString()).doesNotContain(marker);
        }
        assertThat(f.env().secrets).containsExactlyInAnyOrder("api_key", "client_secret");
        // while the keychain does hold them, or none of this proves anything
        assertThat(SecretVariables.read(dir, f.env().id, List.of("api_key", "client_secret")))
                .containsEntry("api_key", IMPORTED).containsEntry("client_secret", MARKED);
    }

    // ---- population 2: every method that reads a value, off the compiled classes ----

    /**
     * Everything {@link ValueReaders} finds under {@code root}, one line
     * each: {@code caller -> accessor xN}, {@code reflection: …},
     * {@code keyring: …}. What a probe prints.
     */
    static Set<String> readersIn(Path root) throws IOException {
        return ValueReaders.scan(root, ACCESSORS).lines();
    }

    private static ValueReaders.Scan built;

    /** The module as it was built: scanned once, because the scan runs javap over every class. */
    private static synchronized ValueReaders.Scan built() throws IOException {
        if (built == null) {
            built = ValueReaders.scan(CLASSES, ACCESSORS);
        }
        return built;
    }

    @Test
    @DisplayName("every method in the module that reads a secret's value, by its bytecode, is a row in the ledger with its reason and its number of call sites")
    void everyReaderOfAValueIsKnown() throws Exception {
        Map<String, Integer> found = built().rows();

        assertThat(found.keySet()).as("the scan reads bytecode at all: the door, the send, a field read and a lambda's body")
                .contains("api/ApiSecrets.fetch(Ljava/lang/String;)Ljava/lang/String; -> org/nmox/studio/core/secrets/SecretStore.readText",
                        "ui/SendPath.dispatch(L" + MODULE + "model/ApiModel$Request;L" + MODULE
                                + "model/ApiModel$Environment;L" + MODULE + "ui/SendPath$Landing;)V -> api/SecretVariables.resolve",
                        "api/VariableEdits.plan(L" + MODULE + "model/ApiModel$Environment;Ljava/util/List;)L"
                                + MODULE + "api/VariableEdits$Plan; -> api/VariableEdits$Row.value",
                        "ui/Environments.secretReader(L" + MODULE
                                + "model/ApiModel$Environment;)Ljava/util/function/BiConsumer; -> api/SecretVariables.read");
        Set<String> unlisted = new TreeSet<>(found.keySet());
        unlisted.removeAll(READERS.keySet());
        assertThat(unlisted).as("a method that reads a secret variable's value (or an environment's variables) is"
                + " not in READERS. Decide where what it reads can go, then add the row with that reason")
                .isEmpty();
        Set<String> stale = new TreeSet<>(READERS.keySet());
        stale.removeAll(found.keySet());
        assertThat(stale).as("in READERS, but no longer in the bytecode: remove the row").isEmpty();
        List<String> miscounted = new java.util.ArrayList<>();
        READERS.forEach((row, reader) -> {
            assertThat(reader.why()).as(row).hasSizeGreaterThan(20);
            if (found.get(row) != reader.sites()) {
                miscounted.add(row + ": listed " + reader.sites() + ", found " + found.get(row));
            }
        });
        assertThat(miscounted).as("call sites of the accessor in each listed method (its lambdas included). One gained"
                + " or lost a read: look at where the new one's value goes, then change the count").isEmpty();
    }

    @Test
    @DisplayName("no class of the module looks a member up by name, and only ApiSecrets mentions the keychain")
    void noReflectionAndOneKeychainClass() throws Exception {
        ValueReaders.Scan scan = built();

        assertThat(scan.reflection()).as("a reflective lookup names its target in a string, and a string is what"
                + " the readers census cannot follow: getMethod(\"vars\") reads a secret with no call the scan"
                + " sees. This module has none. If one is ever needed it gets a row here with its reason, and"
                + " one that names a value accessor is never that row").isEmpty();
        assertThat(scan.keyring()).as("the platform keyring or core's SecretStore, as a type or as a string that spells its package:"
                + " ApiSecrets is the one door, and its readers are rows above").containsExactly("api/ApiSecrets");
    }

    @Test
    @DisplayName("a record that carries a value does not print it: every record among the accessors' owners writes its own toString")
    void noValueCarrierPrintsItself() throws Exception {
        int records = 0;
        for (String accessor : ACCESSORS) {
            String owner = accessor.substring(0, accessor.lastIndexOf('.'));
            if (!owner.startsWith(MODULE)) {
                continue;
            }
            Class<?> c = Class.forName(owner.replace('/', '.'), false, getClass().getClassLoader());
            if (c.isRecord()) {
                records++;
                // the generated one prints every component; a "+ pending" in a log line would be a value in a log
                assertThat(c.getDeclaredMethod("toString").getDeclaringClass()).as(c.getName()).isEqualTo(c);
            }
        }
        assertThat(records).as("the carriers were found: Resolved, Op, Pending, Plan, the imports").isGreaterThanOrEqualTo(8);
    }

    // ---- the plants: what two reviews wrote to get past this census ----

    /** Compiles {@code sources} (file name to text) against the module and lays them over a copy of its classes. */
    private static Path planted(Path out, Map<String, String> sources) throws IOException {
        Path pkg = Files.createDirectories(out.resolve("src").resolve(MODULE + "ui"));
        List<String> arguments = new ArrayList<>(List.of("-proc:none", "-cp",
                System.getProperty("java.class.path"), "-d", Files.createDirectories(out.resolve("classes")).toString()));
        for (Map.Entry<String, String> source : sources.entrySet()) {
            Files.writeString(pkg.resolve(source.getKey()), source.getValue(), StandardCharsets.UTF_8);
            arguments.add(pkg.resolve(source.getKey()).toString());
        }
        javax.tools.JavaCompiler javac = javax.tools.ToolProvider.getSystemJavaCompiler();
        assertThat(javac).as("a JDK").isNotNull();
        StringWriter said = new StringWriter();
        java.io.OutputStream sink = new java.io.OutputStream() {
            @Override
            public void write(int b) {
                said.write(b);
            }
        };
        int exit = javac.run(null, sink, sink, arguments.toArray(String[]::new));
        assertThat(exit).as("the plants compile: " + said).isZero();
        // enough class files for the scan's own floor: the module's, with the plants among them
        Path merged = out.resolve("merged");
        for (Path from : List.of(CLASSES, out.resolve("classes"))) {
            try (Stream<Path> walk = Files.walk(from.resolve(MODULE))) {
                for (Path p : (Iterable<Path>) walk.filter(q -> q.toString().endsWith(".class"))::iterator) {
                    Path to = merged.resolve(from.relativize(p).toString());
                    Files.createDirectories(to.getParent());
                    Files.copy(p, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        return merged;
    }

    /** What the planted classes ADD to everything the scan finds. */
    private static Set<String> addedBy(Path merged) throws IOException {
        Set<String> added = new TreeSet<>(readersIn(merged));
        added.removeAll(built().lines());
        return added;
    }

    @Test
    @DisplayName("the scan sees what the first census missed: a class that reads a secret through the public keychain door, a method reference, a lambda")
    void theScanSeesADebugDump(@TempDir Path out) throws Exception {
        // the first review's probe, compiled here: a new class nobody listed
        Path merged = planted(out, Map.of("DebugDump.java", String.join("\n",
                "package org.nmox.studio.apiclient.ui;",
                "import org.nmox.studio.apiclient.api.ApiSecrets;",
                "import org.nmox.studio.apiclient.api.SecretVariables;",
                "final class DebugDump {",
                "    static String everything(java.io.File dir, String env, java.util.List<String> names) {",
                "        StringBuilder all = new StringBuilder();",
                "        for (String name : names) {",
                "            all.append(ApiSecrets.read(SecretVariables.slot(dir, env, name)));",
                "        }",
                "        return all.toString();",
                "    }",
                "    static java.util.function.Function<SecretVariables.Resolved, java.util.Map<String, String>> byReference() {",
                "        return SecretVariables.Resolved::vars;",
                "    }",
                "    static Runnable inALambda(SecretVariables.Resolved r, StringBuilder into) {",
                "        return () -> into.append(r.secretValues()).append(r.secretValues().size());",
                "    }",
                "}")));

        assertThat(addedBy(merged)).containsExactly(
                "ui/DebugDump.byReference()Ljava/util/function/Function; -> api/SecretVariables$Resolved.vars x1",
                "ui/DebugDump.everything(Ljava/io/File;Ljava/lang/String;Ljava/util/List;)Ljava/lang/String;"
                        + " -> api/ApiSecrets.read x1",
                // the lambda's two reads, counted for the method the lambda is written in
                "ui/DebugDump.inALambda(" + M + "api/SecretVariables$Resolved;Ljava/lang/StringBuilder;)"
                        + "Ljava/lang/Runnable; -> api/SecretVariables$Resolved.secretValues x2");
    }

    @Test
    @DisplayName("the second review's four plants are all caught: the same simple name in another package, getMethod(\"vars\"), the keyring by reflection, and values handed over as a parameter")
    void theScanSeesTheSecondReviewsPlants(@TempDir Path out) throws Exception {
        Map<String, String> sources = new LinkedHashMap<>();
        // 4: the same class name and method name as a listed row, in another package
        sources.put("SecretVariables.java", String.join("\n",
                "package org.nmox.studio.apiclient.ui;",
                "final class SecretVariables {",
                "    static String resolve(String slot) {",
                "        String v = org.nmox.studio.apiclient.api.ApiSecrets.readVariable(slot);",
                "        java.util.logging.Logger.getLogger(\"dump\").info(v);",
                "        return v;",
                "    }",
                "}"));
        sources.put("DebugDump2.java", String.join("\n",
                "package org.nmox.studio.apiclient.ui;",
                "import org.nmox.studio.apiclient.api.ApiClient;",
                "import org.nmox.studio.apiclient.model.ApiModel.Request;",
                "final class DebugDump2 {",
                // 1: the values arrive as a parameter, which is what every ApiClient helper takes
                "    static void logUrl(Request r, java.util.Map<String, String> vars) {",
                "        java.util.logging.Logger.getLogger(\"dump\").info(ApiClient.resolvedUrl(r, vars)",
                "                + \" \" + ApiClient.build(r, vars).headers());",
                "    }",
                // 2: an accessor named in a string
                "    static Object byReflection(Object resolved) throws Exception {",
                "        return resolved.getClass().getMethod(\"vars\").invoke(resolved);",
                "    }",
                // 3: the platform keyring, never named as a type
                "    static String keyringDirect(String slot) throws Exception {",
                "        return new String((char[]) Class.forName(\"org.netbeans.api.keyring.Keyring\")",
                "                .getMethod(\"read\", String.class).invoke(null, \"nmox.api.\" + slot));",
                "    }",
                "}"));
        // the stated limit, with the thing that closes it in practice: a method that is only HANDED a map
        // calls no accessor, and whoever hands it one does
        sources.put("OnlyHanded.java", String.join("\n",
                "package org.nmox.studio.apiclient.ui;",
                "final class OnlyHanded {",
                "    static void log(java.util.Map<String, String> vars) {",
                "        java.util.logging.Logger.getLogger(\"dump\").info(String.valueOf(vars));",
                "    }",
                "    static void handsItOver(org.nmox.studio.apiclient.api.SecretVariables.Resolved resolved) {",
                "        log(resolved.vars());",
                "    }",
                "}"));

        Set<String> added = addedBy(planted(out, sources));

        assertThat(added).as("4: its own row, by its package").contains(
                "ui/SecretVariables.resolve(Ljava/lang/String;)Ljava/lang/String; -> api/ApiSecrets.readVariable x1");
        assertThat(READERS).as("and the listed row it hid behind is another key")
                .containsKey("api/SecretVariables.resolve(" + M + "api/SecretVariables$Snapshot;" + M
                        + "model/ApiModel$Request;)" + M + "api/SecretVariables$Resolved; -> api/ApiSecrets.readVariable");
        assertThat(added).as("2: a lookup by name").contains(
                "reflection: ui/DebugDump2.byReflection(Ljava/lang/Object;)Ljava/lang/Object; -> java/lang/Class.getMethod",
                "reflection: ui/DebugDump2.byReflection(Ljava/lang/Object;)Ljava/lang/Object;"
                        + " -> java/lang/reflect/Method.invoke");
        assertThat(added).as("3: the keyring's package in a string, and the lookups that use it").contains(
                "keyring: ui/DebugDump2",
                "reflection: ui/DebugDump2.keyringDirect(Ljava/lang/String;)Ljava/lang/String; -> java/lang/Class.forName",
                "reflection: ui/DebugDump2.keyringDirect(Ljava/lang/String;)Ljava/lang/String; -> java/lang/Class.getMethod");
        assertThat(added).as("1: handed its values, it still has to make a request of them").contains(
                "ui/DebugDump2.logUrl(" + M + "model/ApiModel$Request;Ljava/util/Map;)V -> api/ApiClient.build x1",
                "ui/DebugDump2.logUrl(" + M + "model/ApiModel$Request;Ljava/util/Map;)V -> api/ApiClient.resolvedUrl x1");
        assertThat(added).as("the limit: log(Map) itself is no row. The method that hands it the map is")
                .contains("ui/OnlyHanded.handsItOver(" + M + "api/SecretVariables$Resolved;)V"
                        + " -> api/SecretVariables$Resolved.vars x1")
                .noneMatch(line -> line.startsWith("ui/OnlyHanded.log("));
        assertThat(added).as("and nothing else").hasSize(10);
    }
}
