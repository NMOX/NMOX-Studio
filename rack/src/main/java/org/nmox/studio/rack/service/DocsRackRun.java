package org.nmox.studio.rack.service;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import org.json.JSONObject;
import org.nmox.studio.core.spi.DocsScene;
import org.nmox.studio.core.util.DocsFixtures;
import org.nmox.studio.rack.devices.DeviceType;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.projectstudio.RackPresets;
import org.openide.util.lookup.ServiceProvider;

/**
 * Stages the rack's own picture (3.24.15): a run that is under way.
 *
 * <p>Until then the rack was photographed idle: five devices that said
 * READY, a blank MONITOR, under a text about signals. Here the demo shop is
 * a small Node program with a test suite and a server, and the rack runs it:
 * VERITAS runs the suite, its OK starts SURGE, SURGE's RUNNING starts
 * TEMPO's clock and its URL tells PING where to ask, and from then on PING
 * asks the shop every five seconds and MONITOR prints what everybody says.
 *
 * <p>Nothing here is fed: the one thing the scene does is press TEST. The
 * scripts need the installed {@code node} and the loopback and nothing else,
 * no package is installed, and the grant they need goes to a preference
 * store in memory or is not given ({@link DocsStaging#trust}).
 */
@ServiceProvider(service = DocsScene.class)
public final class DocsRackRun implements DocsScene {

    /** The scene's name, as its picture is named. */
    public static final String ID = "task-rack";

    /** Where the shop listens; SURGE's PORT knob says the same. */
    static final int PORT = 8080;

    /**
     * How long after the project is opened the TEST button is pressed: the
     * platform reads a project it has just opened, and its progress bar in
     * the status line would be in the picture.
     */
    static final int HOLD_MS = 8_000;

    private long openedAt;
    private boolean pressed;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public File stage(File home, String fixtures, String lang) throws IOException {
        return DocsStaging.trust(shop(DocsFixtures.projectDir(home)));
    }

    /** The shop and its rack, written into {@code dir}; Block Studio's picture is of the same shop. */
    public static File shop(File dir) throws IOException {
        Files.createDirectories(dir.toPath());
        write(dir, "package.json", """
                {
                  "name": "storefront",
                  "version": "1.4.0",
                  "private": true,
                  "type": "module",
                  "scripts": {
                    "dev": "node server.js",
                    "test": "node --test --test-reporter=spec"
                  }
                }
                """);
        write(dir, "roasts.js", """
                export const roasts = [
                  { name: 'Huehuetenango', price: 14.5, kilos: 12 },
                  { name: 'Yirgacheffe', price: 16, kilos: 0 },
                  { name: 'Sidamo', price: 15, kilos: 7 },
                  { name: 'Tarrazu', price: 13.5, kilos: 21 },
                ];

                /** What can be ordered today. */
                export function inStock(list = roasts) {
                  return list.filter(roast => roast.kilos > 0);
                }

                /** The price of an order; from five kilos on, ten percent less. */
                export function priceOf(roast, kilos) {
                  const full = roast.price * kilos;
                  return kilos >= 5 ? full * 0.9 : full;
                }
                """);
        write(dir, "roasts.test.js", """
                import { test } from 'node:test';
                import assert from 'node:assert/strict';
                import { inStock, priceOf, roasts } from './roasts.js';

                test('every roast has a price', () => {
                  assert.ok(roasts.every(roast => roast.price > 0));
                });

                test('a sold-out roast is not offered', () => {
                  assert.equal(inStock().some(roast => roast.name === 'Yirgacheffe'), false);
                });

                test('a small order costs the full price', () => {
                  assert.equal(priceOf({ price: 15 }, 2), 30);
                });

                test('five kilos cost ten percent less', () => {
                  assert.equal(priceOf({ price: 10 }, 5), 45);
                });
                """);
        write(dir, "server.js", """
                import { createServer } from 'node:http';
                import { inStock } from './roasts.js';

                const port = %d;

                createServer((request, response) => {
                  const started = performance.now();
                  const found = request.url === '/roasts';
                  const body = found ? inStock() : { error: 'not found' };
                  response.writeHead(found ? 200 : 404, { 'content-type': 'application/json' });
                  response.end(JSON.stringify(body));
                  const took = (performance.now() - started).toFixed(1);
                  console.log(`${request.method} ${request.url} ${response.statusCode} ${took} ms`);
                }).listen(port, '127.0.0.1', () => {
                  console.log(`the shop is open at http://localhost:${port}/roasts`);
                });
                """.formatted(PORT));
        DocsStaging.writePatch(dir, patch());
        return dir;
    }

    /** VERITAS starts SURGE, SURGE starts the clock, the clock makes PING ask. */
    static JSONObject patch() {
        return RackPresets.buildPatchFrom(rack -> {
            RackDevice tests = RackPresets.add(rack, DeviceType.TEST, null);
            RackDevice server = RackPresets.add(rack, DeviceType.DEV_SERVER, Map.of("port", "4"));
            // the console in the middle: the two cables that hang into it need the room under it
            RackDevice console = RackPresets.add(rack, DeviceType.CONSOLE, Map.of("tap", "0"));
            RackDevice clock = RackPresets.add(rack, DeviceType.TEMPO, Map.of("rate", "0"));
            RackDevice ping = RackPresets.add(rack, DeviceType.HTTP, null);
            rack.connect(tests.getPort("ok"), server.getPort("run"));
            rack.connect(tests.getPort("out"), console.getPort("in"));
            rack.connect(server.getPort("running"), clock.getPort("enable"));
            rack.connect(server.getPort("url"), ping.getPort("url"));
            rack.connect(server.getPort("out"), console.getPort("in"));
            rack.connect(clock.getPort("tick"), ping.getPort("send"));
        });
    }

    private static void write(File dir, String name, String text) throws IOException {
        Files.writeString(new File(dir, name).toPath(), text, StandardCharsets.UTF_8);
    }

    @Override
    public void arrange() {
        openedAt = System.currentTimeMillis();
        pressed = false;
    }

    /** The suite is green, the shop answers, and the clock has asked it three times. */
    @Override
    public boolean ready() {
        RackDevice tests = DocsStaging.racked("VERITAS");
        if (tests == null || System.currentTimeMillis() - openedAt < HOLD_MS) {
            return false;
        }
        if (!pressed) {
            pressed = DocsStaging.press(tests, "TEST");
            return false;
        }
        return "P:4 F:0".equals(DocsStaging.lcd(tests, "test tally"))
                && DocsStaging.lit(DocsStaging.racked("SURGE"), "LIVE")
                && DocsStaging.lit(DocsStaging.racked("PING"), "2XX")
                && DocsStaging.number(DocsStaging.lcd(DocsStaging.racked("TEMPO"), "tick count")) >= 3;
    }

    /**
     * The clock's lamp is lit and the shop's answer is in: a quarter of a
     * second out of every five, in which the meters are up and the signals
     * are on the cables.
     */
    @Override
    public boolean moment() {
        return DocsStaging.lit(DocsStaging.racked("TEMPO"), "TICK")
                && DocsStaging.lit(DocsStaging.racked("PING"), "2XX")
                && DocsStaging.lit(DocsStaging.racked("SURGE"), "RUN") // it blinks
                && DocsStaging.level(DocsStaging.racked("SURGE"), "ACTIVITY") > 0.3;
    }
}
