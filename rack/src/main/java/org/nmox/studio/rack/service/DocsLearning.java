package org.nmox.studio.rack.service;

import java.io.File;
import java.io.IOException;
import java.util.List;
import org.nmox.studio.core.spi.DocsScene;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.projectstudio.LearningCatalog;
import org.nmox.studio.rack.projectstudio.LearningSpace;
import org.openide.util.lookup.ServiceProvider;

/**
 * Stages an open learning space (3.24.16): its tutorial, its sample and the
 * live interpreter it wired, with the tutorial's own first lines typed in.
 *
 * <p>The space is made by the product ({@link LearningSpace#create}), so its
 * files are the ones a reader gets. The interpreter is the installed
 * {@code python3}, started with the device's START button.
 */
@ServiceProvider(service = DocsScene.class)
public final class DocsLearning implements DocsScene {

    /** The scene's name, as its picture is named. */
    public static final String ID = "learning-space";

    /** The space that is opened. */
    static final String SPACE = "python";

    /** What is typed, one line at a time: the space's own hints. */
    static final List<String> TYPED = List.of(
            "print('hello, world')",
            "sum(range(1, 101))",
            "[x * x for x in range(10)]",
            "def greet(name): return f'Hello, {name}!'",
            "",
            "greet('Python')");

    private long openedAt;
    private boolean started;
    private int typed;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public File stage(File home, String fixtures, String lang) throws IOException {
        // the product's own create() trusts the folder it makes, so ask about the store first
        if (!DocsStaging.trustIsForgotten()) {
            return null;
        }
        return LearningSpace.create(LearningCatalog.find(SPACE));
    }

    /** The files the picture shows: the tutorial, then the sample. */
    public static List<String> shown() {
        LearningCatalog.Space space = LearningCatalog.find(SPACE);
        return List.of(space.openFile(), space.files().get(0).path());
    }

    @Override
    public void arrange() {
        openedAt = System.currentTimeMillis();
        started = false;
        typed = 0;
    }

    /** One step for each time it is asked: START, then one line of the hints. */
    @Override
    public boolean ready() {
        RackDevice repl = DocsStaging.racked("REPL");
        if (repl == null || System.currentTimeMillis() - openedAt < DocsRackRun.HOLD_MS) {
            return false;
        }
        if (!started) {
            started = DocsStaging.press(repl, "START");
            return false;
        }
        if (!DocsStaging.lit(repl, "LIVE")) {
            return false;
        }
        if (typed < TYPED.size()) {
            typed += DocsStaging.type(repl, "REPL input", TYPED.get(typed)) ? 1 : 0;
            return false;
        }
        return DocsStaging.textOf(repl, "REPL session").contains("'Hello, Python!'");
    }
}
