package org.nmox.studio.application;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel;
import org.nmox.studio.dbstudio.io.DbWorkspaceIO;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.infra.model.GraphIO;
import org.nmox.studio.infra.model.InfraGraph;
import org.nmox.studio.infra.model.NodeKind;
import org.nmox.studio.rack.blockstudio.Block;
import org.nmox.studio.rack.blockstudio.BlockDoc;
import org.nmox.studio.rack.blockstudio.BlockIO;
import org.nmox.studio.rack.blockstudio.BlockKind;
import org.nmox.studio.rack.blockstudio.BlockWorkspace;
import org.nmox.studio.rack.blockstudio.BlocksFile;
import org.nmox.studio.rack.devices.DeviceCatalog;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.RackIO;
import org.nmox.studio.ui.tasks.TasksFile;
import org.nmox.studio.web3.io.Web3WorkspaceIO;
import org.nmox.studio.web3.model.DeploymentRecord;
import org.nmox.studio.web3.model.ImportedContract;
import org.nmox.studio.web3.model.Network;

/**
 * The files the product keeps beside a project, each behind the same four
 * questions, so that one set of laws can be asked of all of them
 * ({@link ProjectFileLawsTest}) and one frozen example of each can be read
 * back ({@link ProjectFileCorpusTest}). Every answer goes through the reader
 * and writer the window itself uses.
 */
enum ProjectFile {

    API(WorkspaceIO.FILENAME, WorkspaceIO.FORMAT_VERSION) {
        @Override
        Object full() {
            ApiModel.Workspace w = new ApiModel.Workspace();
            ApiModel.Collection c = new ApiModel.Collection();
            c.name = "Users";
            ApiModel.Request text = request("11111111-0000-4000-8000-000000000001", "Create");
            text.method = "POST";
            text.body = "{\"name\": \"Ada\"}";
            text.authType = ApiModel.AuthType.BEARER;
            text.params.add(off(new ApiModel.Pair("page", "2")));
            text.headers.add(off(new ApiModel.Pair("Accept", "application/json")));
            text.headers.add(new ApiModel.Pair("X-Trace", "{{trace}}"));
            for (ApiModel.Assertion.Kind kind : ApiModel.Assertion.Kind.values()) {
                text.tests.add(new ApiModel.Assertion(kind, "of " + kind));
            }
            ApiModel.Keep keep = new ApiModel.Keep("user_id", "id", false);
            keep.enabled = false;
            text.keeps.add(keep);
            text.keeps.add(new ApiModel.Keep("next", "Location", true));
            ApiModel.Request form = request("11111111-0000-4000-8000-000000000002", "Upload");
            ApiModel.Part part = new ApiModel.Part("picture", "cat.png", true);
            part.type = "image/png";
            part.enabled = false;
            form.form.add(part);
            form.sendsForm = true;
            ApiModel.Request file = request("11111111-0000-4000-8000-000000000003", "Import");
            file.bodyFile.value = "users.csv";
            file.sendsFile = true;
            file.authType = ApiModel.AuthType.BASIC;
            ApiModel.Request signIn = request("11111111-0000-4000-8000-000000000004", "Sign in");
            signIn.signsIn = true;
            signIn.signIn.browser = false;
            signIn.signIn.address = "https://id.example.com/authorize";
            signIn.signIn.clientId = "studio";
            signIn.signIn.secretVariable = "client_secret";
            signIn.signIn.scope = "openid";
            signIn.signIn.redirect = "http://127.0.0.1:8123/";
            c.requests.addAll(List.of(text, form, file, signIn));
            w.collections.add(c);
            ApiModel.Environment e = new ApiModel.Environment();
            e.id = "22222222-0000-4000-8000-000000000001";
            e.name = "Local";
            e.variables.put("base", "http://localhost:3000");
            e.secrets.add("client_secret");
            e.variables.put("client_secret", SECRET); // a name the model holds both ways is written without its value
            w.environments.add(e);
            return w;
        }

        @Override
        String written(Object model) {
            return WorkspaceIO.toJson((ApiModel.Workspace) model);
        }

        @Override
        void save(File dir, String document) throws IOException {
            WorkspaceIO.save(dir, WorkspaceIO.fromJson(document));
        }

        @Override
        Read read(File dir) {
            WorkspaceIO.LoadOutcome o = WorkspaceIO.loadGuarded(dir);
            return new Read(o.readOnly(), o.backup() != null, o.workspace(),
                    o.workspace() == null ? null : WorkspaceIO.toJson(o.workspace()));
        }
    },

    DB(DbWorkspaceIO.FILENAME, DbWorkspaceIO.FORMAT_VERSION) {
        @Override
        Object full() {
            List<ConnectionSpec> all = new java.util.ArrayList<>();
            for (DbEngine engine : DbEngine.values()) {
                all.add(new ConnectionSpec("33333333-0000-4000-8000-00000000000" + engine.ordinal(), "the " + engine,
                        engine, "db.example.com", 15432 + engine.ordinal(), "shop", "ada", "data/shop.db", true));
            }
            return new DbWorkspaceIO.Workspace(all, List.of(),
                    List.of(new DbWorkspaceIO.SavedQuery("Late orders", "select * from orders\nwhere late", "PostgreSQL")));
        }

        @Override
        String written(Object model) {
            return DbWorkspaceIO.toJson((DbWorkspaceIO.Workspace) model);
        }

        @Override
        void save(File dir, String document) throws IOException {
            DbWorkspaceIO.save(dir, DbWorkspaceIO.workspaceFromJson(document));
        }

        @Override
        Read read(File dir) {
            DbWorkspaceIO.LoadOutcome o = DbWorkspaceIO.loadWorkspaceGuarded(dir);
            return new Read(o.readOnly(), o.backup() != null, o.workspace(), DbWorkspaceIO.toJson(o.workspace()));
        }
    },

    WEB3(Web3WorkspaceIO.FILENAME, Web3WorkspaceIO.FORMAT_VERSION) {
        @Override
        Object full() {
            return new Web3WorkspaceIO.Workspace(
                    List.of(new Network("Local", 31337, false, "http://127.0.0.1:8545", "ws://127.0.0.1:8546"),
                            new Network("Main", 1, true, "https://node.example.com/" + SECRET,
                                    "wss://node.example.com/" + SECRET)),
                    List.of(new DeploymentRecord("Escrow", "0x" + "ab".repeat(20), "Local",
                            "0x" + "cd".repeat(32), 42, 1_766_880_000_000L)),
                    List.of(new ImportedContract("Token", "[{\"type\":\"fallback\"}]", "0x" + "ef".repeat(20))));
        }

        @Override
        String written(Object model) {
            return Web3WorkspaceIO.toJson((Web3WorkspaceIO.Workspace) model);
        }

        @Override
        void save(File dir, String document) throws IOException {
            Web3WorkspaceIO.save(dir, Web3WorkspaceIO.fromJson(document));
        }

        @Override
        Read read(File dir) {
            Web3WorkspaceIO.LoadOutcome o = Web3WorkspaceIO.loadGuarded(dir);
            return new Read(o.readOnly(), o.backup() != null, o.workspace(), Web3WorkspaceIO.toJson(o.workspace()));
        }
    },

    INFRA(GraphIO.DEFAULT_FILENAME, GraphIO.FORMAT_VERSION) {
        @Override
        Object full() {
            InfraGraph g = new InfraGraph();
            for (NodeKind kind : NodeKind.values()) {
                InfraGraph.InfraNode n = g.restoreNode(kind.name().toLowerCase(java.util.Locale.ROOT) + "-1",
                        kind, 40 + 10 * kind.ordinal(), 60 + 10 * kind.ordinal());
                n.label = "my " + kind;
                n.doId = "9" + kind.ordinal();
                n.ip = "192.0.2." + kind.ordinal();
                n.props.replaceAll((key, value) -> value + "'");
            }
            for (InfraGraph.InfraNode from : g.getNodes()) {
                for (InfraGraph.InfraNode to : g.getNodes()) {
                    g.connect(from, to);
                }
            }
            return g;
        }

        @Override
        String written(Object model) {
            return GraphIO.toJson((InfraGraph) model).toString(2);
        }

        @Override
        void save(File dir, String document) throws IOException {
            InfraGraph g = new InfraGraph();
            GraphIO.fromJson(g, new JSONObject(document));
            GraphIO.save(g, in(dir));
        }

        @Override
        Read read(File dir) {
            InfraGraph g = new InfraGraph();
            GraphIO.LoadOutcome o = GraphIO.loadGuarded(g, in(dir));
            return new Read(o.readOnly(), o.backup() != null, g, GraphIO.toJson(g).toString(2));
        }
    },

    RACK(RackIO.DEFAULT_FILENAME, RackIO.FORMAT) {
        @Override
        Object full() {
            Rack rack = new Rack();
            for (DeviceCatalog.Entry entry : DeviceCatalog.all()) {
                if (entry.builtIn()) {
                    RackDevice d = entry.create();
                    rack.addDevice(d);
                    turn(d);
                }
            }
            // each device to the next one that will take it: a real harness, and the same one every time
            List<RackDevice> all = rack.getDevices();
            for (int i = 0; i + 1 < all.size(); i++) {
                connect(rack, all.get(i), all.get(i + 1));
            }
            // a device gets a fresh name of its own each time; here they are the same every time
            String document = RackIO.toJson(rack).toString();
            for (int i = 0; i < all.size(); i++) {
                document = document.replace(all.get(i).getUid(), "44444444-0000-4000-8000-" + String.format("%012d", i + 1));
            }
            Rack named = new Rack();
            RackIO.fromJson(named, new JSONObject(document));
            return named;
        }

        /**
         * Puts every knob and every text field off its default, or a setting
         * lost on the way in would look like one that was kept. Not the
         * switches: one of them saved on would start its device.
         */
        private void turn(RackDevice d) {
            for (Map.Entry<String, String> setting : Map.copyOf(d.getState()).entrySet()) {
                String was = setting.getValue();
                if (was.equals("true") || was.equals("false")) {
                    continue;
                }
                for (String other : List.of(was.matches("\\d+") ? String.valueOf(Integer.parseInt(was) + 1) : was + "2", was)) {
                    d.applyState(Map.of(setting.getKey(), other));
                    if (other.equals(d.getState().get(setting.getKey()))) {
                        break;
                    }
                }
            }
        }

        private void connect(Rack rack, RackDevice from, RackDevice to) {
            for (var out : from.getPorts()) {
                for (var in : to.getPorts()) {
                    if (out.canConnectTo(in) && rack.connect(out, in) != null) {
                        return;
                    }
                }
            }
        }

        @Override
        String written(Object model) {
            return RackIO.toJson((Rack) model).toString(2);
        }

        @Override
        void save(File dir, String document) throws IOException {
            Rack rack = new Rack();
            RackIO.fromJson(rack, new JSONObject(document));
            RackIO.save(rack, in(dir));
        }

        /** The rule {@code RackService} keeps: a refusal locks Save unless a copy was kept, and so does a newer format. */
        @Override
        Read read(File dir) {
            Rack rack = new Rack();
            try {
                RackIO.CableReport cables = RackIO.load(rack, in(dir));
                return new Read(cables.newerFormat(), false, rack, RackIO.toJson(rack).toString(2));
            } catch (IOException refused) {
                boolean kept = refused instanceof RackIO.CorruptPatchException c && c.backupName() != null;
                return new Read(!RackIO.mayOverwrite(refused), kept, null, null);
            }
        }
    },

    BLOCKS(BlockIO.WORKSPACE_FILE, BlockWorkspace.FORMAT) {
        @Override
        Object full() {
            BlockWorkspace w = new BlockWorkspace();
            BlockDoc doc = w.activeDoc();
            // every kind once, each under the first piece that takes it
            for (BlockKind kind : BlockKind.values()) {
                if (kind != BlockKind.COMPONENT) {
                    Block piece = doc.create(kind);
                    kind.params().forEach(p -> piece.setParam(p.key(), "my " + p.key()));
                    if (doc.preorder().stream().noneMatch(parent -> doc.insert(parent, piece, 0))) {
                        throw new IllegalStateException(kind + " fits nowhere");
                    }
                }
            }
            w.add();
            return w;
        }

        @Override
        String written(Object model) {
            return ((BlockWorkspace) model).toJson().toString(2);
        }

        @Override
        void save(File dir, String document) throws IOException {
            BlockIO.save(dir, BlockWorkspace.fromJson(new JSONObject(document)));
        }

        @Override
        Read read(File dir) {
            BlocksFile.Read r = BlocksFile.read(dir);
            return new Read(r.readOnly(), !r.readOnly() && r.said(), null, r.json());
        }
    },

    TASKS(TasksFile.NAME, TasksFile.WRITES) {
        @Override
        Object full() {
            JSONObject blocked = new JSONObject().put("id", "55555555-0000-4000-8000-000000000001")
                    .put("title", "Ship the invoice page").put("notes", "ask about rounding")
                    .put("created", 1_766_000_000_000L).put("label", "billing")
                    .put("blockAction", "the design").put("blockOwner", "Grace").put("blockedSince", 1_766_100_000_000L)
                    .put("sessions", new JSONArray("[[1766000000000,1766003600000],[1766010000000,0]]"))
                    .put("sessionOwners", new JSONArray(List.of("Ada", "Grace")));
            JSONObject done = new JSONObject().put("id", "55555555-0000-4000-8000-000000000002")
                    .put("title", "Read the plan").put("created", 1_766_000_000_000L).put("done", 1_766_200_000_000L);
            JSONObject board = new JSONObject().put("version", TasksFile.WRITES)
                    .put("columns", new JSONArray()
                            .put(new JSONObject().put("name", "Doing").put("wip", 3).put("cards", new JSONArray().put(blocked)))
                            .put(new JSONObject().put("name", "Done").put("cards", new JSONArray().put(done))))
                    .put("retro", "keep the reviews short")
                    .put("sprint", new JSONObject().put("name", "Week 52").put("start", 1_766_000_000_000L).put("end", 1_766_600_000_000L))
                    .put("sprints", new JSONArray().put(new JSONObject().put("name", "Week 51")
                            .put("start", 1_765_400_000_000L).put("end", 1_765_900_000_000L).put("done", 7).put("retro", "good")));
            return TasksFile.board(board.toString());
        }

        @Override
        String written(Object model) {
            return ((org.nmox.studio.ui.tasks.TaskBoard) model).toJson();
        }

        @Override
        void save(File dir, String document) throws IOException {
            TasksFile.save(dir, document);
        }

        @Override
        Read read(File dir) {
            TasksFile.Read r = TasksFile.read(dir);
            return new Read(r.readOnly(), r.kept() != null, null, r.json());
        }
    };

    /** Stands for a key or a password wherever a model has room for one; no file may hold it. */
    static final String SECRET = "sk-this-is-a-secret";

    /**
     * What the window would have after reading the file.
     *
     * @param readOnly the window will not write the file
     * @param kept     a copy of bytes it could not read is beside the file
     * @param model    what was read, where the reader hands it out
     * @param json     what it would write now; null where it has nothing to show
     */
    record Read(boolean readOnly, boolean kept, Object model, String json) {
    }

    final String fileName;
    /** The highest version this build writes. */
    final int writes;

    ProjectFile(String fileName, int writes) {
        this.fileName = fileName;
        this.writes = writes;
    }

    /** A model with something in every field the file can hold, the same one every time. */
    abstract Object full();

    abstract String written(Object model);

    /** Reads {@code document} and saves it into {@code dir} the way the window does. */
    abstract void save(File dir, String document) throws IOException;

    abstract Read read(File dir);

    File in(File dir) {
        return new File(dir, fileName);
    }

    private static ApiModel.Request request(String id, String name) {
        ApiModel.Request r = new ApiModel.Request();
        r.id = id;
        r.name = name;
        r.url = "{{base}}/users";
        r.authToken = SECRET;
        return r;
    }

    private static ApiModel.Pair off(ApiModel.Pair p) {
        p.enabled = false;
        return p;
    }

    /** Every key a document uses, as a path without its positions: {@code collections[].requests[].url}. */
    static java.util.SortedSet<String> keys(String document) {
        java.util.SortedSet<String> out = new java.util.TreeSet<>();
        keys("", new JSONObject(document), out);
        return out;
    }

    private static void keys(String at, Object value, java.util.SortedSet<String> out) {
        if (value instanceof JSONObject o) {
            for (Map.Entry<String, Object> e : o.toMap().entrySet()) {
                String path = at + "." + e.getKey();
                out.add(path);
                keys(path, o.get(e.getKey()), out);
            }
        } else if (value instanceof JSONArray a) {
            a.forEach(v -> keys(at + "[]", v, out));
        }
    }
}
