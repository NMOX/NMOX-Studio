package org.nmox.studio.apiclient.ui;

import java.awt.BorderLayout;
import java.util.List;
import java.util.Map;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.core.util.PlainText;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.RP;

/**
 * What comes into API Studio from another tool's file or a pasted command,
 * and what goes out as an {@code .http} file. Every importer reads its file
 * off the event thread, merges on it, and ends in {@link #reportImport}; one
 * that brings secret variables hands them to {@link SecretEdits}.
 */
@Messages({
    "ApiClientTopComponent_importCurlItem=curl command…",
    "ApiClientTopComponent_importHttpItem=.http / .rest file…",
    "ApiClientTopComponent_importOpenApiItem=OpenAPI 3 (JSON/YAML)…",
    "ApiClientTopComponent_importPostmanItem=Postman Collection…",
    "ApiClientTopComponent_importPostmanEnvItem=Postman Environment…",
    "ApiClientTopComponent_importInsomniaItem=Insomnia Export…",
    "ApiClientTopComponent_importHarItem=HAR capture…",
    "ApiClientTopComponent_exportHttpItem=Export collection to .http…",
    // the menu item is PlainText.plain-guarded at the call site, so the
    // library file's name may lead the value without the <html> sniff
    "ApiClientTopComponent_libraryItem={0} · library",
    "ApiClientTopComponent_importHttpTitle=Import .http file",
    "ApiClientTopComponent_httpFilesFilter=.http / .rest request files",
    "ApiClientTopComponent_importOpenApiTitle=Import OpenAPI 3 (JSON or YAML)",
    "ApiClientTopComponent_openApiFilesFilter=OpenAPI documents",
    "ApiClientTopComponent_importPostmanTitle=Import Postman Collection (v2.1)",
    "ApiClientTopComponent_postmanFilesFilter=Postman collections",
    "ApiClientTopComponent_importPostmanEnvTitle=Import Postman Environment",
    "ApiClientTopComponent_postmanEnvFilesFilter=Postman environments",
    "ApiClientTopComponent_importInsomniaTitle=Import Insomnia Export (v4 JSON)",
    "ApiClientTopComponent_insomniaFilesFilter=Insomnia exports",
    "ApiClientTopComponent_importHarTitle=Import HAR capture",
    "ApiClientTopComponent_harFilesFilter=HAR captures",
    "ApiClientTopComponent_exportHttpTitle=Export \"{0}\" as .http",
    "ApiClientTopComponent_httpExportFilesFilter=.http request files",
    "ApiClientTopComponent_importedNamed=Imported \"{0}\": {1,choice,0#{1,number,0} requests|1#{1,number,0} request|1<{1,number,0} requests}",
    "ApiClientTopComponent_importedCount=Imported {0,choice,0#{0,number,0} requests|1#{0,number,0} request|1<{0,number,0} requests}",
    "ApiClientTopComponent_importedFromCapture=Imported {0,choice,0#{0,number,0} requests|1#{0,number,0} request|1<{0,number,0} requests} from the capture",
    "ApiClientTopComponent_variablesInto=, {0,choice,0#{0,number,0} variables|1#{0,number,0} variable|1<{0,number,0} variables} into {1}",
    "ApiClientTopComponent_createdEnvironment=Created environment \"{0}\": {1,choice,0#{1,number,0} variables|1#{1,number,0} variable|1<{1,number,0} variables}",
    "ApiClientTopComponent_updatedEnvironment=Updated environment \"{0}\": {1,choice,0#{1,number,0} variables|1#{1,number,0} variable|1<{1,number,0} variables} added (existing values kept)",
    "ApiClientTopComponent_nothingToExport=Nothing to export — select a collection with requests.",
    "ApiClientTopComponent_exported=Exported {0,choice,0#{0,number,0} requests|1#{0,number,0} request|1<{0,number,0} requests} to {1} — auth stays in your keychain, the file says what to re-add.",
    "ApiClientTopComponent_pasteCurl=Paste a curl command:",
    "ApiClientTopComponent_importCurlTitle=Import curl",
    "ApiClientTopComponent_importedRequest=Imported \"{0}\"."
})
final class ImportExport {

    private final ApiClientTopComponent window;

    ImportExport(ApiClientTopComponent window) {
        this.window = window;
    }

    /** EDT. The selector shows what an import added. */
    private void rebuildEnvironments() {
        window.envs.rebuildEnvironments();
    }

    /**
     * The Import… menu: the format family, the export, and — when
     * {@code ~/.nmox/api-library.d} has entries — the library section
     * (v1.297.0). A library item imports through the exact
     * {@link #importHttpFrom} implementation the chooser and the editor
     * gesture share, so the off-EDT read, the refusals, and the
     * secrets-law Authorization lift reach it by construction.
     */
    void showImportMenu(javax.swing.JButton anchor,
            java.util.List<org.nmox.studio.apiclient.api.HttpLibrary.Entry> library) {
        javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
        javax.swing.JMenuItem curl = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_importCurlItem());
        curl.addActionListener(a -> importCurl());
        javax.swing.JMenuItem http = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_importHttpItem());
        http.addActionListener(a -> importHttpFile());
        javax.swing.JMenuItem openapi = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_importOpenApiItem());
        openapi.addActionListener(a -> importOpenApi());
        javax.swing.JMenuItem postman = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_importPostmanItem());
        postman.addActionListener(a -> importPostman());
        javax.swing.JMenuItem postmanEnv = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_importPostmanEnvItem());
        postmanEnv.addActionListener(a -> importPostmanEnv());
        javax.swing.JMenuItem insomnia = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_importInsomniaItem());
        insomnia.addActionListener(a -> importInsomnia());
        javax.swing.JMenuItem har = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_importHarItem());
        har.addActionListener(a -> importHar());
        javax.swing.JMenuItem export = new javax.swing.JMenuItem(
                Bundle.ApiClientTopComponent_exportHttpItem());
        export.addActionListener(a -> exportHttp());
        menu.add(curl);
        menu.add(http);
        menu.add(openapi);
        menu.add(postman);
        menu.add(postmanEnv);
        menu.add(insomnia);
        menu.add(har);
        if (!library.isEmpty()) {
            menu.addSeparator();
            for (org.nmox.studio.apiclient.api.HttpLibrary.Entry entry : library) {
                javax.swing.JMenuItem item =
                        new javax.swing.JMenuItem(PlainText.plain(Bundle.ApiClientTopComponent_libraryItem(entry.name())));
                item.setToolTipText(PlainText.plain(entry.file().getAbsolutePath()));
                item.addActionListener(a -> importHttpFrom(entry.file()));
                menu.add(item);
            }
        }
        menu.addSeparator();
        menu.add(export);
        menu.show(anchor, 0, anchor.getHeight());
    }

    /** Import a REST Client .http/.rest file as a whole collection. */
    private void importHttpFile() {
        org.nmox.studio.apiclient.model.ApiModel.Workspace opened = window.workspace;
        java.io.File file = new org.openide.filesystems.FileChooserBuilder(
                ApiClientTopComponent.class)
                .setTitle(Bundle.ApiClientTopComponent_importHttpTitle())
                .setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                        Bundle.ApiClientTopComponent_httpFilesFilter(), "http", "rest"))
                .showOpenDialog();
        if (file == null || window.envs.reloadedSince(opened)) {
            return;
        }
        importHttpFrom(file);
    }

    /**
     * The one .http import implementation, shared by the chooser path
     * above and the editor gesture ({@link ApiClientTopComponent#importHttpFileFromEditor}) —
     * a fix to either (the off-EDT read law, refusals, the secrets-law
     * Authorization lift in the codec) reaches both by construction.
     */
    void importHttpFrom(java.io.File file) {
        // read + parse off the EDT (the v1.108.0 Load-Patch law), apply on it
        java.io.File from = window.boundDir();
        RP.post(() -> {
            org.nmox.studio.apiclient.api.HttpFileCodec.Imported got;
            try {
                String text = java.nio.file.Files.readString(file.toPath());
                got = org.nmox.studio.apiclient.api.HttpFileCodec.parse(text);
            } catch (java.io.IOException | IllegalArgumentException ex) {
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.DialogDisplayer.getDefault().notify(
                                new org.openide.NotifyDescriptor.Message(org.nmox.studio.core.util.PlainDialogs.plain(ex.getMessage(), Bundle.ApiClientTopComponent_messageA11y()),
                                        org.openide.NotifyDescriptor.ERROR_MESSAGE)));
                return;
            }
            java.awt.EventQueue.invokeLater(() -> stillIn(from, () -> applyHttpImport(file, got)));
        });
    }

    /** EDT: what was read lands in the project it was asked for, or nowhere, and that is said. */
    private void stillIn(java.io.File from, Runnable land) {
        if (!org.nmox.studio.core.util.AskedIn.project(from).left(window.boundDir(), () -> window.verdict(
                Bundle.ApiClientTopComponent_askedElsewhere(), ApiClientTopComponent.FAIL_RED))) {
            land.run();
        }
    }

    /** Import an OpenAPI 3 JSON document as a whole collection. */
    private void importOpenApi() {
        org.nmox.studio.apiclient.model.ApiModel.Workspace opened = window.workspace;
        java.io.File file = new org.openide.filesystems.FileChooserBuilder(
                ApiClientTopComponent.class)
                .setTitle(Bundle.ApiClientTopComponent_importOpenApiTitle())
                .setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                        Bundle.ApiClientTopComponent_openApiFilesFilter(), "json", "yaml", "yml"))
                .showOpenDialog();
        if (file == null || window.envs.reloadedSince(opened)) {
            return;
        }
        java.io.File from = window.boundDir();
        RP.post(() -> {
            org.nmox.studio.apiclient.api.OpenApiCodec.Imported got;
            try {
                got = org.nmox.studio.apiclient.api.OpenApiCodec.parse(
                        java.nio.file.Files.readString(file.toPath()));
            } catch (java.io.IOException | IllegalArgumentException ex) {
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.DialogDisplayer.getDefault().notify(
                                new org.openide.NotifyDescriptor.Message(org.nmox.studio.core.util.PlainDialogs.plain(ex.getMessage(), Bundle.ApiClientTopComponent_messageA11y()),
                                        org.openide.NotifyDescriptor.ERROR_MESSAGE)));
                return;
            }
            java.awt.EventQueue.invokeLater(() -> stillIn(from, () -> applyCollectionImport(got.title(), got.requests(),
                    got.variables(), got.secrets(), got.notes(), false)));
        });
    }

    private void applyHttpImport(java.io.File file,
            org.nmox.studio.apiclient.api.HttpFileCodec.Imported got) {
        // file-level @vars go where every import's variables go (ImportMerge)
        applyCollectionImport(file.getName(), got.requests(), got.variables(), got.notes(), true);
    }

    /**
     * EDT. Where every whole-collection import lands — .http, OpenAPI,
     * Postman, Insomnia, HAR — so the five of them cannot drift apart
     * again: the requests become a collection, the variables go where
     * {@link org.nmox.studio.apiclient.api.ImportMerge} says (and the
     * environment selector is rebuilt when that made or chose one — it
     * never was, so an environment an import created could not be picked
     * until a reload), and everything the importer could not bring across
     * whole goes to {@link #reportImport}.
     *
     * @param anonymous the collection is named after a file the user just
     *        picked, so the summary counts requests instead of repeating it
     */
    void applyCollectionImport(String name, java.util.List<Request> requests,
            Map<String, String> variables, java.util.List<String> importerNotes, boolean anonymous) {
        applyCollectionImport(name, requests, variables, java.util.Set.of(), importerNotes, anonymous);
    }

    /**
     * @param markedSecret variables that are secret whatever they are called
     *        (a Postman API key's, by its auth kind)
     */
    void applyCollectionImport(String name, java.util.List<Request> requests,
            Map<String, String> variables, java.util.Set<String> markedSecret,
            java.util.List<String> importerNotes, boolean anonymous) {
        if (window.secretHold > 0) {
            // an earlier secret edit is between the keychain and the file
            window.secretEdits.afterHold.add(() -> applyCollectionImport(name, requests, variables, markedSecret,
                    importerNotes, anonymous));
            return;
        }
        if (window.secretEdits.refusedReadOnly(org.nmox.studio.apiclient.api.ImportMerge.secretNames(variables, markedSecret))) {
            return;
        }
        Collection c = new Collection();
        c.name = name;
        c.requests.addAll(requests);
        window.workspace.collections.add(c);
        org.nmox.studio.apiclient.api.ImportMerge.Outcome merged =
                org.nmox.studio.apiclient.api.ImportMerge.variables(window.workspace, name, variables, markedSecret);
        if (merged.environmentsChanged()) {
            rebuildEnvironments();
        }
        window.collections.rebuildTree();
        window.current = c.requests.get(0);
        window.collections.restoreSelection();
        window.noteHomes(c.requests);
        // a variable that arrived as a secret: its value goes to the keychain,
        // then the file is written, now (commitSecrets); with none, the
        // debounce is armed as for any edit
        window.secretEdits.commitSecrets(merged.target(), merged.ops());
        StringBuilder msg = new StringBuilder(anonymous
                ? Bundle.ApiClientTopComponent_importedCount(c.requests.size())
                : Bundle.ApiClientTopComponent_importedNamed(c.name, c.requests.size()));
        if (merged.added() > 0) {
            msg.append(Bundle.ApiClientTopComponent_variablesInto(merged.added(), merged.target().name));
        }
        // where the variables went leads: it decides what every request resolves to
        java.util.List<String> notes = new java.util.ArrayList<>(merged.notes());
        notes.addAll(importerNotes);
        reportImport(msg.append('.').toString(), notes);
    }

    /**
     * EDT. The one end of every import. The strip gets the summary and, when
     * the importer left notes, the fact that a report exists; the notes
     * themselves are shown until the user closes them
     * ({@link ImportReport}) — they used to be joined into the strip, which
     * clears after {@link ApiClientTopComponent#NOTICE_MILLIS}.
     */
    private void reportImport(String summary, java.util.List<String> notes) {
        window.status(ImportReport.stripLine(summary, notes));
        if (!notes.isEmpty()) {
            // deferred a dispatch: a dialog opened while the file chooser is
            // still disposing can stack behind the main window
            SwingUtilities.invokeLater(() -> window.reportDialog.accept(summary, notes));
        }
    }

    /** Import a Postman Collection v2.x export as a whole collection. */
    private void importPostman() {
        org.nmox.studio.apiclient.model.ApiModel.Workspace opened = window.workspace;
        java.io.File file = new org.openide.filesystems.FileChooserBuilder(
                ApiClientTopComponent.class)
                .setTitle(Bundle.ApiClientTopComponent_importPostmanTitle())
                .setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                        Bundle.ApiClientTopComponent_postmanFilesFilter(), "json", "postman_collection"))
                .showOpenDialog();
        if (file == null || window.envs.reloadedSince(opened)) {
            return;
        }
        java.io.File from = window.boundDir();
        RP.post(() -> {
            org.nmox.studio.apiclient.api.PostmanCodec.Imported got;
            try {
                got = org.nmox.studio.apiclient.api.PostmanCodec.parse(
                        java.nio.file.Files.readString(file.toPath()));
            } catch (java.io.IOException | IllegalArgumentException ex) {
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.DialogDisplayer.getDefault().notify(
                                new org.openide.NotifyDescriptor.Message(org.nmox.studio.core.util.PlainDialogs.plain(ex.getMessage(), Bundle.ApiClientTopComponent_messageA11y()),
                                        org.openide.NotifyDescriptor.ERROR_MESSAGE)));
                return;
            }
            java.awt.EventQueue.invokeLater(() -> stillIn(from, () -> applyCollectionImport(got.name(), got.requests(),
                    got.variables(), got.secrets(), got.notes(), false)));
        });
    }

    /**
     * Export the selected collection as a .http file — the other half
     * of the v1.166.0 import. Auth never leaves the keychain; the file
     * says so per request.
     */
    private void exportHttp() {
        Collection c = window.collections.selectedCollection();
        if (c == null || c.requests.isEmpty()) {
            window.status(Bundle.ApiClientTopComponent_nothingToExport());
            return;
        }
        java.io.File file = new org.openide.filesystems.FileChooserBuilder(
                ApiClientTopComponent.class)
                .setTitle(Bundle.ApiClientTopComponent_exportHttpTitle(c.name))
                .setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                        Bundle.ApiClientTopComponent_httpExportFilesFilter(), "http", "rest"))
                .showSaveDialog();
        if (file == null) {
            return;
        }
        java.io.File target = file.getName().contains(".") ? file
                : new java.io.File(file.getParentFile(), file.getName() + ".http");
        String text = org.nmox.studio.apiclient.api.HttpFileCodec.render(c);
        int n = c.requests.size();
        RP.post(() -> {
            try {
                java.nio.file.Files.writeString(target.toPath(), text);
            } catch (java.io.IOException ex) {
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.DialogDisplayer.getDefault().notify(
                                new org.openide.NotifyDescriptor.Message(org.nmox.studio.core.util.PlainDialogs.plain(ex.getMessage(), Bundle.ApiClientTopComponent_messageA11y()),
                                        org.openide.NotifyDescriptor.ERROR_MESSAGE)));
                return;
            }
            java.awt.EventQueue.invokeLater(() -> window.status(
                    Bundle.ApiClientTopComponent_exported(n, target.getName())));
        });
    }

    /**
     * Import a Postman environment into an API Studio environment. A value
     * Postman marks secret, or whose name says credential, becomes a secret
     * variable: the name in .nmoxapi.json, the value in the keychain
     * (it used to be left out, or imported as plain text and named).
     * Same-name merges never clobber what is already set, secret or plain.
     */
    private void importPostmanEnv() {
        org.nmox.studio.apiclient.model.ApiModel.Workspace opened = window.workspace;
        java.io.File file = new org.openide.filesystems.FileChooserBuilder(
                ApiClientTopComponent.class)
                .setTitle(Bundle.ApiClientTopComponent_importPostmanEnvTitle())
                .setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                        Bundle.ApiClientTopComponent_postmanEnvFilesFilter(), "json", "postman_environment"))
                .showOpenDialog();
        if (file == null || window.envs.reloadedSince(opened)) {
            return;
        }
        java.io.File from = window.boundDir();
        RP.post(() -> {
            org.nmox.studio.apiclient.api.PostmanCodec.ImportedEnvironment got;
            try {
                got = org.nmox.studio.apiclient.api.PostmanCodec.parseEnvironment(
                        java.nio.file.Files.readString(file.toPath()));
            } catch (java.io.IOException | IllegalArgumentException ex) {
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.DialogDisplayer.getDefault().notify(
                                new org.openide.NotifyDescriptor.Message(org.nmox.studio.core.util.PlainDialogs.plain(ex.getMessage(), Bundle.ApiClientTopComponent_messageA11y()),
                                        org.openide.NotifyDescriptor.ERROR_MESSAGE)));
                return;
            }
            java.awt.EventQueue.invokeLater(() -> stillIn(from, () -> applyEnvironmentImport(got)));
        });
    }

    /** Import an Insomnia v4 export as a whole collection. */
    private void importInsomnia() {
        org.nmox.studio.apiclient.model.ApiModel.Workspace opened = window.workspace;
        java.io.File file = new org.openide.filesystems.FileChooserBuilder(
                ApiClientTopComponent.class)
                .setTitle(Bundle.ApiClientTopComponent_importInsomniaTitle())
                .setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                        Bundle.ApiClientTopComponent_insomniaFilesFilter(), "json"))
                .showOpenDialog();
        if (file == null || window.envs.reloadedSince(opened)) {
            return;
        }
        java.io.File from = window.boundDir();
        RP.post(() -> {
            org.nmox.studio.apiclient.api.InsomniaCodec.Imported got;
            try {
                got = org.nmox.studio.apiclient.api.InsomniaCodec.parse(
                        java.nio.file.Files.readString(file.toPath()));
            } catch (java.io.IOException | IllegalArgumentException ex) {
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.DialogDisplayer.getDefault().notify(
                                new org.openide.NotifyDescriptor.Message(org.nmox.studio.core.util.PlainDialogs.plain(ex.getMessage(), Bundle.ApiClientTopComponent_messageA11y()),
                                        org.openide.NotifyDescriptor.ERROR_MESSAGE)));
                return;
            }
            java.awt.EventQueue.invokeLater(() -> stillIn(from, () -> applyCollectionImport(got.name(), got.requests(),
                    got.variables(), got.secrets(), got.notes(), false)));
        });
    }

    /** Import a browser HAR capture — the Network tab becomes requests. */
    private void importHar() {
        org.nmox.studio.apiclient.model.ApiModel.Workspace opened = window.workspace;
        java.io.File file = new org.openide.filesystems.FileChooserBuilder(
                ApiClientTopComponent.class)
                .setTitle(Bundle.ApiClientTopComponent_importHarTitle())
                .setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                        Bundle.ApiClientTopComponent_harFilesFilter(), "har", "json"))
                .showOpenDialog();
        if (file == null || window.envs.reloadedSince(opened)) {
            return;
        }
        java.io.File from = window.boundDir();
        RP.post(() -> {
            org.nmox.studio.apiclient.api.HarCodec.Imported got;
            try {
                got = org.nmox.studio.apiclient.api.HarCodec.parse(
                        java.nio.file.Files.readString(file.toPath()));
            } catch (java.io.IOException | IllegalArgumentException ex) {
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.DialogDisplayer.getDefault().notify(
                                new org.openide.NotifyDescriptor.Message(org.nmox.studio.core.util.PlainDialogs.plain(ex.getMessage(), Bundle.ApiClientTopComponent_messageA11y()),
                                        org.openide.NotifyDescriptor.ERROR_MESSAGE)));
                return;
            }
            java.awt.EventQueue.invokeLater(() -> stillIn(from, () -> applyHarImport(file, got)));
        });
    }

    /**
     * EDT. An imported environment is the one the user came for: it is
     * selected, and the selector is rebuilt so it can be seen at all (it
     * never was — a new environment stayed unpickable until the workspace
     * was reloaded).
     */
    void applyEnvironmentImport(org.nmox.studio.apiclient.api.PostmanCodec.ImportedEnvironment got) {
        if (window.secretHold > 0) {
            window.secretEdits.afterHold.add(() -> applyEnvironmentImport(got));
            return;
        }
        if (window.secretEdits.refusedReadOnly(org.nmox.studio.apiclient.api.ImportMerge.secretNames(got.values(), got.secrets()))) {
            return;
        }
        org.nmox.studio.apiclient.api.ImportMerge.Outcome merged =
                org.nmox.studio.apiclient.api.ImportMerge.environment(window.workspace, got.name(), got.values(),
                        got.secrets());
        rebuildEnvironments();
        window.secretEdits.commitSecrets(merged.target(), merged.ops());
        String summary = (merged.created()
                ? Bundle.ApiClientTopComponent_createdEnvironment(merged.target().name, merged.added())
                : Bundle.ApiClientTopComponent_updatedEnvironment(merged.target().name, merged.added())) + ".";
        java.util.List<String> notes = new java.util.ArrayList<>(merged.notes());
        notes.addAll(got.notes());
        reportImport(summary, notes);
    }

    /** EDT. A capture has no variables and names itself after its file. */
    private void applyHarImport(java.io.File file, org.nmox.studio.apiclient.api.HarCodec.Imported got) {
        Collection c = new Collection();
        c.name = file.getName();
        c.requests.addAll(got.requests());
        window.workspace.collections.add(c);
        window.collections.rebuildTree();
        window.current = c.requests.get(0);
        window.collections.restoreSelection();
        window.noteHomes(c.requests);
        window.touch();
        reportImport(Bundle.ApiClientTopComponent_importedFromCapture(c.requests.size()) + ".", got.notes());
    }

    /** Paste a curl command, get a saved request — the reverse of Copy curl. */
    private void importCurl() {
        javax.swing.JTextArea area = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new javax.swing.JTextArea(8, 60));
        area.setLineWrap(true);
        javax.swing.JPanel panel = new javax.swing.JPanel(new BorderLayout(0, 6));
        panel.add(new JLabel(Bundle.ApiClientTopComponent_pasteCurl()), BorderLayout.NORTH);
        panel.add(new JScrollPane(area), BorderLayout.CENTER);
        org.openide.DialogDescriptor dd = new org.openide.DialogDescriptor(
                panel, Bundle.ApiClientTopComponent_importCurlTitle());
        org.nmox.studio.apiclient.model.ApiModel.Workspace opened = window.workspace;
        if (org.openide.DialogDisplayer.getDefault().notify(dd)
                != org.openide.DialogDescriptor.OK_OPTION || window.envs.reloadedSince(opened)) {
            return;
        }
        org.nmox.studio.apiclient.api.CurlCodec.Imported got;
        try {
            got = org.nmox.studio.apiclient.api.CurlCodec.parse(area.getText());
        } catch (IllegalArgumentException ex) {
            org.openide.DialogDisplayer.getDefault().notify(
                    new org.openide.NotifyDescriptor.Message(
                            org.nmox.studio.core.util.PlainDialogs.plain(ex.getMessage(), Bundle.ApiClientTopComponent_messageA11y()), org.openide.NotifyDescriptor.ERROR_MESSAGE));
            return;
        }
        Collection c = window.collections.selectedCollection();
        if (c == null) {
            if (window.workspace.collections.isEmpty()) {
                window.collections.addCollection();
            }
            c = window.workspace.collections.get(window.workspace.collections.size() - 1);
        }
        c.requests.add(got.request());
        window.collections.rebuildTree();
        window.current = got.request();
        window.collections.restoreSelection();
        window.noteHomes(List.of(got.request()));
        window.touch();
        reportImport(Bundle.ApiClientTopComponent_importedRequest(got.request().name), got.notes());
    }
}
