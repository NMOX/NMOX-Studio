package org.nmox.studio.rack.docker;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import org.nmox.studio.core.util.AskedIn;
import org.nmox.studio.core.util.AtomicFiles;
import org.nmox.studio.core.util.PlainTables;
import org.nmox.studio.rack.devices.ProjectInspector;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.service.RackService;

/**
 * The Docker window's Dockerize tab: a Dockerfile, its ignore file and a
 * compose file made from what the project holds, shown first and then
 * written into the project.
 */
final class DockerizeTab {

    private final DockerPanelTopComponent window;

    final JTextArea dockerfilePreview = DockerPanelTopComponent.preview(Bundle.DockerPanelTopComponent_dockerfilePreview());
    private final JTextArea ignorePreview = DockerPanelTopComponent.preview(Bundle.DockerPanelTopComponent_ignorePreview());
    private final JTextArea composePreview = DockerPanelTopComponent.preview(Bundle.DockerPanelTopComponent_composePreview());
    final JLabel dockerizeInfo = new JLabel(" ");
    private Map<String, String> dockerizeFiles = Map.of();
    /** The project {@link #dockerizeFiles} was made for; null until there is a preview. EDT. */
    private File previewed;
    /** The project the newest preview was asked for; its result may still be on its way. EDT. */
    private File wanted;
    /**
     * Detected-toolchain generator plus any ~/.nmox/dockerize.d recipes
     * (v1.301.0). Item 0 is always the built-in; DockerRecipes.Recipe
     * entries follow. Selecting re-previews; Write writes what previews.
     */
    private final javax.swing.JComboBox<Object> recipeCombo = new javax.swing.JComboBox<>();

    /** While the window shows, the preview is the open project's; a hidden window reads no project. */
    private final Rack.Listener follower = new Rack.Listener() {
        @Override
        public void projectChanged() {
            SwingUtilities.invokeLater(() -> {
                if (showing) {
                    follow();
                }
            });
        }
    };
    private boolean showing;

    DockerizeTab(DockerPanelTopComponent window) {
        this.window = window;
        this.container = window::dockerizeCommand;
    }

    Component build() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(DockerPanelTopComponent.BG);
        dockerizeInfo.setForeground(DockerPanelTopComponent.TEXT);
        dockerizeInfo.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        JPanel north = new JPanel(new BorderLayout());
        north.setBackground(DockerPanelTopComponent.BG);
        north.add(dockerizeInfo, BorderLayout.CENTER);
        recipeCombo.setToolTipText(Bundle.DockerPanelTopComponent_recipeTooltip());
        // a drop-in recipe's name is external; a list renderer would paint an
        // <html>-led one as markup, so the combo html-disables its renderer
        recipeCombo.setRenderer(PlainTables.plain(new javax.swing.DefaultListCellRenderer()));
        recipeCombo.addActionListener(e -> regenerateDockerize());
        JPanel comboHolder = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 4));
        comboHolder.setBackground(DockerPanelTopComponent.BG);
        comboHolder.add(recipeCombo);
        north.add(comboHolder, BorderLayout.LINE_END);
        p.add(north, BorderLayout.NORTH);

        JTabbedPane previews = new JTabbedPane();
        previews.addTab("Dockerfile", DockerPanelTopComponent.wrap(dockerfilePreview));
        previews.addTab(".dockerignore", DockerPanelTopComponent.wrap(ignorePreview));
        previews.addTab("compose.yaml", DockerPanelTopComponent.wrap(composePreview));
        p.add(previews, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 4));
        actions.setBackground(DockerPanelTopComponent.BG);
        actions.add(window.btn(Bundle.DockerPanelTopComponent_regenerate(), this::regenerateDockerize));
        actions.add(window.btn(Bundle.DockerPanelTopComponent_writeFiles(), this::writeDockerizeFiles));
        actions.add(window.btn(Bundle.DockerPanelTopComponent_buildImage(), () -> window.dockerizeCommand("build", "-t", imageName(), ".")));
        actions.add(window.btn(Bundle.DockerPanelTopComponent_runContainer(), this::runContainer));
        p.add(actions, BorderLayout.SOUTH);
        // No regenerate here: this panel opens at startup, so construction
        // happens behind the selected tab and the detect walk would run for
        // previews nobody can see. First show generates them (the DB Studio
        // Docker-offer idiom); Regenerate stays for re-runs.
        return p;
    }

    void showing() {
        if (!showing) {
            showing = true;
            RackService.getDefault().getRack().addListener(follower);
        }
        follow();
    }

    private void follow() {
        if (!projectDir().equals(wanted)) {
            regenerateDockerize();
        }
    }

    void hidden() {
        showing = false;
        RackService.getDefault().getRack().removeListener(follower);
    }

    static File projectDir() {
        return RackService.getDefault().getRack().getProjectDir();
    }

    private String imageName() {
        return projectDir().getName().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_-]", "-");
    }

    /**
     * The port depends on what the project holds, which is read on the lane.
     * The container is for the project the button was pressed in: when
     * another is open by then, nothing runs, and the status line says so.
     */
    private void runContainer() {
        File dir = projectDir();
        String image = imageName();
        DOCKERIZE_RP.post(() -> {
            int port = DockerizeGenerator.defaultPort(ProjectInspector.detectKind(dir), DockerizeGenerator.buildsStatic(dir));
            SwingUtilities.invokeLater(() -> {
                if (!AskedIn.project(dir).left(projectDir(), () -> window.status(Bundle.DockerPanelTopComponent_noContainer()))) {
                    container.accept(new String[]{"run", "-d", "--name", image + "-dev", "-p", port + ":" + port, image});
                }
            });
        });
    }

    /** Takes {@code docker run}'s words. A test listens here. */
    java.util.function.Consumer<String[]> container;

    /** Detection walks the project directory; keep it off the EDT. */
    static final org.openide.util.RequestProcessor DOCKERIZE_RP =
            new org.openide.util.RequestProcessor("nmox-dockerize", 1, true);

    private void regenerateDockerize() {
        // detectKind + buildsStatic walk the project directory; on a $HOME aim
        // that would touch the TCC-protected folders on the EDT during startup
        // (this panel opens at startup). Detect on the background thread and
        // apply the previews on the EDT. The drop-in recipe scan rides the
        // same lane (the v1.33.1 law).
        File dir = projectDir();
        wanted = dir;
        Object selected = recipeCombo.getSelectedItem();
        DOCKERIZE_RP.post(() -> {
            ProjectInspector.ProjectKind kind = ProjectInspector.detectKind(dir);
            boolean statics = DockerizeGenerator.buildsStatic(dir);
            String image = dir.getName().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_-]", "-");
            int port = DockerizeGenerator.defaultPort(kind, statics);
            DockerRecipes.Loaded loaded = DockerRecipes.load();
            Map<String, String> files;
            String source;
            java.util.Optional<DockerRecipes.Recipe> fresh =
                    selected instanceof DockerRecipes.Recipe recipe
                            ? DockerRecipes.findByName(loaded.recipes(), recipe.name())
                            : java.util.Optional.empty();
            if (fresh.isPresent()) {
                // ALWAYS the fresh on-disk parse: Regenerate must show edits,
                // and a deleted recipe falls through to the detected branch
                files = DockerRecipes.materialize(fresh.get(), image);
                source = Bundle.DockerPanelTopComponent_sourceRecipe(fresh.get().name());
            } else {
                // the recipe follows what the project HOLDS (its package manager,
                // its lockfile, its entry), read here on the background lane
                files = DockerizeGenerator.generate(kind, image, DockerizeGenerator.inspect(dir, kind));
                source = Bundle.DockerPanelTopComponent_sourceDetected(kind)
                        + (statics ? Bundle.DockerPanelTopComponent_sourceStaticSuffix() : "");
            }
            SwingUtilities.invokeLater(() -> {
                previewed = dir;
                dockerizeFiles = files;
                refillRecipeCombo(kind, loaded, selected);
                dockerizeInfo.setText(Bundle.DockerPanelTopComponent_dockerizeInfo(dir.getName(), source, image, String.valueOf(port)));
                dockerfilePreview.setText(files.getOrDefault("Dockerfile", ""));
                ignorePreview.setText(files.getOrDefault(".dockerignore", ""));
                // a project with a stack of its own gets Dockerize's under another
                // name, and that file's first lines say why
                composePreview.setText(files.getOrDefault(DockerizeGenerator.COMPOSE,
                        files.getOrDefault(DockerizeGenerator.SIDE_COMPOSE, "")));
                for (DockerRecipes.Skipped skip : loaded.skipped()) {
                    org.openide.awt.StatusDisplayer.getDefault().setStatusText(
                            Bundle.DockerPanelTopComponent_recipeSkipped(skip.file(), skip.reason()));
                }
            });
        });
    }

    /**
     * Rebuilds the combo (built-in first, recipes after) without firing
     * the selection listener back into {@link #regenerateDockerize} — a
     * refill is a repaint, not a choice.
     */
    private void refillRecipeCombo(ProjectInspector.ProjectKind kind,
            DockerRecipes.Loaded loaded, Object keepSelected) {
        java.awt.event.ActionListener[] listeners = recipeCombo.getActionListeners();
        for (java.awt.event.ActionListener l : listeners) {
            recipeCombo.removeActionListener(l);
        }
        recipeCombo.removeAllItems();
        recipeCombo.addItem(Bundle.DockerPanelTopComponent_detectedItem(kind));
        for (DockerRecipes.Recipe r : loaded.recipes()) {
            recipeCombo.addItem(r);
        }
        if (keepSelected instanceof DockerRecipes.Recipe recipe) {
            for (DockerRecipes.Recipe r : loaded.recipes()) {
                if (r.name().equals(recipe.name())) {
                    recipeCombo.setSelectedItem(r);
                    break;
                }
            }
        }
        for (java.awt.event.ActionListener l : listeners) {
            recipeCombo.addActionListener(l);
        }
    }

    /** Write Files was pressed, and it is still looking, asking or writing. EDT. */
    private boolean writing;

    /**
     * EDT: writes the previewed files into the project they were previewed
     * for. A file that is there is replaced only after a yes that named it;
     * the disk is read and written on the tab's own lane, and the project and
     * the preview are compared again each time the event thread has been
     * elsewhere.
     */
    void writeDockerizeFiles() {
        if (!writing) {
            writing = true;
            lookThenAsk();
        }
    }

    private void lookThenAsk() {
        File dir = previewed;
        Map<String, String> files = dockerizeFiles;
        DOCKERIZE_RP.post(() -> {
            Map<String, java.nio.file.Path> there = new java.util.LinkedHashMap<>();
            String refusal = null;
            try {
                for (String name : files.keySet()) {
                    java.nio.file.Path target = DockerRecipes.resolveInside(dir, name);
                    if (Files.exists(target)) {
                        there.put(name, target);
                    }
                }
            } catch (java.io.IOException ex) {
                refusal = Bundle.DockerPanelTopComponent_writeFailed(ex.getMessage());
            }
            String refused = refusal;
            String question = there.isEmpty() ? null : Bundle.DockerPanelTopComponent_confirmOverwrite(named(dir, there));
            SwingUtilities.invokeLater(() -> {
                writing = false;
                if (previewed == null) {
                    regenerateDockerize(); // there is nothing to write yet
                } else if (files != dockerizeFiles && projectDir().equals(previewed)) {
                    writeDockerizeFiles(); // a newer preview came: that is the one on show
                } else if (!left(dir)) {
                    if (refused != null) {
                        window.error(refused);
                    } else if (agreed(question) && !left(dir)) {
                        writing = true;
                        if (files.equals(dockerizeFiles)) {
                            DOCKERIZE_RP.post(() -> write(dir, files, there));
                        } else {
                            lookThenAsk(); // the preview under the question is another one now
                        }
                    }
                }
            });
        });
    }

    /** EDT: the question, if there is one; it runs events, a second press of the button among them. */
    private boolean agreed(String question) {
        writing = true;
        try {
            return question == null || window.confirm(question);
        } finally {
            writing = false;
        }
    }

    /** The files a yes replaces; where a name is a link, what it leads to is what is replaced, so that is said too. */
    private static String named(File dir, Map<String, java.nio.file.Path> there) {
        List<String> names = new ArrayList<>();
        there.forEach((name, target) -> {
            String real = inside(dir, target);
            names.add(real.equals(name) ? name : name + " \u2192 " + real);
        });
        return String.join(", ", names);
    }

    private static String inside(File dir, java.nio.file.Path target) {
        try {
            return dir.toPath().toRealPath().relativize(target.toRealPath()).toString().replace(File.separatorChar, '/');
        } catch (java.io.IOException ex) {
            return target.toString();
        }
    }

    /** EDT: true, said, and the preview made again, when {@code dir} is no longer the open project. */
    private boolean left(File dir) {
        return AskedIn.project(dir).left(projectDir(), () -> {
            window.status(Bundle.DockerPanelTopComponent_otherProject());
            regenerateDockerize();
        });
    }

    /** On the lane. Only {@code replaceable} was asked about; whatever else is there by now is somebody's, and stops this. */
    private void write(File dir, Map<String, String> files, Map<String, java.nio.file.Path> replaceable) {
        List<String> done = new ArrayList<>();
        String failed = null;
        for (Map.Entry<String, String> e : files.entrySet()) {
            String name = e.getKey();
            try {
                java.nio.file.Path target = DockerRecipes.resolveInside(dir, name);
                Files.createDirectories(target.getParent()); // PHP ships docker/nginx.conf
                if (target.equals(replaceable.get(name)) && Files.exists(target)) {
                    AtomicFiles.writeString(target, e.getValue());
                } else {
                    // not AtomicFiles: a file it makes is the owner's alone to
                    // read, and docker copies these, rights included, into an image
                    Files.writeString(target, e.getValue(), java.nio.charset.StandardCharsets.UTF_8,
                            java.nio.file.StandardOpenOption.CREATE_NEW);
                }
                done.add(name);
            } catch (java.io.IOException | RuntimeException ex) {
                failed = reason(name, ex);
            }
            if (failed != null) {
                break;
            }
        }
        String wrote = done.isEmpty() ? "" : Bundle.DockerPanelTopComponent_wroteFiles(String.join(", ", done), dir.getName());
        String trouble = failed == null ? null : Bundle.DockerPanelTopComponent_writeFailed(failed)
                + (done.isEmpty() ? "" : "\n" + wrote);
        SwingUtilities.invokeLater(() -> {
            writing = false;
            if (trouble == null) {
                window.status(wrote);
            } else {
                window.error(trouble);
            }
        });
    }

    /** Why {@code name} was not written; a system's own message may be about a temporary file beside it. */
    static String reason(String name, Exception ex) {
        if (ex instanceof java.nio.file.FileAlreadyExistsException) {
            return Bundle.DockerPanelTopComponent_madeMeanwhile(name);
        }
        if (ex instanceof java.nio.file.AccessDeniedException) {
            return Bundle.DockerPanelTopComponent_noRights(name);
        }
        String why = ex instanceof java.nio.file.FileSystemException file ? file.getReason() : ex.getMessage();
        return why == null ? name : name + ": " + why;
    }
}
