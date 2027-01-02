package org.nmox.studio.ui;

import org.nmox.studio.core.util.PlainText;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.util.List;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import org.netbeans.api.settings.ConvertAsProperties;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.util.NbBundle;
import org.openide.util.NbBundle.Messages;
import org.openide.windows.TopComponent;
import org.openide.windows.WindowManager;

/**
 * Main window for NMOX Studio: the Welcome launchpad. Start actions,
 * the projects you were just in, every tool window with its shortcut,
 * and an honest version line — the first screen reflects the whole
 * product, not the product as of v1.0.
 */
@ConvertAsProperties(
        dtd = "-//org.nmox.studio.ui//MainWindow//EN",
        autostore = false
)
@TopComponent.Description(
        preferredID = "MainWindowTopComponent",
        persistenceType = TopComponent.PERSISTENCE_ALWAYS
)
@TopComponent.Registration(mode = "editor", openAtStartup = true, position = 100)
@ActionID(category = "Window", id = "org.nmox.studio.ui.MainWindow")
@ActionReference(path = "Menu/Window", position = 270)
@TopComponent.OpenActionRegistration(
        displayName = "#CTL_MainWindowAction",
        preferredID = "MainWindowTopComponent"
)
@Messages({
    "CTL_MainWindowAction=Welcome",
    "CTL_MainWindowTopComponent=Welcome",
    "HINT_MainWindowTopComponent=Start here: projects, learning spaces, and every tool window",
    "MainWindow_tagline=The web studio with a rack — wire your tools like a synth.",
    "MainWindow_columnStart=START",
    "MainWindow_columnRecent=RECENT",
    "MainWindow_columnTooling=TOOLING",
    "MainWindow_columnFirstSteps=FIRST STEPS",
    "MainWindow_columnFirstStepsProgress=FIRST STEPS · {0}",
    "MainWindow_newExperimentLine=try something in a folder you throw away",
    "MainWindow_newProjectLine=a folder of your own, from a template",
    "MainWindow_newLearningSpaceLine=a lesson with code that runs",
    "MainWindow_moreToTry=Also worth trying",
    "MainWindow_newExperiment=New Experiment…  ⌥⌘K",
    "MainWindow_newProject=New Project…  ⇧⌘N",
    "MainWindow_newLearningSpace=New Learning Space…  ⇧⌘L",
    "MainWindow_openFolder=Open Folder…  ⌥⌘O",
    "MainWindow_cloneRepository=Clone Git Repository…",
    "MainWindow_taskRack=Task Rack  ⌘9",
    "MainWindow_workbench=Workbench  ⌥⌘0",
    "MainWindow_projectStudio=Project Studio",
    "MainWindow_npmExplorer=NPM Explorer",
    "MainWindow_browser=Browser  ⌥⌘4",
    "MainWindow_irc=IRC  ⌥⌘3",
    "MainWindow_tasks=Task Board  ⌥⌘1",
    "MainWindow_tests=Tests  ⌥⌘2",
    "MainWindow_blockStudio=Block Studio  ⌥⌘5",
    "MainWindow_dbStudio=DB Studio  ⌥⌘7",
    "MainWindow_contractStudio=Contract Studio  ⌥⌘6",
    "MainWindow_apiStudio=API Studio  ⌥⌘8",
    "MainWindow_infraDesigner=Infra Designer  ⌥⌘9",
    "MainWindow_opsHub=Ops Hub  ⌥⌘U",
    "MainWindow_dockerPanel=Docker Panel  ⌘8",
    "MainWindow_whatsNew=What's new",
    "MainWindow_whatsNewTip=The release notes for this version, in the product (v2.64.0)",
    "MainWindow_userGuide=User Guide ↗",
    "MainWindow_userGuideTip=Open the user guide — install, first launch, and every window",
    "MainWindow_comingFromVsCode=Coming from VS Code ↗",
    "MainWindow_comingFromVsCodeTip=Your VS Code chords, where each VS Code idea lives here, and how a .vscode folder is read",
    "MainWindow_website=Website ⇄",
    "MainWindow_websiteTip=The bundled NMOX Studio site, served to you on localhost by the app itself",
    "MainWindow_websiteName=Open the bundled website on localhost",
    "MainWindow_noRecents=projects you open gather here",
    "MainWindow_hideList=Hide this list",
    "MainWindow_hideListTip=Hides the checklist; it never asks again",
    "MainWindow_stepDone=✓  {0}",
    "MainWindow_stepTodo=○  {0}",
    "MainWindow_stepDoneName=done: {0} — {1}",
    "MainWindow_stepTodoName=to do: {0} — {1}"
})
public final class MainWindow extends TopComponent {

    private static final String PREFERRED_ID = "MainWindowTopComponent";

    private WelcomePanel welcomePanel;

    public MainWindow() {
        initComponents();
        setName(NbBundle.getMessage(MainWindow.class, "CTL_MainWindowTopComponent"));
        setToolTipText(NbBundle.getMessage(MainWindow.class, "HINT_MainWindowTopComponent"));
        putClientProperty(TopComponent.PROP_MAXIMIZATION_DISABLED, Boolean.TRUE);
    }

    private void initComponents() {
        setLayout(new BorderLayout());
        welcomePanel = new WelcomePanel();
        add(welcomePanel, BorderLayout.CENTER);
    }

    /** The launchpad: dark rack-styled panel, three columns, honest footer. */
    private static final class WelcomePanel extends JPanel {

        private static final Color HEADING = new Color(150, 152, 158);
        private static final Color LINK = new Color(210, 212, 218);
        private static final Color DIM = new Color(110, 112, 118);

        private final JPanel recentColumn = column(Bundle.MainWindow_columnRecent());
        // v2.66.0 the PM's activation wish: five first gestures that tick
        // themselves from records the product already keeps
        private final JPanel gettingStarted = column(Bundle.MainWindow_columnFirstSteps());
        private static final org.openide.util.RequestProcessor SIGNALS =
                new org.openide.util.RequestProcessor("Getting Started", 1, true);

        WelcomePanel() {
            setLayout(new GridBagLayout());
            GridBagConstraints gc = new GridBagConstraints();
            gc.gridx = 0;
            gc.insets = new Insets(6, 0, 6, 0);

            JLabel title = new JLabel("NMOX STUDIO");
            title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 42));
            title.setForeground(new Color(235, 236, 240));

            JLabel tagline = new JLabel(Bundle.MainWindow_tagline());
            tagline.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 15));
            tagline.setForeground(HEADING);

            JPanel start = column(Bundle.MainWindow_columnStart());
            // the experiment leads (v2.36.0, David's framing: the FIRST
            // tool for trying a stack — zero ceremony, born teaching)
            explained(start, actionLink(org.nmox.studio.core.util.Chords.forThisOs(Bundle.MainWindow_newExperiment()), "File",
                    "org.nmox.studio.ui.actions.NewExperimentAction"), Bundle.MainWindow_newExperimentLine());
            explained(start, actionLink(org.nmox.studio.core.util.Chords.forThisOs(Bundle.MainWindow_newProject()), "File",
                    "org.nmox.studio.ui.actions.NewProjectAction"), Bundle.MainWindow_newProjectLine());
            explained(start, actionLink(org.nmox.studio.core.util.Chords.forThisOs(Bundle.MainWindow_newLearningSpace()), "File",
                    "org.nmox.studio.ui.actions.NewLearningSpaceAction"), Bundle.MainWindow_newLearningSpaceLine());
            start.add(actionLink(org.nmox.studio.core.util.Chords.forThisOs(Bundle.MainWindow_openFolder()), "File",
                    "org.nmox.studio.ui.actions.OpenFolderAction"));
            // 3.1.0: a first hour that starts from a repository URL had no
            // door here - the platform's Team > Git > Clone... is the one;
            // cloning into a folder with a manifest opens and aims it
            JButton clone = textButton(Bundle.MainWindow_cloneRepository(), LINK);
            clone.addActionListener(org.nmox.studio.ui.actions.CloneRepository::open);
            start.add(clone);

            // Every chord here is live-verified: the platform's Keymaps
            // profile already owns ⌘0, ⇧⌘6, ⇧⌘7 and ⇧⌘8 (Editor, Tasks,
            // Properties, Palette), so advertising them was advertising the
            // wrong window. The studios live on ⌥⌘, which nothing claims.
            JPanel windows = column(Bundle.MainWindow_columnTooling());
            windows.add(windowLink(org.nmox.studio.core.util.Chords.forThisOs(Bundle.MainWindow_taskRack()), "RackTopComponent"));
            windows.add(windowLink(org.nmox.studio.core.util.Chords.forThisOs(Bundle.MainWindow_workbench()), "ProjectExplorerTopComponent"));
            windows.add(windowLink(Bundle.MainWindow_projectStudio(), "ProjectStudioTopComponent"));
            windows.add(windowLink(Bundle.MainWindow_npmExplorer(), "NpmExplorerTopComponent"));
            windows.add(windowLink(org.nmox.studio.core.util.Chords.forThisOs(Bundle.MainWindow_browser()), "WebBrowserTopComponent"));
            windows.add(windowLink(org.nmox.studio.core.util.Chords.forThisOs(Bundle.MainWindow_irc()), "IrcTopComponent"));
            windows.add(windowLink(org.nmox.studio.core.util.Chords.forThisOs(Bundle.MainWindow_tasks()), "TasksTopComponent"));
            windows.add(windowLink(org.nmox.studio.core.util.Chords.forThisOs(Bundle.MainWindow_tests()), "TestsExplorerTopComponent"));
            windows.add(windowLink(org.nmox.studio.core.util.Chords.forThisOs(Bundle.MainWindow_blockStudio()), "BlockStudioTopComponent"));
            windows.add(windowLink(org.nmox.studio.core.util.Chords.forThisOs(Bundle.MainWindow_dbStudio()), "DbStudioTopComponent"));
            windows.add(windowLink(org.nmox.studio.core.util.Chords.forThisOs(Bundle.MainWindow_contractStudio()), "Web3StudioTopComponent"));
            windows.add(windowLink(org.nmox.studio.core.util.Chords.forThisOs(Bundle.MainWindow_apiStudio()), "ApiClientTopComponent"));
            windows.add(windowLink(org.nmox.studio.core.util.Chords.forThisOs(Bundle.MainWindow_infraDesigner()), "InfraDesignerTopComponent"));
            windows.add(windowLink(org.nmox.studio.core.util.Chords.forThisOs(Bundle.MainWindow_opsHub()), "OpsHubTopComponent"));
            windows.add(windowLink(org.nmox.studio.core.util.Chords.forThisOs(Bundle.MainWindow_dockerPanel()), "DockerPanelTopComponent"));

            JPanel columns = columnsRow(start, recentColumn, windows, gettingStarted);
            refreshRecents();

            JLabel version = new JLabel(PlainText.plain(footerText()));
            version.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
            version.setForeground(DIM);
            JButton whatsNew = textButton(Bundle.MainWindow_whatsNew(), DIM);
            whatsNew.setToolTipText(Bundle.MainWindow_whatsNewTip());
            whatsNew.addActionListener(e -> org.nmox.studio.ui.whatsnew.WhatsNew.showCurrent());
            // v1.216.0 (arc review): v1.210.0 declared the guide URL and
            // its changelog said the Welcome screen offers the User Guide
            // — but the button was never built. The constant sat unused
            // for six releases: the v1.38.1 lesson (an affordance
            // documented but never exercised is untested), caught by the
            // review's dead-reference sweep.
            JButton userGuide = textButton(Bundle.MainWindow_userGuide(), DIM);
            userGuide.setToolTipText(Bundle.MainWindow_userGuideTip());
            userGuide.addActionListener(e -> browse(userGuideUrl()));
            // 3.1.0: the page a switcher needs most had no door in the product
            JButton comingFromVsCode = textButton(Bundle.MainWindow_comingFromVsCode(), DIM);
            comingFromVsCode.setToolTipText(Bundle.MainWindow_comingFromVsCodeTip());
            comingFromVsCode.addActionListener(e -> browse(comingFromVsCodeUrl()));
            JPanel footer = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.CENTER, 10, 0));
            footer.setOpaque(false);
            // the product's own site, served by the product (v2.40.0)
            JButton website = textButton(Bundle.MainWindow_website(), DIM);
            website.setToolTipText(Bundle.MainWindow_websiteTip());
            website.getAccessibleContext().setAccessibleName(Bundle.MainWindow_websiteName());
            website.addActionListener(e -> {
                javax.swing.Action a = org.openide.awt.Actions.forID("Help",
                        "org.nmox.studio.ui.actions.OpenSiteAction");
                if (a != null) {
                    a.actionPerformed(e);
                }
            });
            footer.add(version);
            footer.add(website);
            footer.add(userGuide);
            footer.add(comingFromVsCode);
            footer.add(whatsNew);

            gc.gridy = 0;
            add(title, gc);
            gc.gridy = 1;
            add(tagline, gc);
            gc.gridy = 2;
            gc.insets = new Insets(30, 0, 6, 0);
            add(columns, gc);
            gc.gridy = 3;
            gc.insets = new Insets(26, 0, 6, 0);
            add(footer, gc);
        }

        /**
         * Rebuilds the recent-projects column from the live service. The list
         * is read off the EDT (the service checks each recent folder on disk,
         * and one on a dead mount must not freeze an aim), then painted on it.
         */
        void refreshRecents() {
            SIGNALS.post(() -> {
                List<File> recents = recentProjects();
                javax.swing.SwingUtilities.invokeLater(() -> paintRecents(recents));
            });
        }

        void paintRecents(List<File> recents) {
            recentColumn.removeAll();
            recentColumn.add(columnHeading(Bundle.MainWindow_columnRecent()));
            if (recents.isEmpty()) {
                JLabel none = new JLabel(Bundle.MainWindow_noRecents());
                none.setFont(new Font(Font.SANS_SERIF, Font.ITALIC, 12));
                none.setForeground(DIM);
                none.setAlignmentX(Component.LEFT_ALIGNMENT);
                recentColumn.add(none);
            } else {
                for (File dir : recents.subList(0, Math.min(6, recents.size()))) {
                    JButton link = textButton(dir.getName(), LINK);
                    link.setToolTipText(PlainText.plain(dir.getAbsolutePath()));
                    link.addActionListener(e ->
                            org.nmox.studio.rack.service.RackService.getDefault().openProject(dir));
                    recentColumn.add(link);
                }
            }
            recentColumn.revalidate();
            recentColumn.repaint();
        }

        private static List<File> recentProjects() {
            try {
                return org.nmox.studio.rack.service.RackService.getDefault().getRecentProjects();
            } catch (RuntimeException rackUnavailable) {
                return List.of();
            }
        }

        /** Signals off the EDT, the column rebuilt on it; hidden or all-done collapses the column. */
        void refreshGettingStarted() {
            SIGNALS.post(() -> {
                java.util.Set<String> done = org.nmox.studio.ui.gettingstarted.GettingStartedSignals.observe();
                boolean hidden = org.nmox.studio.ui.gettingstarted.GettingStartedSignals.hidden();
                javax.swing.SwingUtilities.invokeLater(() -> paintGettingStarted(done, hidden));
            });
        }

        private void paintGettingStarted(java.util.Set<String> done, boolean hidden) {
            gettingStarted.removeAll();
            boolean visible = org.nmox.studio.ui.gettingstarted.GettingStarted.visible(done, hidden);
            gettingStarted.setVisible(visible);
            if (visible) {
                gettingStarted.add(columnHeading(Bundle.MainWindow_columnFirstStepsProgress(
                        org.nmox.studio.ui.gettingstarted.GettingStarted.progress(done))));
                for (org.nmox.studio.ui.gettingstarted.GettingStarted.Step step
                        : org.nmox.studio.ui.gettingstarted.GettingStarted.STEPS) {
                    gettingStarted.add(stepLink(step, done.contains(step.key())));
                }
                gettingStarted.add(lineBelow(Bundle.MainWindow_moreToTry()));
                for (org.nmox.studio.ui.gettingstarted.GettingStarted.Step step
                        : org.nmox.studio.ui.gettingstarted.GettingStarted.MORE) {
                    gettingStarted.add(stepLink(step, done.contains(step.key())));
                }
                JButton hide = textButton(Bundle.MainWindow_hideList(), DIM);
                hide.setToolTipText(Bundle.MainWindow_hideListTip());
                hide.addActionListener(e -> {
                    org.nmox.studio.ui.gettingstarted.GettingStartedSignals.hide();
                    paintGettingStarted(done, true);
                });
                gettingStarted.add(hide);
            }
            gettingStarted.revalidate();
            gettingStarted.repaint();
        }

        /**
         * The launchpad's columns side by side, each as wide as its own
         * rows and all starting at the top.
         *
         * <p>It was a {@code GridLayout(1, 4)}: four EQUAL columns, each as
         * wide as the widest. English hid that, since its columns are much
         * alike. In German the checklist's longest row sets the width for
         * all four, the row asked for more than the tab is wide, and the
         * last column ran off the right edge with nothing to scroll (walked
         * 3.13.0 at the default window size: "Ein Projekt ö", "Etwas
         * ausfüh"). A column's width is now its own. The gap is the
         * same on both sides of a column, so the row reads the same in a
         * right-to-left window with no side named here.
         */
        static JPanel columnsRow(JPanel... cols) {
            JPanel row = new JPanel(new GridBagLayout());
            row.setOpaque(false);
            GridBagConstraints c = new GridBagConstraints();
            c.gridy = 0;
            c.anchor = GridBagConstraints.FIRST_LINE_START;
            c.insets = new Insets(0, COLUMN_GAP / 2, 0, COLUMN_GAP / 2);
            for (int i = 0; i < cols.length; i++) {
                c.gridx = i;
                row.add(cols[i], c);
            }
            return row;
        }

        /** The space between two launchpad columns. */
        static final int COLUMN_GAP = 36;

        private static JPanel column(String heading) {
            JPanel col = new JPanel();
            col.setOpaque(false);
            col.setLayout(new BoxLayout(col, BoxLayout.PAGE_AXIS));
            col.add(columnHeading(heading));
            return col;
        }

        private static JLabel columnHeading(String text) {
            JLabel label = new JLabel(PlainText.plain(text));
            label.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
            label.setForeground(HEADING);
            label.setBorder(new org.nmox.studio.core.util.LeadingBorder(0, 2, 6, 0));
            label.setAlignmentX(Component.LEFT_ALIGNMENT);
            return label;
        }

        /**
         * The newcomer's door: the guide's first chapter is "First launch" —
         * in the language the IDE is speaking, because a reader who set the
         * IDE to their own language and then landed on an English manual has
         * been handed exactly the wall this feature exists to remove.
         */
        static String userGuideUrl() {
            return "https://github.com/NMOX/NMOX-Studio/blob/main/"
                    + org.nmox.studio.core.util.UiLocale.guideDoc();
        }

        /** Coming from VS Code, in the language the IDE is speaking, as the guide is. */
        static String comingFromVsCodeUrl() {
            return "https://github.com/NMOX/NMOX-Studio/blob/main/"
                    + org.nmox.studio.core.util.UiLocale.localizedDoc("coming-from-vscode", java.util.Locale.getDefault());
        }

        private static JButton textButton(String text, Color color) {
            JButton button = new JButton(PlainText.plain(text));
            button.setForeground(color);
            button.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
            button.setContentAreaFilled(false);
            button.setBorder(javax.swing.BorderFactory.createEmptyBorder(3, 2, 3, 2));
            button.setFocusPainted(false);
            // a link Tab lands on shows it (3.4): the empty border and focus
            // painting off left the keyboard's place invisible
            org.nmox.studio.core.util.KeyboardAccess.focusRing(button);
            button.setHorizontalAlignment(javax.swing.SwingConstants.LEADING);
            button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            button.setAlignmentX(Component.LEFT_ALIGNMENT);
            return button;
        }

        private static JButton actionLink(String label, String category, String id) {
            JButton link = textButton(label, LINK);
            link.addActionListener(e -> {
                javax.swing.Action action = org.openide.awt.Actions.forID(category, id);
                if (action != null) {
                    action.actionPerformed(e);
                }
            });
            return link;
        }

        /** A link and, under it, what it is for: three that begin with "New" were not told apart (3.24.29). */
        private static void explained(JPanel column, JButton link, String line) {
            link.getAccessibleContext().setAccessibleDescription(line);
            column.add(link);
            column.add(lineBelow(line));
        }

        private static JLabel lineBelow(String text) {
            JLabel line = new JLabel(PlainText.plain(text));
            line.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            line.setForeground(HEADING);
            line.setBorder(new org.nmox.studio.core.util.LeadingBorder(0, 2, 5, 0));
            line.setAlignmentX(Component.LEFT_ALIGNMENT);
            return line;
        }

        /**
         * A Getting Started row is a door (v2.69.9): the click opens the
         * gesture's own surface — an action, a window, or the user guide with
         * the gesture on the status line — while the tick stays record-driven.
         */
        private static JButton stepLink(org.nmox.studio.ui.gettingstarted.GettingStarted.Step step,
                boolean ticked) {
            JButton row = textButton(ticked ? Bundle.MainWindow_stepDone(step.label()) : Bundle.MainWindow_stepTodo(step.label()),
                    ticked ? DIM : new Color(225, 226, 230));
            row.setToolTipText(PlainText.plain(step.gesture()));
            row.getAccessibleContext().setAccessibleName(
                    ticked ? Bundle.MainWindow_stepDoneName(step.label(), step.gesture())
                            : Bundle.MainWindow_stepTodoName(step.label(), step.gesture()));
            org.nmox.studio.ui.gettingstarted.GettingStarted.Target t = step.target();
            row.addActionListener(e -> {
                switch (t.kind()) {
                    case ACTION -> {
                        javax.swing.Action action = org.openide.awt.Actions.forID(t.category(), t.id());
                        if (action != null) {
                            action.actionPerformed(e);
                        }
                    }
                    case WINDOW -> {
                        TopComponent tc = WindowManager.getDefault().findTopComponent(t.id());
                        if (tc != null) {
                            tc.open();
                            tc.requestActive();
                        }
                    }
                    case GUIDE -> {
                        org.openide.awt.StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(step.gesture()));
                        browse(userGuideUrl() + t.id());
                    }
                }
            });
            return row;
        }

        private static JButton windowLink(String label, String topComponentId) {
            JButton link = textButton(label, LINK);
            link.addActionListener(e -> {
                TopComponent tc = WindowManager.getDefault().findTopComponent(topComponentId);
                if (tc != null) {
                    tc.open();
                    tc.requestActive();
                }
            });
            return link;
        }

        private static String footerText() {
            String version = UpdateCheck.currentVersion();
            return version == null || version.isBlank() ? "NMOX Studio" : version;
        }

        private static void browse(String url) {
            try {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
            } catch (Exception ignored) {
                // no browser wired up; the footer text still names the version
            }
        }

        @Override
        protected void paintComponent(java.awt.Graphics g) {
            super.paintComponent(g);
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setPaint(new java.awt.GradientPaint(0, 0, new Color(30, 30, 34),
                    0, getHeight(), new Color(22, 22, 25)));
            g2.fillRect(0, 0, getWidth(), getHeight());
            // rack-rail nod: accent pinstripes along the top
            Color[] stripes = {
                new Color(236, 106, 168), new Color(64, 156, 255),
                new Color(232, 166, 35), new Color(99, 197, 70)};
            int w = getWidth() / stripes.length + 1;
            for (int i = 0; i < stripes.length; i++) {
                g2.setColor(stripes[i]);
                g2.fillRect(i * w, 0, w, 4);
            }
            g2.dispose();
        }
    }

    @Override
    public void componentOpened() {
        org.openide.filesystems.FileUtil.addFileChangeListener(savesListener);
        // an aim while the Welcome is ON SCREEN (nmoxstudio --aim, ⌘I, a
        // Workbench row) left RECENT reading "projects you open gather
        // here" and First Steps' first row unticked until the tab
        // was hidden and shown again (walked in 3.1.0) - the column is
        // live, so it follows the aim for the tab's whole open life
        org.nmox.studio.core.spi.ProjectAim aim = org.nmox.studio.core.spi.ProjectAim.find();
        if (aim != null) {
            aim.addListener(aimListener);
        }
        // welcome steals focus exactly once: on the first launch ever.
        // Every later start restores the user's own window arrangement.
        java.util.prefs.Preferences prefs =
                org.openide.util.NbPreferences.forModule(MainWindow.class);
        if (prefs.getBoolean("welcomeShown", false)) {
            return;
        }
        prefs.putBoolean("welcomeShown", true);
        // ...unless that first launch was `nmox app.js:42`: the file handed
        // over is what the person asked for, and the platform opens it
        // before this tab would have stolen the front (walked in 3.1.0 -
        // the Welcome sat over app.js with its caret on line 42). Wait for
        // the window system, then step aside for an open document; a file
        // that opens later activates itself.
        WindowManager.getDefault().invokeWhenUIReady(() -> java.awt.EventQueue.invokeLater(() -> {
            if (isOpened() && !documentOpen(WindowManager.getDefault().getRegistry().getOpened(),
                    tc -> WindowManager.getDefault().isEditorTopComponent(tc))) {
                requestActive();
            }
        }));
    }

    /**
     * Whether one of {@code opened} is a FILE's editor in the editor area.
     * A folder does not count: {@code AimFollower} gives this tab and its
     * neighbours the aimed project's folder node as their selection, so a
     * DataObject alone would find the Welcome itself.
     */
    static boolean documentOpen(java.util.Collection<? extends TopComponent> opened,
            java.util.function.Predicate<TopComponent> inEditorArea) {
        for (TopComponent tc : opened) {
            org.openide.loaders.DataObject d = tc.getLookup().lookup(org.openide.loaders.DataObject.class);
            if (d != null && d.getPrimaryFile().isData() && inEditorArea.test(tc)) {
                return true;
            }
        }
        return false;
    }

    /**
     * "Change it and save" ticks when a file of the served project is written,
     * which is while the person looks at the editor: so this listens for the
     * tab's whole OPEN life (componentOpened → componentClosed), not its
     * showing.
     */
    private final org.openide.filesystems.FileChangeListener savesListener = new org.openide.filesystems.FileChangeAdapter() {
        @Override
        public void fileChanged(org.openide.filesystems.FileEvent written) {
            if (org.nmox.studio.ui.gettingstarted.GettingStartedSignals.saved(written.getFile())) {
                javax.swing.SwingUtilities.invokeLater(welcomePanel::refreshGettingStarted);
            }
        }
    };

    /** Rebuilds RECENT and First Steps after an aim; the aimer's thread, so hop to the EDT. */
    final org.nmox.studio.core.spi.ProjectAim.Listener aimListener = () ->
            javax.swing.SwingUtilities.invokeLater(() -> {
                welcomePanel.refreshRecents();
                welcomePanel.refreshGettingStarted();
            });

    /**
     * v1.235.0 (the ledger-29 remainder): the aimed project's node is
     * this window's ambient selection, so Test Project (^F6), the Team
     * menu and every project-sensitive action work while the Welcome
     * tab is focused — the tab a fresh launch lands on.
     */
    private final org.nmox.studio.core.util.AimFollower aimFollower =
            new org.nmox.studio.core.util.AimFollower(n ->
                    setActivatedNodes(new org.openide.nodes.Node[]{n}));

    @Override
    protected void componentShowing() {
        // the recents column is live, not a launch-time snapshot
        if (welcomePanel != null) {
            welcomePanel.refreshRecents();
            welcomePanel.refreshGettingStarted();
        }
        aimFollower.showing();
        // the first-boot What's New rides the platform's @OnShowing hook
        // (WhatsNewOnShowing), not this tab: a closed Welcome must not
        // silence it, and a boot-time showing must not pop it mid-restore
    }

    @Override
    protected void componentHidden() {
        aimFollower.hidden();
    }

    @Override
    public void componentClosed() {
        org.openide.filesystems.FileUtil.removeFileChangeListener(savesListener);
        org.nmox.studio.core.spi.ProjectAim aimClosed = org.nmox.studio.core.spi.ProjectAim.find();
        if (aimClosed != null) {
            aimClosed.removeListener(aimListener);
        }
        aimFollower.closed();
    }

    @Override
    protected String preferredID() {
        return PREFERRED_ID;
    }

    void writeProperties(java.util.Properties p) {
        // better to version settings since initial version as advocated at
        // http://wiki.apidesign.org/wiki/PropertyFiles
        p.setProperty("version", "1.0");
    }

    void readProperties(java.util.Properties p) {
        // version "1.0" carries no settings beyond window geometry, which
        // the window system restores itself; nothing further to read
    }
}
