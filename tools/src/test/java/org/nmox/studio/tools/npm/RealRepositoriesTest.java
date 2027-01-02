package org.nmox.studio.tools.npm;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.netbeans.spi.project.ActionProvider;
import org.nmox.studio.rack.devices.ProjectInspector;
import org.nmox.studio.rack.devices.ProjectInspector.ProjectKind;
import org.nmox.studio.rack.devices.Workspaces;
import org.nmox.studio.rack.projectstudio.StarterRacks;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;

import static org.assertj.core.api.Assertions.assertThat;

/** What Run starts in the repositories people open (F4 of {@code dx-plan-3.25.md}): one shape a test, with the command and its folder. */
class RealRepositoriesTest {

    private static final String APP = "{\"scripts\":{\"dev\":\"vite\"},\"dependencies\":{\"vite\":\"8\"}}";
    private static final String BUILT = "{\"scripts\":{\"dev\":\"vite\",\"build\":\"vite build\"},\"dependencies\":{\"vite\":\"8\"}}";
    private static final String MANAGE = "import os\n\nfrom django.core.management import execute_from_command_line\n";

    @TempDir
    Path dir;

    private void file(String name, String text) throws Exception {
        Path f = dir.resolve(name);
        Files.createDirectories(f.getParent());
        Files.writeString(f, text);
    }

    private static final org.netbeans.spi.project.ProjectState UNSAVED = new org.netbeans.spi.project.ProjectState() {
        @Override
        public void markModified() {
            // nothing here is saved
        }

        @Override
        public void notifyDeleted() {
            // nor deleted
        }
    };

    private WebProjectActionProvider project() {
        return new WebProjectActionProvider(new WebProject(FileUtil.toFileObject(dir.toFile()), UNSAVED));
    }

    /** The folder and the command of Run, or "nothing". */
    private String run() {
        return starts(ActionProvider.COMMAND_RUN);
    }

    private String starts(String command) {
        WebProjectActionProvider.Start start = project().startOf(command);
        if (start == null) {
            return "nothing";
        }
        try {
            // real on both sides: a Windows runner's temporary folder has a short name, and the platform answers with the long one
            String at = dir.toRealPath().relativize(start.at().toPath().toRealPath()).toString().replace('\\', '/');
            return at + "> " + String.join(" ", start.command());
        } catch (java.io.IOException gone) {
            throw new java.io.UncheckedIOException(gone);
        }
    }

    @Test
    @DisplayName("Django: its own server, and not the frontend/ that is a part of it")
    void django() throws Exception {
        file("requirements.txt", "django\n");
        file("frontend/package.json", APP);
        assertThat(run()).as("no manage.py yet: the page is what there is to see").isEqualTo("frontend> npm run dev");
        file("manage.py", MANAGE);
        file("main.py", "");
        assertThat(run()).isEqualTo("> python3 -u manage.py runserver");
        assertThat(ProjectInspector.detectKinds(dir.toFile()).keySet()).containsExactly(ProjectKind.PYTHON, ProjectKind.NODE);
    }

    @Test
    @DisplayName("a manage.py alone is a Django project, and one that is not Django's starts nothing")
    void manage() throws Exception {
        file("manage.py", MANAGE);
        assertThat(run()).as("as django-admin startproject leaves it").isEqualTo("> python3 -u manage.py runserver");
        file("frontend/package.json", APP);
        file("Pipfile", "");
        assertThat(run()).isEqualTo("> python3 -u manage.py runserver");
        file("manage.py", "import click\n");
        file("app.py", "from flask import Flask\n");
        assertThat(run()).as("Flask projects had one too").isEqualTo("> python3 -u app.py");
    }

    @Test
    @DisplayName("what lies one folder down comes after the project's own language, whichever it is")
    void belowComesAfter() throws Exception {
        for (String[] shape : new String[][]{{"requirements.txt", "native/Cargo.toml", "PYTHON"}, {"pom.xml", "tools/go.mod", "MAVEN"},
                {"composer.json", "scripts/requirements.txt", "PHP"}, {"build.zig", "web/package.json", "ZIG"}, {"Gemfile", "ext/Cargo.toml", "RUBY"}}) {
            Path one = Files.createDirectories(dir.resolve(shape[2]));
            file(shape[2] + "/" + shape[0], "{}");
            file(shape[2] + "/" + shape[1], "{}");
            assertThat(ProjectInspector.detectKind(one.toFile())).as(shape[0]).isEqualTo(ProjectKind.valueOf(shape[2]));
        }
    }

    @Test
    @DisplayName("where the project's own language has no such command, its page is built, debugged and wired up too")
    void thePageOfIt() throws Exception {
        file("requirements.txt", "mkdocs\n");
        file("frontend/package.json", BUILT);
        file("frontend/index.js", "");
        assertThat(run()).isEqualTo("frontend> npm run dev");
        assertThat(starts(ActionProvider.COMMAND_BUILD)).isEqualTo("frontend> npm run build");
        assertThat(starts(ActionProvider.COMMAND_TEST)).isEqualTo("> python3 -m pytest");
        assertThat(StarterRacks.forProject(dir.toFile()).orElseThrow().id()).isEqualTo("vite");
        assertThat(project().debugMainEntry(new org.nmox.studio.core.spi.DebugLauncher() {
            @Override
            public boolean supports(File file) {
                return true;
            }

            @Override
            public void debug(File file) {
                // nothing is debugged here
            }
        })).isEqualTo(dir.toRealPath().resolve("frontend/index.js").toFile());
        file("manage.py", MANAGE);
        assertThat(StarterRacks.forProject(dir.toFile()).orElseThrow().id()).as("it runs its own").isEqualTo("polyglot");
    }

    @Test
    @DisplayName("Bun starts the script there is, and asks about its packages where there is none")
    void bun() throws Exception {
        file("bun.lock", "");
        file("package.json", "{\"workspaces\":[\"apps/*\"]}");
        file("apps/web/package.json", APP);
        file("apps/docs/package.json", APP);
        assertThat(run()).isEqualTo("nothing");
        assertThat(asked(null)).containsExactly("apps/docs", "apps/web");
        file("package.json", "{\"scripts\":{\"dev\":\"vite\",\"start\":\"node server.js\"}}");
        assertThat(run()).isEqualTo("> bun run dev");
    }

    @Test
    @DisplayName("one question, however often Run is pressed before it is answered")
    void pressedTwice() throws Exception {
        file("package.json", "{\"workspaces\":[\"apps/*\"]}");
        file("apps/web/package.json", APP);
        file("apps/docs/package.json", APP);
        WebProjectActionProvider pressed = project();
        List<String> asked = new ArrayList<>();
        CountDownLatch done = new CountDownLatch(1);
        var question = WebProjectActionProvider.whichPackage;
        WebProjectActionProvider.whichPackage = (root, packages) -> {
            asked.add("asked");
            pressed.invokeAction(ActionProvider.COMMAND_RUN, Lookup.EMPTY); // a dialog runs the event thread: the button can be reached
            done.countDown();
            return null;
        };
        try {
            java.awt.EventQueue.invokeAndWait(() -> {
                pressed.invokeAction(ActionProvider.COMMAND_RUN, Lookup.EMPTY);
                pressed.invokeAction(ActionProvider.COMMAND_RUN, Lookup.EMPTY);
            });
            assertThat(done.await(20, TimeUnit.SECONDS)).isTrue();
            java.awt.EventQueue.invokeAndWait(() -> { });
            assertThat(asked).hasSize(1);
            assertThat(pressed.choosing()).as("the next press asks again").isFalse();
        } finally {
            WebProjectActionProvider.whichPackage = question;
        }
    }

    @Test
    @DisplayName("Run pressed while a folder is being opened goes to that folder, once, and starts nothing of the project before")
    void pressedBeforeTheFolderIsOpen() throws Exception {
        file("package.json", "{\"workspaces\":[\"apps/*\"]}");
        file("apps/web/package.json", APP);
        file("apps/docs/package.json", APP);
        WebProjectActionProvider before = project();
        List<String> asked = new ArrayList<>();
        List<String> started = new ArrayList<>();
        List<Runnable> waiting = new ArrayList<>();
        boolean[] onItsWay = {true};
        var question = WebProjectActionProvider.whichPackage;
        var was = WebProjectActionProvider.opening;
        WebProjectActionProvider.whichPackage = (root, packages) -> {
            asked.add(root.getName());
            return null;
        };
        WebProjectActionProvider.opening = new WebProjectActionProvider.Opening() {
            @Override
            public boolean another(java.io.File project) {
                return onItsWay[0];
            }

            @Override
            public void then(Runnable pressed) {
                waiting.add(pressed);
            }

            @Override
            public ActionProvider main() {
                return new ActionProvider() {
                    @Override
                    public String[] getSupportedActions() {
                        return new String[0];
                    }

                    @Override
                    public void invokeAction(String command, Lookup context) {
                        started.add(command);
                    }

                    @Override
                    public boolean isActionEnabled(String command, Lookup context) {
                        return true;
                    }
                };
            }
        };
        try {
            java.awt.EventQueue.invokeAndWait(() -> {
                before.invokeAction(ActionProvider.COMMAND_RUN, Lookup.EMPTY);
                before.invokeAction(ActionProvider.COMMAND_RUN, Lookup.EMPTY);
                assertThat(waiting).as("two presses are one").hasSize(1);
                onItsWay[0] = false;
                waiting.get(0).run();
            });
            assertThat(started).containsExactly(ActionProvider.COMMAND_RUN);
            assertThat(before.choosing()).as("nothing of the project before was asked about").isFalse();
            assertThat(asked).isEmpty();
            java.awt.EventQueue.invokeAndWait(() -> {
                onItsWay[0] = true;
                before.invokeAction(ActionProvider.COMMAND_RUN, Lookup.EMPTY);
            });
            assertThat(waiting).as("the next opening has its own press").hasSize(2);
            java.awt.EventQueue.invokeAndWait(waiting.get(1));
        } finally {
            WebProjectActionProvider.whichPackage = question;
            WebProjectActionProvider.opening = was;
        }
    }

    @Test
    @DisplayName("a package.json in place is the project, whatever lies beside it or below")
    void nodeInPlace() throws Exception {
        file("package.json", APP);
        file("requirements.txt", "mkdocs\n");
        file("main.py", "");
        file("api/go.mod", "module api\n");
        assertThat(run()).isEqualTo("> npm run dev");
        assertThat(ProjectInspector.detectKinds(dir.toFile()).sequencedKeySet().getFirst()).isEqualTo(ProjectKind.NODE);
    }

    @Test
    @DisplayName("a Makefile in place says nothing about which project this is")
    void makefile() throws Exception {
        file("Makefile", "all:\n");
        file("web/package.json", APP);
        assertThat(run()).isEqualTo("web> npm run dev");
    }

    @Test
    @DisplayName("a Maven or Rust project with a page one folder down: build and test are the project's, Run is what runs")
    void languageWithAPage() throws Exception {
        file("pom.xml", "<project/>");
        file("ui/package.json", APP);
        assertThat(run()).isEqualTo("ui> npm run dev");
        assertThat(project().startOf(ActionProvider.COMMAND_TEST).command()).containsExactly("mvn", "test");
        file("Cargo.toml", "[package]\n");
        assertThat(run()).isEqualTo("> cargo run");
    }

    @Test
    @DisplayName("Go: the module's folder, the one program under cmd, the one named like the module, and none where nobody can tell")
    void go() throws Exception {
        file("go.mod", "module github.com/acme/shop/v2\n\ngo 1.26\n");
        file("shop.go", "// Package shop sells.\npackage shop\n");
        assertThat(run()).as("a library").isEqualTo("nothing");
        file("cmd/internal/doc.go", "package internal\n");
        file("cmd/worker/main_test.go", "package main\n");
        assertThat(run()).as("a test is no program").isEqualTo("nothing");
        file("cmd/worker/main.go", "package main\n");
        assertThat(run()).isEqualTo("> go run ./cmd/worker");
        file("cmd/migrate/main.go", "package main\n");
        assertThat(run()).as("two, and neither says it is the one").isEqualTo("nothing");
        file("cmd/shop/main.go", "package main\n");
        assertThat(run()).isEqualTo("> go run ./cmd/shop");
        file("gen.go", "//go:build ignore\n\npackage main\n");
        file("magefile.go", "//go:build mage\n\npackage main\n");
        assertThat(run()).as("a file that is never built is no program").isEqualTo("> go run ./cmd/shop");
        for (String line : List.of("module shop", "module\tgithub.com/acme/shop // ours", "module example.com/shop/v12\r")) {
            file("go.mod", line + "\n");
            assertThat(run()).as(line).isEqualTo("> go run ./cmd/shop");
        }
        file("go.mod", "module " + "a".repeat(2_000_000) + " x\n");
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(10), this::run,
                "a clone's line may be as long as it likes: the event thread waits for this");
        Files.delete(dir.resolve("shop.go"));
        file("main.go", "package main\n");
        assertThat(run()).isEqualTo("> go run .");
    }

    @Test
    @DisplayName("Yarn Plug'n'Play has no node_modules and needs no install")
    void plugAndPlay() throws Exception {
        file("package.json", APP);
        file("yarn.lock", "");
        assertThat(InstallGuard.needsInstall(dir.toFile())).isTrue();
        file(".pnp.cjs", "");
        assertThat(InstallGuard.needsInstall(dir.toFile())).isFalse();
        assertThat(run()).isEqualTo("> yarn run dev");
    }

    @Test
    @DisplayName("one package of a workspace: its packages and its lock file are the workspace's")
    void aPackage() throws Exception {
        file("package.json", "{\"private\":true}");
        file("pnpm-workspace.yaml", "packages:\n  - 'apps/*'\n");
        file("apps/web/package.json", APP);
        file("tools/x/package.json", APP);
        File web = dir.resolve("apps/web").toFile();
        File x = dir.resolve("tools/x").toFile();
        assertThat(InstallGuard.needsInstall(web)).as("nobody installed anything").isTrue();
        assertThat(InstallDoor.where(web)).as("one install for all of them").isEqualTo(dir.toFile());
        assertThat(InstallDoor.where(x)).isEqualTo(x);
        file("pnpm-lock.yaml", "");
        Files.createDirectories(dir.resolve("node_modules"));
        assertThat(InstallGuard.needsInstall(web)).isFalse();
        assertThat(InstallGuard.needsInstall(x)).as("not named by the workspace").isTrue();
        assertThat(ProjectInspector.nodePackageManager(web)).isEqualTo("pnpm");
        assertThat(ProjectInspector.nodePackageManager(x)).isEqualTo("npm");
        file("apps/web/yarn.lock", "");
        assertThat(ProjectInspector.nodePackageManager(web)).as("its own word comes first").isEqualTo("yarn");
        assertThat(Workspaces.around(dir.toFile())).isNull();
    }

    private List<String> asked(WebProjectActionProvider.Start answer) throws Exception {
        List<String> asked = new ArrayList<>();
        CountDownLatch done = new CountDownLatch(1);
        var question = WebProjectActionProvider.whichPackage;
        var status = WebProjectActionProvider.noRunScriptStatus;
        WebProjectActionProvider.whichPackage = (root, packages) -> {
            asked.addAll(List.of(WhichPackage.names(root, packages)));
            done.countDown();
            return answer;
        };
        WebProjectActionProvider.noRunScriptStatus = text -> {
            asked.add("says: " + text);
            done.countDown();
        };
        try {
            assertThat(project().isActionEnabled(ActionProvider.COMMAND_RUN, Lookup.EMPTY)).isTrue();
            project().invokeAction(ActionProvider.COMMAND_RUN, Lookup.EMPTY);
            assertThat(done.await(20, TimeUnit.SECONDS)).isTrue();
            java.awt.EventQueue.invokeAndWait(() -> { }); // what the answer leads to is over
        } finally {
            WebProjectActionProvider.whichPackage = question;
            WebProjectActionProvider.noRunScriptStatus = status;
        }
        return asked;
    }

    @Test
    @DisplayName("a repository of packages with no script of its own: Run asks which, and only of those that can be run")
    void whichPackage() throws Exception {
        file("package.json", "{\"workspaces\":[\"apps/*\",\"packages/*\"]}");
        file("packages/ui/package.json", "{\"scripts\":{\"build\":\"tsc\"}}");
        assertThat(asked(null)).singleElement().asString().startsWith("says: ");
        file("apps/web/package.json", APP);
        assertThat(WhichPackage.ask(dir.toFile(), WhichPackage.runnable(dir.toFile())).at())
                .as("one is no question").isEqualTo(dir.resolve("apps/web").toFile());
        file("apps/docs/package.json", APP);
        assertThat(asked(null)).containsExactly("apps/docs", "apps/web");
        file("package.json", "{\"workspaces\":[\"apps/*\"],\"scripts\":{\"dev\":\"turbo dev\"}}");
        assertThat(run()).as("its own script comes first").isEqualTo("> npm run dev");
    }

    @Test
    @DisplayName("a framework with a console of its own gets it in the starter rack")
    void frameworks() throws Exception {
        for (String[] of : new String[][]{{"next", "nextjs"}, {"nuxt", "nuxt"}, {"astro", "astro"}, {"@sveltejs/kit", "sveltekit"}}) {
            file("package.json", "{\"devDependencies\":{\"vite\":\"8\",\"" + of[0] + "\":\"1\"}}");
            assertThat(new File(dir.toFile(), "package.json").setLastModified(1_800_000_000_000L + of[0].hashCode())).isTrue(); // the reader keeps what it read
            StarterRacks.Starter starter = StarterRacks.forProject(dir.toFile()).orElseThrow();
            assertThat(starter.id()).isEqualTo("framework");
            assertThat(starter.buildPatch().toString()).as(of[0]).contains("\"" + of[1] + "\"");
        }
    }
}
