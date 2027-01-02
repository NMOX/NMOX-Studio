package org.nmox.studio.ui.gettingstarted;

import java.util.List;
import java.util.Set;

/**
 * Getting Started, the pure half: the three first gestures of a new install
 * (make a project, run it, change it and see that), three more to try, and the
 * arithmetic of a checklist that ticks itself from records the product already
 * keeps — never a survey, never a network call. A step, once done, stays done
 * (the store merges, it does not recompute). The column disappears when the
 * three are ticked or when the user hides it: until 3.24.29 it stayed until an
 * AI had been asked something and an agent been connected.
 */
@org.openide.util.NbBundle.Messages({
    "GettingStarted_projectLabel=Make a project",
    "GettingStarted_projectGesture=New Project…  ⇧⌘N",
    "GettingStarted_runLabel=Run something",
    "GettingStarted_runGesture=▶ (F6), or GO on a rack device  ⌘9",
    "GettingStarted_changeLabel=Change it and save",
    "GettingStarted_changeGesture=the Browser shows a served page again by itself  ⌥⌘4",
    "GettingStarted_kvasirLabel=Ask KVASIR about code",
    "GettingStarted_kvasirGesture=select code → right-click → Ask KVASIR",
    "GettingStarted_learnLabel=Try a learning space",
    "GettingStarted_learnGesture=New Learning Space…  ⇧⌘L",
    "GettingStarted_agentLabel=Point an agent at the IDE",
    "GettingStarted_agentGesture=Tools ▸ Agent Port (MCP)…",
    "GettingStarted_progress={0} of {1}"
})
public final class GettingStarted {

    /**
     * Where a click on a step takes you (v2.69.9 — David's walk found every
     * step a dud: the rows were labels with a tooltip). A step is a door,
     * not a checkbox: clicking it opens the gesture's own surface, and the
     * tick still comes from the record the gesture leaves behind.
     */
    public record Target(Kind kind, String category, String id) {
        public enum Kind { ACTION, WINDOW, GUIDE }

        public static Target action(String category, String id) {
            return new Target(Kind.ACTION, category, id);
        }

        public static Target window(String topComponentId) {
            return new Target(Kind.WINDOW, null, topComponentId);
        }

        /** The user guide at an anchor, plus the gesture on the status line — for steps with no single action. */
        public static Target guide(String anchor) {
            return new Target(Kind.GUIDE, null, anchor);
        }
    }

    /** One step: a stable key, what the user does, where the gesture lives. */
    public record Step(String key, String label, String gesture, Target target) {
    }

    /** The three that make a first session, in order. */
    public static final List<Step> STEPS = List.of(
            new Step("project", Bundle.GettingStarted_projectLabel(), org.nmox.studio.core.util.Chords.forThisOs(Bundle.GettingStarted_projectGesture()),
                    Target.action("File", "org.nmox.studio.ui.actions.NewProjectAction")),
            new Step("run", Bundle.GettingStarted_runLabel(), org.nmox.studio.core.util.Chords.forThisOs(Bundle.GettingStarted_runGesture()),
                    Target.window("RackTopComponent")),
            new Step("change", Bundle.GettingStarted_changeLabel(), org.nmox.studio.core.util.Chords.forThisOs(Bundle.GettingStarted_changeGesture()),
                    Target.window("WebBrowserTopComponent")));

    /** Shown below them while the column is there; none of them holds it open. */
    public static final List<Step> MORE = List.of(
            new Step("learn", Bundle.GettingStarted_learnLabel(), org.nmox.studio.core.util.Chords.forThisOs(Bundle.GettingStarted_learnGesture()),
                    Target.action("File", "org.nmox.studio.ui.actions.NewLearningSpaceAction")),
            new Step("kvasir", Bundle.GettingStarted_kvasirLabel(), Bundle.GettingStarted_kvasirGesture(),
                    Target.guide("#kvasir--explain-the-last-failure")),
            // v2.84.0: the Agent Port had eight releases and no place on the
            // first-run checklist; the door is this module's thin action over
            // the rack's, so the door gate can see it in the ui layer
            new Step("agent", Bundle.GettingStarted_agentLabel(), Bundle.GettingStarted_agentGesture(),
                    Target.action("Tools", "org.nmox.studio.ui.gettingstarted.PointAnAgentAction")));

    private GettingStarted() {
    }

    /** How many of the three are done. */
    public static int done(Set<String> done) {
        int n = 0;
        for (Step s : STEPS) {
            if (done.contains(s.key())) {
                n++;
            }
        }
        return n;
    }

    /** "2 of 3" — the heading's count. */
    public static String progress(Set<String> done) {
        return Bundle.GettingStarted_progress(String.valueOf(done(done)), String.valueOf(STEPS.size()));
    }

    /** Whether the three are ticked. */
    public static boolean allDone(Set<String> done) {
        return done(done) == STEPS.size();
    }

    /** The first step not yet done, or null when all are. */
    public static Step next(Set<String> done) {
        for (Step s : STEPS) {
            if (!done.contains(s.key())) {
                return s;
            }
        }
        return null;
    }

    /** Whether the column shows: not hidden, and something left to do. */
    public static boolean visible(Set<String> done, boolean hidden) {
        return !hidden && !allDone(done);
    }
}
