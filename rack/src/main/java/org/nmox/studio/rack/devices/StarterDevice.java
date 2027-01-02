package org.nmox.studio.rack.devices;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * The device file a person begins with: one that works, in the folder where
 * the shelf finds it. Each part of it is there to be changed, and a key that
 * begins with an underscore is a remark nobody reads.
 */
public final class StarterDevice {

    private static final int MOST = 200;

    private StarterDevice() {
    }

    /** What is written. {@code number} 1 has no number in its name. */
    static String text(int number) {
        return """
                {
                  "_about": "A device is a file. Save it, and the shelf shows what you changed. A key that begins with _ is a remark.",
                  "id": "%s",
                  "title": "MY DEVICE%s",
                  "tagline": "The newest commits of this project",
                  "category": "AUTOMATE",
                  "usage": "SHOW prints the newest commits of the project that is open.\\nPatch DONE onward to start the next device when it has ended.",
                  "accent": "#4FC3F7",
                  "ports": [
                    { "id": "run", "label": "RUN", "direction": "IN", "signal": "TRIGGER" },
                    { "id": "done", "label": "DONE", "direction": "OUT", "signal": "TRIGGER" }
                  ],
                  "knobs": [
                    { "key": "count", "label": "COUNT", "options": ["5", "10", "20"] }
                  ],
                  "buttons": [
                    {
                      "_command": "One word for each argument. {{count}} is what the knob is set to.",
                      "label": "SHOW",
                      "role": "QUERY",
                      "command": ["git", "log", "--oneline", "-n", "{{count}}"],
                      "trigger": "run",
                      "emit": "done"
                    }
                  ]
                }
                """.formatted(id(number), number == 1 ? "" : " " + number);
    }

    private static String id(int number) {
        return "com.example.my-device" + (number == 1 ? "" : "-" + number);
    }

    /** The files as text: one that cannot be read as a device today has its id tomorrow. */
    private static String whatIsThere(Path folder) throws IOException {
        StringBuilder all = new StringBuilder();
        try (java.util.stream.Stream<Path> files = Files.list(folder)) {
            for (Path file : files.filter(f -> f.toString().toLowerCase(java.util.Locale.ROOT).endsWith(".json") && Files.isRegularFile(f)).toList()) {
                try {
                    all.append(org.nmox.studio.core.util.BoundedReads.readOwn(file)).append('\n');
                } catch (IOException | RuntimeException unreadable) {
                    // the shelf says so; it has no id that anybody could read
                }
            }
        }
        return all.toString();
    }

    /** Writes one more, beside what is there and over nothing, and answers where. Not on the event thread. */
    public static File write() throws IOException {
        Path folder = Files.createDirectories(UserDevices.dropInDir().toPath());
        String there = whatIsThere(folder);
        for (int number = 1; number <= MOST; number++) {
            if (there.contains('"' + id(number) + '"')) {
                continue; // a file with another name has that id, and two devices of one id are one device
            }
            Path file = folder.resolve(number == 1 ? "my-device.json" : "my-device-" + number + ".json");
            try {
                Files.write(file, text(number).getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                UserDevices.lookAgain();
                return file.toFile();
            } catch (FileAlreadyExistsException taken) {
                // the next number
            }
        }
        throw new IOException(folder + " holds " + MOST + " files of that name");
    }
}
