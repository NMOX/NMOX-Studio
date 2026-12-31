package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.util.Map;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.SwingUtilities;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.nmox.studio.core.util.AskedIn;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.FAIL_RED;
import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.RP;

/**
 * The environments of a workspace: the selector, making, renaming and
 * deleting one, and the Variables dialog. A change to a secret variable is
 * handed to {@link SecretEdits}, never stored here; one that arrives while
 * another is on its way to the keychain waits for it.
 */
@Messages({
    "ApiClientTopComponent_newEnvironmentItem=New Environment…",
    "ApiClientTopComponent_renameEnvironmentItem=Rename Environment…",
    "ApiClientTopComponent_deleteEnvironmentItem=Delete Environment…",
    "ApiClientTopComponent_environmentNameInput=Environment name:",
    "ApiClientTopComponent_newEnvironmentTitle=New environment",
    "ApiClientTopComponent_renameEnvironmentTitle=Rename environment",
    "ApiClientTopComponent_deleteEnvironmentTitle=Delete environment",
    "ApiClientTopComponent_deleteEnvironmentConfirm=Delete environment \"{0}\" and its {1,choice,0#{1,number,0} variables|1#{1,number,0} variable|1<{1,number,0} variables}?",
    "ApiClientTopComponent_environmentNameBlank=An environment needs a name — nothing was changed.",
    "ApiClientTopComponent_environmentNameTaken=An environment named \"{0}\" already exists — nothing was changed.",
    "ApiClientTopComponent_environmentAdded=Created environment \"{0}\", now selected.",
    "ApiClientTopComponent_environmentDeleted=Deleted environment \"{0}\".",
    "ApiClientTopComponent_variablesTitle=Variables for \"{0}\"",
    "ApiClientTopComponent_secretHistoryTitle=A value that was in .nmoxapi.json is now a secret",
    "ApiClientTopComponent_secretHistory=From now on the file records only the name: {0}. The old value stays in the file’s history if it was ever committed; if it was, replace the credential at its provider.",
    "ApiClientTopComponent_secretsReadOnly=Nothing was changed. A secret variable cannot be stored, renamed, removed or made plain while {0} is read-only here: that file keeps its name.",
    "ApiClientTopComponent_askedElsewhere=Nothing was changed: the workspace was reloaded while the dialog was open.",
    "ApiClientTopComponent_variablesStale=These edits were not applied: the workspace was reloaded while the dialog was open. Open Variables… again.",
    "ApiClientTopComponent_plainCredentialsTitle=Variables that look like credentials are in .nmoxapi.json as plain text",
    "ApiClientTopComponent_plainCredentialsDetail=Click to open Variables… and tick Secret to move a value to this machine’s keychain: {0}."
})
final class Environments {

    private final ApiClientTopComponent window;

    Environments(ApiClientTopComponent window) {
        this.window = window;
    }

    /** EDT. The environment selector, from the model: every environment, the active one chosen. */
    void rebuildEnvironments() {
        window.withLoading(() -> {
            DefaultComboBoxModel<String> envs = new DefaultComboBoxModel<>();
            window.workspace.environments.forEach(env -> envs.addElement(env.name));
            window.envCombo.setModel(envs);
            if (window.workspace.active() != null) {
                window.envCombo.setSelectedItem(window.workspace.activeEnvironment);
            }
        });
    }

    void editEnvironment() {
        Environment env = window.workspace.active();
        if (env == null) {
            Environment fresh = newEnvironment();
            if (fresh != null) {
                // deferred a dispatch: a dialog opened while the previous one is
                // still disposing can stack behind the main window
                SwingUtilities.invokeLater(() -> editVariables(fresh));
            }
            return;
        }
        editVariables(env);
    }

    /** New / Rename / Delete for environments, on the button beside the selector. */
    void showEnvironmentsMenu(JButton anchor) {
        environmentsMenu().show(anchor, 0, anchor.getHeight());
    }

    /** What the menu holds; showing it needs a screen. */
    javax.swing.JPopupMenu environmentsMenu() {
        javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
        javax.swing.JMenuItem add = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_newEnvironmentItem());
        add.addActionListener(a -> newEnvironment());
        javax.swing.JMenuItem rename = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_renameEnvironmentItem());
        rename.addActionListener(a -> renameEnvironment());
        javax.swing.JMenuItem delete = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_deleteEnvironmentItem());
        delete.addActionListener(a -> deleteEnvironment());
        // Rename and Delete act on the environment the selector shows
        boolean any = window.workspace.active() != null;
        rename.setEnabled(any);
        delete.setEnabled(any);
        menu.add(add);
        menu.add(rename);
        menu.addSeparator();
        menu.add(delete);
        return menu;
    }

    /**
     * EDT. True, and said, when the window holds another workspace than the one a dialog was opened
     * over: a project change and a changed file do not wait for a dialog, and the answer was for
     * what was shown.
     */
    boolean reloadedSince(Workspace opened) {
        return AskedIn.reading(opened).left(window.workspace,
                () -> window.verdict(Bundle.ApiClientTopComponent_askedElsewhere(), FAIL_RED));
    }

    /** Asks a name; null when cancelled. A blank or taken name is refused out loud. */
    private String askEnvironmentName(String title, String initial, Environment renaming) {
        NotifyDescriptor.InputLine in = new NotifyDescriptor.InputLine(
                Bundle.ApiClientTopComponent_environmentNameInput(), title);
        in.setInputText(initial);
        Workspace opened = window.workspace;
        if (DialogDisplayer.getDefault().notify(in) != NotifyDescriptor.OK_OPTION || reloadedSince(opened)) {
            return null;
        }
        String name = org.nmox.studio.apiclient.api.EnvironmentEdits.clean(in.getInputText());
        if (name == null) {
            window.status(Bundle.ApiClientTopComponent_environmentNameBlank());
            return null;
        }
        if (org.nmox.studio.apiclient.api.EnvironmentEdits.taken(window.workspace, name, renaming)) {
            // the active environment is found by name: two of one name would
            // make one of them unreachable
            DialogDisplayer.getDefault().notify(new NotifyDescriptor.Message(
                    org.nmox.studio.core.util.PlainDialogs.plain(
                            Bundle.ApiClientTopComponent_environmentNameTaken(name),
                            Bundle.ApiClientTopComponent_messageA11y()),
                    NotifyDescriptor.WARNING_MESSAGE));
            return null;
        }
        return name;
    }

    /** EDT. A new, empty environment, selected; null when the user backed out. */
    private Environment newEnvironment() {
        String name = askEnvironmentName(Bundle.ApiClientTopComponent_newEnvironmentTitle(), "", null);
        Environment fresh = name == null ? null
                : org.nmox.studio.apiclient.api.EnvironmentEdits.add(window.workspace, name);
        if (fresh == null) {
            return null;
        }
        rebuildEnvironments();
        window.touch();
        window.status(Bundle.ApiClientTopComponent_environmentAdded(fresh.name));
        return fresh;
    }

    private void renameEnvironment() {
        Environment env = window.workspace.active();
        if (env == null) {
            return;
        }
        String name = askEnvironmentName(Bundle.ApiClientTopComponent_renameEnvironmentTitle(), env.name, env);
        if (name == null || !org.nmox.studio.apiclient.api.EnvironmentEdits.rename(window.workspace, env, name)) {
            return;
        }
        rebuildEnvironments();
        window.touch();
    }

    private void deleteEnvironment() {
        Environment env = window.workspace.active();
        if (env == null) {
            return;
        }
        Workspace opened = window.workspace;
        // no undo here: the collection delete's safe-default confirm (Enter lands on No)
        Object answer = DialogDisplayer.getDefault().notify(new NotifyDescriptor(
                // a secret is a variable of the environment too
                Bundle.ApiClientTopComponent_deleteEnvironmentConfirm(env.name,
                        env.variables.size() + env.secrets.size()),
                Bundle.ApiClientTopComponent_deleteEnvironmentTitle(),
                NotifyDescriptor.YES_NO_OPTION, NotifyDescriptor.QUESTION_MESSAGE,
                null, NotifyDescriptor.NO_OPTION));
        if (answer == NotifyDescriptor.YES_OPTION && !reloadedSince(opened)) {
            removeEnvironment(env);
        }
    }

    /** EDT, after the yes: the environment leaves the model, and its secrets leave the keychain. */
    void removeEnvironment(Environment env) {
        if (window.secretHold > 0) {
            window.secretEdits.afterHold.add(() -> removeEnvironment(env));
            return;
        }
        if (window.workspaceReadOnly && !env.secrets.isEmpty()) {
            window.secretEdits.refuseSecretsReadOnly(Bundle.ApiClientTopComponent_secretsReadOnly(WorkspaceIO.FILENAME));
            return;
        }
        if (!org.nmox.studio.apiclient.api.EnvironmentEdits.delete(window.workspace, env)) {
            return;
        }
        rebuildEnvironments();
        window.status(Bundle.ApiClientTopComponent_environmentDeleted(env.name));
        // its secret variables leave the keychain with it (the request
        // delete's rule, v1.200.0), but only AFTER the file is written
        // without the environment: a write that is refused brings it back,
        // and its secrets must still have their values then (commitSecrets).
        // A RENAME needs no such step: a value is filed under the
        // environment's id, not its name.
        window.secretEdits.commitSecrets(env, org.nmox.studio.apiclient.api.SecretVariables.forgetAll(env));
    }

    /**
     * The Variables dialog: a row per variable, a Secret checkbox on each.
     * It was a text area of KEY=value lines, which could not say "this one
     * is a secret" without printing it.
     *
     * <p>Opening it reads nothing from the keychain. The two things that do
     * (Show secret values, and making a secret plain) come back through the
     * reader below: off the EDT, behind any keychain write still on the save
     * lane, and answered on the EDT.
     */
    private void editVariables(Environment env) {
        VariablesPanel panel = new VariablesPanel(
                org.nmox.studio.apiclient.api.VariableEdits.rows(env),
                secretReader(env), VariablesPanel::askPlain);
        NotifyDescriptor d = new NotifyDescriptor(panel,
                Bundle.ApiClientTopComponent_variablesTitle(env.name),
                NotifyDescriptor.OK_CANCEL_OPTION, NotifyDescriptor.PLAIN_MESSAGE, null, null);
        Workspace opened = window.workspace;
        sayWhichHaveNoValue(env, panel);
        if (DialogDisplayer.getDefault().notify(d) == NotifyDescriptor.OK_OPTION) {
            panel.commitEdit();
            // not before the keychain has answered a read the dialog asked
            // for: an untick waits on one (VariablesPanel.whenAnswered)
            panel.whenAnswered(() -> closeVariables(opened, env, panel.model().plan(env)));
        }
    }

    /**
     * Tells the dialog which secrets have no value here. The names come from
     * what this machine recorded as stored, which is what Send goes by, so
     * the keychain is not asked and shows no prompt.
     */
    void sayWhichHaveNoValue(Environment env, VariablesPanel panel) {
        File dir = window.boundDir();
        String environmentId = env.id;
        java.util.Set<String> names = new java.util.LinkedHashSet<>(env.secrets);
        RP.post(() -> {
            SecretEdits.awaitKeychain(); // a value set a moment ago may still be on its way in
            names.removeAll(org.nmox.studio.apiclient.api.SecretLedger.defined(dir, environmentId, names));
            SwingUtilities.invokeLater(() -> panel.model().noValue(names));
        });
    }

    /**
     * The Variables dialog's keychain reader: off the EDT, behind any secret
     * edit still on the keychain lane, answered on the EDT.
     */
    java.util.function.BiConsumer<java.util.List<String>, java.util.function.Consumer<Map<String, String>>>
            secretReader(Environment env) {
        File dir = window.boundDir();
        String environmentId = env.id;
        return (names, answer) -> RP.post(() -> {
            SecretEdits.awaitKeychain();
            Map<String, String> values = org.nmox.studio.apiclient.api.SecretVariables.read(
                    dir, environmentId, names);
            SwingUtilities.invokeLater(() -> answer.accept(values));
        });
    }

    /**
     * EDT, on the dialog's OK. The dialog is modal, but a reload is not
     * stopped by that (the file pulse, a re-aim): the rows were then read
     * from an environment the window no longer holds, and applying them
     * would edit an object nothing saves while its keychain changes still
     * ran. Refused, in words.
     */
    void closeVariables(Workspace opened, Environment env,
            org.nmox.studio.apiclient.api.VariableEdits.Plan plan) {
        Runnable stale = () -> {
            String text = Bundle.ApiClientTopComponent_variablesStale();
            window.verdict(text, FAIL_RED);
            window.secretNotice.accept(Bundle.ApiClientTopComponent_variablesTitle(env.name), text);
        };
        if (AskedIn.reading(opened).left(window.workspace, stale)) {
            return;
        }
        if (!window.workspace.environments.contains(env)) {
            stale.run();
            return;
        }
        applyVariableEdits(env, plan);
    }

    /**
     * EDT. What the dialog's OK does: the model takes the new plain map and
     * secret names, and {@link SecretEdits#commitSecrets} carries the keychain's half
     * out around a file write made now. A read-only workspace refuses an
     * edit that touches a secret, whole and before the model changes: the
     * first cut dropped the in-memory value and skipped the keychain
     * without a word, and Send then went out with the old value.
     */
    void applyVariableEdits(Environment env, org.nmox.studio.apiclient.api.VariableEdits.Plan plan) {
        if (window.secretHold > 0) {
            Workspace edited = window.workspace;
            window.secretEdits.afterHold.add(() -> closeVariables(edited, env, plan));
            return;
        }
        if (window.workspaceReadOnly && plan.touchesSecrets(env)) {
            window.secretEdits.refuseSecretsReadOnly(Bundle.ApiClientTopComponent_secretsReadOnly(WorkspaceIO.FILENAME));
            return;
        }
        // plain in the file until this edit, secret from now on: the value
        // leaves the file, not the file's past
        java.util.List<String> wasInFile = new java.util.ArrayList<>();
        for (String name : plan.secrets()) {
            if (!env.secrets.contains(name) && !SendPath.blank(env.variables.get(name))) {
                wasInFile.add(name);
            }
        }
        org.nmox.studio.apiclient.api.VariableEdits.apply(env, plan);
        window.secretEdits.commitSecrets(env, plan.ops());
        if (!wasInFile.isEmpty()) {
            window.secretNotice.accept(Bundle.ApiClientTopComponent_secretHistoryTitle(),
                    Bundle.ApiClientTopComponent_secretHistory(String.join(", ", wasInFile)));
        }
    }

    /**
     * EDT, after a load. A workspace an older release wrote, or an import
     * made, keeps its {@code api_key} as a plain variable: plain text in a
     * file the guide says to commit. A load does not move it (a load must
     * never write to a keychain on its own, and the value would vanish from
     * a teammate's file without their doing anything); it SAYS so, names
     * the variables, and the notice opens the Variables dialog, where one
     * tick moves a value.
     *
     * <p>Said once per name per person ({@code Workspace.credentialsSaid},
     * kept with the history outside the project), not once per launch: a
     * variable left plain on purpose is not raised again.
     */
    void sayPlainCredentials() {
        if (window.workspaceReadOnly) {
            return; // nothing here can be changed until the file can be written
        }
        java.util.List<String> fresh = new java.util.ArrayList<>(
                org.nmox.studio.apiclient.api.SecretVariables.plainCredentials(window.workspace));
        fresh.removeAll(window.workspace.credentialsSaid);
        if (fresh.isEmpty()) {
            return;
        }
        window.workspace.credentialsSaid.addAll(fresh);
        window.savePersonal();
        window.credentialsNotice.accept(Bundle.ApiClientTopComponent_plainCredentialsTitle(),
                Bundle.ApiClientTopComponent_plainCredentialsDetail(String.join(", ", fresh)));
    }

    /**
     * EDT, on the notice's click: the Variables dialog of an environment
     * that HAS such a variable, the active one first. The dialog's title
     * names the environment, so opening another than the selector shows is
     * said, not sprung.
     */
    void editPlainCredentials() {
        Environment active = window.workspace.active();
        java.util.List<Environment> order = new java.util.ArrayList<>();
        if (active != null) {
            order.add(active);
        }
        order.addAll(window.workspace.environments);
        for (Environment env : order) {
            for (String name : env.variables.keySet()) {
                if (!env.secrets.contains(name)
                        && org.nmox.studio.apiclient.api.CredentialNames.looksLikeCredential(name)) {
                    editVariables(env);
                    return;
                }
            }
        }
        editEnvironment(); // they were dealt with meanwhile: the door still opens
    }
}
