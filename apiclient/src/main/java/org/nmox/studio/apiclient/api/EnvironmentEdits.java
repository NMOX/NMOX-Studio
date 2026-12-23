package org.nmox.studio.apiclient.api;

import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

/**
 * New, rename, delete for environments — the model half of the door beside
 * the environment selector.
 *
 * <p>There was no such door: the one environment a workspace started with
 * was the only one it could ever have, short of importing a Postman
 * environment or editing {@code .nmoxapi.json} by hand, and "switch
 * environments instead of editing URLs" is the reason environments exist.
 *
 * <p>The active environment is found BY NAME ({@link Workspace#active}), so
 * a name is an identity: two environments may not share one, and a rename
 * of the active environment moves {@code activeEnvironment} with it. Each
 * edit refuses by returning false/null and changing nothing; the window
 * says why.
 */
public final class EnvironmentEdits {

    private EnvironmentEdits() {
    }

    /** The name as it would be stored, or null when it is blank. */
    public static String clean(String name) {
        return name == null || name.isBlank() ? null : name.trim();
    }

    public static boolean taken(Workspace w, String name, Environment except) {
        for (Environment e : w.environments) {
            if (e != except && e.name.equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** A new, empty, ACTIVE environment — or null when the name is blank or taken. */
    public static Environment add(Workspace w, String name) {
        String clean = clean(name);
        if (clean == null || taken(w, clean, null)) {
            return null;
        }
        Environment fresh = new Environment();
        fresh.name = clean;
        w.environments.add(fresh);
        w.activeEnvironment = clean;
        return fresh;
    }

    /** False when the name is blank or another environment has it; the active pointer follows. */
    public static boolean rename(Workspace w, Environment env, String name) {
        String clean = clean(name);
        if (env == null || clean == null || taken(w, clean, env)) {
            return false;
        }
        boolean wasActive = env.name.equals(w.activeEnvironment);
        env.name = clean;
        if (wasActive) {
            w.activeEnvironment = clean;
        }
        return true;
    }

    /**
     * Removes it. When it was the active one the first that remains becomes
     * active — the selector always shows one, and requests must resolve
     * against the one on screen — or none when none remain.
     */
    public static boolean delete(Workspace w, Environment env) {
        if (env == null || !w.environments.remove(env)) {
            return false;
        }
        if (w.active() == null) {
            w.activeEnvironment = w.environments.isEmpty() ? "" : w.environments.get(0).name;
        }
        return true;
    }
}
