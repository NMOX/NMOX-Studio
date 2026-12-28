package org.nmox.studio.ui.tasks;

import java.io.File;
import java.io.IOException;
import org.nmox.studio.core.util.SelfWriteTracker;

/** The Task Board's file for {@code application}'s tests: its reader is this package's own. */
public final class TasksFile {

    public static final String NAME = TasksIO.FILENAME;
    public static final int WRITES = TaskBoard.FORMAT;

    /** What a load found: whether the window may write the file, the copy it kept, and the board as it would be written. */
    public record Read(boolean readOnly, String kept, String json) {
    }

    private TasksFile() {
    }

    public static Read read(File dir) {
        TasksIO.LoadOutcome o = TasksIO.load(dir);
        return new Read(o.readOnly(), o.rescuedAs(), o.board().toJson());
    }

    public static void save(File dir, String json) throws IOException {
        TasksIO.save(dir, TaskBoard.fromJson(json), new SelfWriteTracker());
    }

    /** The board a document holds, for a look at its fields. */
    public static Object board(String json) {
        return TaskBoard.fromJson(json);
    }
}
