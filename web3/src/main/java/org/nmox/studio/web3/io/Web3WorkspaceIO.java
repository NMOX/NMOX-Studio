package org.nmox.studio.web3.io;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.json.JSONArray;
import org.json.JSONObject;
import org.nmox.studio.core.util.AtomicFiles;
import org.nmox.studio.core.util.SelfWriteTracker;
import org.nmox.studio.web3.model.DeploymentRecord;
import org.nmox.studio.web3.model.Network;

/**
 * Reads and writes the project's Contract Studio state as
 * {@code .nmoxweb3.json} beside the project — meant to be committed and
 * shared, so BY CONSTRUCTION it never carries a secret: a network with
 * {@link Network#secretUrl()} gets <b>no {@code url} field at all</b>,
 * even if its in-memory record happens to carry one (belt and braces,
 * test-pinned); its URL lives only in the OS keyring via
 * {@link RpcSecrets}. The mirror of {@code .nmoxdb.json}'s policy.
 *
 * <p>Loading is tolerant in both directions (the DbWorkspaceIO idiom):
 * a missing file, malformed JSON, or unknown keys degrade to "less state",
 * never an exception. A version stamp above {@link #FORMAT_VERSION} is the
 * one exception to that tolerance (3.4): a newer NMOX Studio's file loads,
 * but read-only, because the keys it added are what this version would
 * drop on its next save. Deployments are capped at {@value #DEPLOYMENT_CAP},
 * newest-first, on both write and load.
 */
public final class Web3WorkspaceIO {

    public static final String FILENAME = ".nmoxweb3.json";

    /** The {@code version} this build writes; a higher one binds read-only (3.4). */
    public static final int FORMAT_VERSION = 1;

    /** How many deployment records the file keeps — the newest 200. */
    public static final int DEPLOYMENT_CAP = 200;

    /** Imported-ABI cap — a workspace file is a checked-in file. */
    public static final int IMPORTED_CAP = 100;

    private static final Logger LOG = Logger.getLogger(Web3WorkspaceIO.class.getName());

    /**
     * Everything {@code .nmoxweb3.json} holds. Lists are defensively
     * copied; deployments are kept newest-first by the callers (the
     * address book appends at the front).
     */
    public record Workspace(List<Network> networks, List<DeploymentRecord> deployments,
            List<org.nmox.studio.web3.model.ImportedContract> imported) {

        public Workspace {
            networks = List.copyOf(networks);
            deployments = List.copyOf(deployments);
            imported = List.copyOf(imported);
        }

        /** A workspace with nothing in it. */
        public static Workspace empty() {
            return new Workspace(List.of(), List.of(), List.of());
        }
    }

    private Web3WorkspaceIO() {
    }

    /**
     * Serializes the workspace. THE PIN: a secret network's entry has
     * {@code secretUrl: true} and no {@code url} key — whatever its
     * {@link Network#plainUrl()} says.
     */
    public static String toJson(Workspace workspace) {
        JSONObject root = new JSONObject();
        root.put("version", FORMAT_VERSION);

        JSONArray networks = new JSONArray();
        for (Network network : workspace.networks()) {
            JSONObject nj = new JSONObject();
            nj.put("name", nz(network.name()));
            nj.put("chainId", network.chainId());
            nj.put("secretUrl", network.secretUrl());
            if (!network.secretUrl()) {
                nj.put("url", nz(network.plainUrl()));
                if (network.wsUrl() != null && !network.wsUrl().isBlank()) {
                    nj.put("wsUrl", network.wsUrl());
                }
            }
            networks.put(nj);
        }
        root.put("networks", networks);

        JSONArray deployments = new JSONArray();
        for (DeploymentRecord record : cappedDeployments(workspace.deployments())) {
            JSONObject dj = new JSONObject();
            dj.put("contractName", nz(record.contractName()));
            dj.put("address", nz(record.address()));
            dj.put("networkName", nz(record.networkName()));
            dj.put("txHash", nz(record.txHash()));
            dj.put("blockNumber", record.blockNumber());
            dj.put("at", record.timestampMillis());
            deployments.put(dj);
        }
        root.put("deployments", deployments);

        JSONArray imported = new JSONArray();
        for (org.nmox.studio.web3.model.ImportedContract contract
                : cappedImported(workspace.imported())) {
            JSONObject ij = new JSONObject();
            ij.put("name", nz(contract.name()));
            ij.put("abi", nz(contract.abiJson()));
            ij.put("address", nz(contract.address()));
            imported.put(ij);
        }
        root.put("imported", imported);

        return root.toString(2);
    }

    /**
     * Parses the workspace. Malformed JSON yields
     * {@link Workspace#empty()}; missing keys yield empty lists; unknown
     * keys and unknown version stamps are ignored; entries missing their
     * essential field (a network's name, a deployment's address) are
     * skipped, keeping the rest. A secret network loads with
     * {@code plainUrl == null} even if some hand-edited file smuggled a
     * {@code url} in.
     */
    public static Workspace fromJson(String json) {
        if (json == null || json.isBlank()) {
            return Workspace.empty();
        }
        try {
            return parse(new JSONObject(json));
        } catch (RuntimeException malformed) {
            LOG.log(Level.WARNING, "Malformed {0}; starting with an empty workspace ({1})",
                    new Object[]{FILENAME, malformed.getMessage()});
            return Workspace.empty();
        }
    }

    /** Writes the workspace as {@code .nmoxweb3.json} into the directory. */
    public static void save(File dir, Workspace workspace) throws IOException {
        // atomic rename, never truncate-then-write: the ArtifactPulse (and
        // any foreign reader) must never observe a torn .nmoxweb3.json
        AtomicFiles.writeString(new File(dir, FILENAME).toPath(), toJson(workspace));
    }

    /**
     * Puts a deployment into the address book of a project no window reads.
     *
     * @return false when that project's file cannot be written now: it is unreadable or corrupt, in a merge conflict,
     *         of a newer version, or it was changed while it was read
     */
    public static boolean addDeployment(File dir, DeploymentRecord record) throws IOException {
        File file = new File(dir, FILENAME);
        SelfWriteTracker.Stamp seen = SelfWriteTracker.Stamp.of(file);
        LoadOutcome found = loadGuarded(dir);
        if (found.readOnly() || found.backup() != null) {
            return false;
        }
        List<DeploymentRecord> grown = new ArrayList<>(found.workspace().deployments());
        grown.add(0, record);
        if (!SelfWriteTracker.Stamp.of(file).equals(seen)) {
            return false;
        }
        save(dir, new Workspace(found.workspace().networks(), grown, found.workspace().imported()));
        return true;
    }

    /**
     * Loads the workspace from the given project directory. A missing,
     * unreadable or malformed file loads as {@link Workspace#empty()} —
     * never throws.
     */
    public static Workspace load(File dir) {
        File file = new File(dir, FILENAME);
        if (!file.isFile()) {
            return Workspace.empty();
        }
        try {
            // .nmoxweb3.json sits beside the project and travels with a clone
            return fromJson(org.nmox.studio.core.util.BoundedReads.readOwn(file.toPath()));
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Cannot read " + file, e);
            return Workspace.empty();
        }
    }

    /**
     * A guarded load: the {@code workspace} is never null (empty on any
     * failure, like {@link #load}); {@code backup} is non-null when the
     * file EXISTED but failed to parse and was copied aside;
     * {@code unreadable} is true when the file EXISTS and its bytes could
     * not be read at all.
     *
     * <p>Those last two are different failures and were treated as one,
     * which mattered most here, where the deployment address book lives.
     * A PARSE failure hands back bytes we have seen and kept as
     * {@code .bak}. A READ failure — a permission error, a transient
     * fault, or {@link org.nmox.studio.core.util.BoundedReads.TooLarge},
     * which is an {@link IOException} like any other — hands back
     * nothing, and the empty workspace it used to come with looked
     * exactly like a fresh project: the studio recorded the file as its
     * own and the next save wrote an empty workspace over every network
     * and every deployment, with no backup. Measured on an over-cap
     * file: 9,437,184 bytes became 75.
     */
    public record LoadOutcome(Workspace workspace, File backup, boolean unreadable,
            boolean conflicted, boolean newerFormat, List<String> renamedImported) {

        public LoadOutcome {
            renamedImported = renamedImported == null ? List.of() : List.copyOf(renamedImported);
        }

        /** The pre-3.4 shape: no conflict, nothing newer, no renames. */
        public LoadOutcome(Workspace workspace, File backup, boolean unreadable) {
            this(workspace, backup, unreadable, false, false, List.of());
        }

        /**
         * True when the file exists and must not be written: it could not
         * be read, it holds git's unresolved merge conflict, or a newer
         * NMOX Studio wrote it (3.4).
         */
        public boolean readOnly() {
            return unreadable || conflicted || newerFormat;
        }
    }

    /**
     * Loads like {@link #load}, but guards the user's file against the
     * corrupt-load → empty-model → save-clobbers-original sequence —
     * sharpest here, where the deployment address book lives: when
     * {@code .nmoxweb3.json} exists and fails to parse, the unreadable
     * original is copied to {@code .nmoxweb3.json.bak} BEFORE the empty
     * fallback is returned, so the studio's next save can never destroy
     * the only copy. Missing/unreadable files make no backup. Never
     * throws. (Serialization policy untouched: secret networks still
     * never carry a {@code url} — see {@link #toJson}.)
     */
    public static LoadOutcome loadGuarded(File dir) {
        File file = new File(dir, FILENAME);
        if (!file.isFile()) {
            return new LoadOutcome(Workspace.empty(), null, false);
        }
        String json;
        try {
            json = org.nmox.studio.core.util.BoundedReads.readOwn(file.toPath());
        } catch (IOException e) {
            // No .bak here, and that is deliberate: the parse failure copies
            // the bytes aside because they are about to be replaced, while
            // a file we could not read must not be written over at all — so
            // there is nothing to rescue it from. The caller binds the
            // workspace read-only instead.
            LOG.log(Level.WARNING, "Cannot read " + file, e);
            return new LoadOutcome(Workspace.empty(), null, true);
        }
        if (json.isBlank()) {
            return new LoadOutcome(Workspace.empty(), null, false); // nothing to lose
        }
        if (org.nmox.studio.core.util.MergeConflicts.hasMarkers(json)) {
            // git's unresolved merge (3.4): both people's networks and
            // deployment records are IN this file — the address book of
            // contracts they deployed — so it is neither corrupt nor ours
            // to repair. No .bak, no parse; read-only until git's conflict
            // is resolved, when the pulse reloads it.
            LOG.log(Level.WARNING, "{0} has unresolved merge conflicts; read-only until resolved",
                    file);
            return new LoadOutcome(Workspace.empty(), null, false, true, false, List.of());
        }
        try {
            List<String> renamed = new ArrayList<>();
            JSONObject root = new JSONObject(json);
            int version = root.optInt("version", FORMAT_VERSION);
            boolean newer = version > FORMAT_VERSION;
            if (newer) {
                LOG.log(Level.WARNING, "{0} was written by a newer NMOX Studio (version {1}); read-only",
                        new Object[]{file, version});
            }
            return new LoadOutcome(parse(root, renamed), null, false, false, newer, renamed);
        } catch (RuntimeException malformed) {
            if (org.nmox.studio.core.util.NewerFile.is(json, FORMAT_VERSION)) {
                // in a shape this version cannot read
                return new LoadOutcome(Workspace.empty(), null, false, false, true, List.of());
            }
            LOG.log(Level.WARNING, "Malformed {0}; keeping a .bak and starting empty ({1})",
                    new Object[]{FILENAME, malformed.getMessage()});
            File kept = backupCorrupt(file);
            return new LoadOutcome(Workspace.empty(), kept, kept == null); // with no copy, this is the only one
        }
    }

    /**
     * Copies the corrupt file aside — {@code <name>.bak}, or the first free
     * numbered sibling when an earlier rescue holds that name (3.4: a
     * second rescue used to overwrite the first); null when even that fails.
     */
    private static File backupCorrupt(File file) {
        try {
            return org.nmox.studio.core.util.Backups.copyAside(file);
        } catch (IOException e) {
            LOG.log(Level.SEVERE, "Could not back up corrupt " + file, e);
            return null;
        }
    }

    // ---- internals -------------------------------------------------------

    private static List<Network> networks(JSONArray array) {
        List<Network> out = new ArrayList<>();
        java.util.Set<String> seenNames = new java.util.HashSet<>();
        if (array == null) {
            return out;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject nj = array.optJSONObject(i);
            if (nj == null) {
                continue;
            }
            String name = nj.optString("name", "");
            if (name.isBlank()) {
                continue; // the name is the identity — nothing to file it under
            }
            // the name IS the identity (RpcSecrets keys the keychain by
            // it), and a keep-both git merge can duplicate it — then
            // removing either network deletes the secret URL both
            // resolve. First occurrence keeps the name and the stored
            // secret; later duplicates get a suffixed name — visible,
            // honest, re-enterable (the v2.9.0 parse-time-heal law).
            for (int n = 2; !seenNames.add(name); n++) {
                name = nj.optString("name", "") + "-" + n;
            }
            boolean secret = nj.optBoolean("secretUrl", false);
            String ws = nj.optString("wsUrl", "");
            out.add(new Network(
                    name,
                    nj.optInt("chainId", 0),
                    secret,
                    secret ? null : nj.optString("url", ""),
                    // a secret network's ws URL carries the same key: never loaded
                    secret || ws.isBlank() ? null : ws));
        }
        return out;
    }

    private static List<DeploymentRecord> deployments(JSONArray array) {
        List<DeploymentRecord> out = new ArrayList<>();
        if (array == null) {
            return out;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject dj = array.optJSONObject(i);
            if (dj == null) {
                continue;
            }
            String address = dj.optString("address", "");
            if (address.isBlank()) {
                continue; // an address book line without an address points nowhere
            }
            out.add(new DeploymentRecord(
                    dj.optString("contractName", ""),
                    address,
                    dj.optString("networkName", ""),
                    dj.optString("txHash", ""),
                    dj.optLong("blockNumber", 0L),
                    dj.optLong("at", 0L)));
        }
        return out;
    }

    private static List<DeploymentRecord> cappedDeployments(List<DeploymentRecord> deployments) {
        return deployments.size() <= DEPLOYMENT_CAP
                ? deployments : deployments.subList(0, DEPLOYMENT_CAP);
    }

    /**
     * THE one construction site for a parsed workspace (v2.45.0 review
     * find): fromJson and loadGuarded once built Workspaces separately,
     * and the second site silently dropped the imported list because a
     * compatibility constructor defaulted it — a compile error was
     * masked into a data hole. Every field a Workspace carries is read
     * HERE or nowhere.
     */
    private static Workspace parse(JSONObject root) {
        return parse(root, new ArrayList<>());
    }

    private static Workspace parse(JSONObject root, List<String> renamed) {
        return new Workspace(
                networks(root.optJSONArray("networks")),
                cappedDeployments(deployments(root.optJSONArray("deployments"))),
                cappedImported(imported(root.optJSONArray("imported"), renamed)));
    }

    /**
     * Imported contracts (v2.45.0). PARSE-TIME HEAL (the v2.36.2 law):
     * the studio keys sessions by contract name, so a keep-both merge
     * that duplicates a name would make gestures ambiguous. Until 3.4 the
     * FIRST occurrence kept the name and every later one was DROPPED with
     * only a log line — two teammates each importing a different ABI as
     * "Token" lost one of them on the next save. Now the first keeps its
     * name and a later one that differs is renamed {@code "Token (2)"}
     * (the next free number) and noted in {@code renamed}, so the studio
     * says so; an exact copy (same ABI, same address) only collapses.
     * Entries without a name or ABI are skipped.
     */
    private static List<org.nmox.studio.web3.model.ImportedContract> imported(
            JSONArray array, List<String> renamed) {
        List<org.nmox.studio.web3.model.ImportedContract> out = new ArrayList<>();
        java.util.Map<String, JSONObject> firstByName = new java.util.HashMap<>();
        java.util.Set<String> taken = new java.util.HashSet<>();
        if (array == null) {
            return out;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject entry = array.optJSONObject(i);
            if (entry != null) {
                taken.add(entry.optString("name", ""));
            }
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject entry = array.optJSONObject(i);
            if (entry == null) {
                continue;
            }
            String name = entry.optString("name", "");
            String abi = entry.optString("abi", "");
            if (name.isBlank() || abi.isBlank()) {
                continue;
            }
            JSONObject first = firstByName.putIfAbsent(name, entry);
            if (first != null) {
                if (first.optString("abi", "").equals(abi)
                        && first.optString("address", "").equals(entry.optString("address", ""))) {
                    continue; // the same import twice: nothing to keep apart
                }
                String fresh = name;
                for (int n = 2; taken.contains(fresh); n++) {
                    fresh = name + " (" + n + ")";
                }
                taken.add(fresh);
                renamed.add(name + " → " + fresh);
                LOG.log(Level.INFO, "Duplicate imported contract \"{0}\" in {1} kept as \"{2}\"",
                        new Object[]{name, FILENAME, fresh});
                name = fresh;
            }
            try {
                out.add(new org.nmox.studio.web3.model.ImportedContract(
                        name, abi, entry.optString("address", "")));
            } catch (IllegalArgumentException oversize) {
                // a hand-edited monster entry skips alone — the rest of
                // the workspace loads (v2.47.1, the skip-with-log family)
                LOG.log(Level.WARNING, "Skipping imported \"{0}\": {1}",
                        new Object[]{name, oversize.getMessage()});
            }
        }
        return out;
    }

    private static List<org.nmox.studio.web3.model.ImportedContract> cappedImported(
            List<org.nmox.studio.web3.model.ImportedContract> list) {
        return list.size() <= IMPORTED_CAP ? list : list.subList(0, IMPORTED_CAP);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
