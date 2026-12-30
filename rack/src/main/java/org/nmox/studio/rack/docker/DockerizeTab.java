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
import org.nmox.studio.core.util.PlainTables;
import org.nmox.studio.rack.devices.ProjectInspector;
import org.nmox.studio.rack.service.RackService;

/**
 * The Docker window's Dockerize tab: a Dockerfile, its ignore file and a
 * compose file made from what the project holds, shown first and then
 * written into the project.
 */
final class DockerizeTab {

    private final DockerPanelTopComponent window;

    private final JTextArea dockerfilePreview = DockerPanelTopComponent.preview(Bundle.DockerPanelTopComponent_dockerfilePreview());
    private final JTextArea ignorePreview = DockerPanelTopComponent.preview(Bundle.DockerPanelTopComponent_ignorePreview());
    private final JTextArea composePreview = DockerPanelTopComponent.preview(Bundle.DockerPanelTopComponent_composePreview());
    private final JLabel dockerizeInfo = new JLabel(" ");
    private Map<String, String> dockerizeFiles = Map.of();
    /**
     * Detected-toolchain generator plus any ~/.nmox/dockerize.d recipes
     * (v1.301.0). Item 0 is always the built-in; DockerRecipes.Recipe
     * entries follow. Selecting re-previews; Write writes what previews.
     */
    private final javax.swing.JComboBox<Object> recipeCombo = new javax.swing.JComboBox<>();

    /** A preview is owed but the window is hidden; served on show. */
    private boolean dockerizePending;

    DockerizeTab(DockerPanelTopComponent window) {
        this.window = window;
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
        actions.add(window.btn(Bundle.DockerPanelTopComponent_runContainer(), () -> {
            int port = currentPort();
            window.dockerizeCommand("run", "-d", "--name", imageName() + "-dev",
                    "-p", port + ":" + port, imageName());
        }));
        p.add(actions, BorderLayout.SOUTH);
        // No regenerate here: this panel opens at startup, so construction
        // happens behind the selected tab and the detect walk would run for
        // previews nobody can see. First show generates them (the DB Studio
        // Docker-offer idiom); Regenerate stays for re-runs.
        dockerizePending = true;
        return p;
    }

    void showing() {
        if (dockerizePending) {
            dockerizePending = false;
            regenerateDockerize();
        }
    }

    static File projectDir() {
        return RackService.getDefault().getRack().getProjectDir();
    }

    private String imageName() {
        return projectDir().getName().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_-]", "-");
    }

    private ProjectInspector.ProjectKind currentKind() {
        return ProjectInspector.detectKind(projectDir());
    }

    private int currentPort() {
        return DockerizeGenerator.defaultPort(currentKind(),
                DockerizeGenerator.buildsStatic(projectDir()));
    }

    /** Detection walks the project directory; keep it off the EDT. */
    private static final org.openide.util.RequestProcessor DOCKERIZE_RP =
            new org.openide.util.RequestProcessor("nmox-dockerize", 1, true);

    private void regenerateDockerize() {
        // detectKind + buildsStatic walk the project directory; on a $HOME aim
        // that would touch the TCC-protected folders on the EDT during startup
        // (this panel opens at startup). Detect on the background thread and
        // apply the previews on the EDT. The drop-in recipe scan rides the
        // same lane (the v1.33.1 law).
        File dir = projectDir();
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

    private void writeDockerizeFiles() {
        File dir = projectDir();
        List<String> existing = new ArrayList<>();
        for (String name : dockerizeFiles.keySet()) {
            if (new File(dir, name).exists()) {
                existing.add(name);
            }
        }
        if (!existing.isEmpty() && !window.confirm(Bundle.DockerPanelTopComponent_confirmOverwrite(String.join(", ", existing)))) {
            return;
        }
        try {
            for (Map.Entry<String, String> e : dockerizeFiles.entrySet()) {
                java.nio.file.Path target = DockerRecipes.resolveInside(dir, e.getKey());
                Files.createDirectories(target.getParent()); // PHP ships docker/nginx.conf
                Files.writeString(target, e.getValue(), java.nio.charset.StandardCharsets.UTF_8);
            }
            window.status(Bundle.DockerPanelTopComponent_wroteFiles(String.join(", ", dockerizeFiles.keySet()), dir.getName()));
        } catch (Exception ex) {
            window.error(Bundle.DockerPanelTopComponent_writeFailed(ex.getMessage()));
        }
    }
}
