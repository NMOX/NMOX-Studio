package org.nmox.studio.rack.service;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.logging.Logger;
import org.json.JSONObject;
import org.nmox.studio.core.spi.DocsScene;
import org.nmox.studio.rack.devices.DeviceType;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.projectstudio.RackPresets;
import org.openide.util.lookup.ServiceProvider;

/**
 * Stages KVASIR's picture: a test that really fails, and what KVASIR says
 * about it, in the language being painted.
 *
 * <p>Until 3.24.16 the failure was written onto the rack's bus past the
 * device it was said to come from, so VERITAS showed {@code P:0 F:0} and no
 * FAIL lamp beside KVASIR's words about its failed test. Here VERITAS runs
 * the suite of a small cart whose discount takes ten off instead of ten
 * percent (its reporter writes to the error stream, the one KVASIR is given
 * lines of), and the cable from its FAIL jack makes KVASIR ask, as it does for
 * anybody who has given their consent. The answer comes from the real
 * service; without a key the picture is skipped.
 */
@ServiceProvider(service = DocsScene.class)
public final class DocsKvasir implements DocsScene {

    private static final Logger LOG = Logger.getLogger(DocsKvasir.class.getName());

    /** The scene's name, as its picture is named. */
    public static final String ID = "kvasir-explain";

    /** The project's name; a repository name, so it is not translated. */
    static final String PROJECT = "checkout";

    /** Faceplate texts that mean KVASIR has said nothing about the failure: no picture then. */
    static final List<String> REFUSALS = List.of(
            "NO API KEY", "NEEDS CONSENT", "NEEDS YOUR OK", "NOTHING TO EXPLAIN",
            "PRESS EXPLAIN", "CONSULTING", "OFFLINE", "COOLING DOWN");

    /** How long the failure's balloon is given to go; it covers the console's corner. */
    static final int BALLOON_MS = 20_000;

    private long openedAt;
    private long pressedAt;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public File stage(File home, String fixtures, String lang) throws IOException {
        return DocsStaging.trust(cart(new File(new File(home, "NMOX"), PROJECT)));
    }

    /** The cart, its suite with the one test that fails, and its rack. */
    static File cart(File dir) throws IOException {
        Files.createDirectories(dir.toPath());
        write(dir, "package.json", """
                {
                  "name": "checkout",
                  "version": "0.9.0",
                  "private": true,
                  "type": "module",
                  "scripts": {
                    "test": "node --test --test-reporter=spec --test-reporter-destination=stderr"
                  }
                }
                """);
        write(dir, "cart.js", """
                export function total(items, code) {
                  const sum = items.reduce((so, item) => so + item.price * item.count, 0);
                  const off = code === 'SAVE10' ? 10 : 0;
                  if (off) console.error(`cart.js: ${code} takes ${off} off ${sum}`);
                  return sum - off;
                }
                """);
        write(dir, "cart.test.js", """
                import { test } from 'node:test';
                import assert from 'node:assert/strict';
                import { total } from './cart.js';

                const cart = [{ price: 15, count: 2 }, { price: 10, count: 1 }];

                test('SAVE10 takes ten percent off, 40 becomes 36', () => {
                  assert.equal(total(cart, 'SAVE10'), 36);
                });

                test('an empty cart costs nothing', () => {
                  assert.equal(total([]), 0);
                });

                test('a cart costs the sum of its items', () => {
                  assert.equal(total(cart), 40);
                });
                """);
        DocsStaging.writePatch(dir, patch());
        return dir;
    }

    /** VERITAS, KVASIR on its FAIL jack, and MONITOR on its output. */
    static JSONObject patch() {
        return RackPresets.buildPatchFrom(rack -> {
            RackDevice tests = RackPresets.add(rack, DeviceType.TEST, null);
            RackDevice kvasir = RackPresets.add(rack, DeviceType.KVASIR, null);
            RackDevice console = RackPresets.add(rack, DeviceType.CONSOLE, java.util.Map.of("tap", "0"));
            rack.connect(tests.getPort("fail"), kvasir.getPort("explain"));
            rack.connect(tests.getPort("out"), console.getPort("in"));
        });
    }

    private static void write(File dir, String name, String text) throws IOException {
        Files.writeString(new File(dir, name).toPath(), text, StandardCharsets.UTF_8);
    }

    @Override
    public void arrange() {
        openedAt = System.currentTimeMillis();
        pressedAt = 0;
    }

    /** The suite has failed, KVASIR has answered, and the balloon about the failure has gone. */
    @Override
    public boolean ready() {
        RackDevice tests = DocsStaging.racked("VERITAS");
        RackDevice kvasir = DocsStaging.racked("KVASIR");
        long now = System.currentTimeMillis();
        if (tests == null || kvasir == null || now - openedAt < DocsRackRun.HOLD_MS) {
            return false;
        }
        if (pressedAt == 0) {
            pressedAt = DocsStaging.press(tests, "TEST") ? now : 0;
            return false;
        }
        boolean done = "P:2 F:1".equals(DocsStaging.lcd(tests, "test tally"))
                && DocsStaging.lit(tests, "FAIL")
                && !DocsStaging.lit(kvasir, "THINK")
                && answered(DocsStaging.lcds(kvasir))
                && now - pressedAt > BALLOON_MS;
        if (!done && now - pressedAt > 60_000) {
            LOG.warning("KVASIR has not answered; its faceplate reads: "
                    + DocsStaging.lcds(kvasir).replace('\n', ' ').strip());
        }
        return done;
    }

    /** True when KVASIR's faceplate holds a diagnosis and not a refusal or its idle hint. */
    static boolean answered(String lcds) {
        return lcds != null && !lcds.isBlank() && REFUSALS.stream().noneMatch(lcds::contains);
    }
}
