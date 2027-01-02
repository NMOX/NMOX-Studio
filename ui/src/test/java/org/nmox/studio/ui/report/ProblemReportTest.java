package org.nmox.studio.ui.report;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProblemReportTest {

    @Test
    @DisplayName("The tail keeps the LAST lines, in order, blank lines dropped")
    void tail() {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= 100; i++) {
            sb.append("line ").append(i).append(i % 7 == 0 ? "\n\n" : "\n");
        }
        String t = ProblemReport.tail(sb.toString(), 5);
        assertThat(t).isEqualTo("line 96\nline 97\nline 98\nline 99\nline 100");
        assertThat(ProblemReport.tail("", 5)).isEmpty();
        assertThat(ProblemReport.tail(null, 5)).isEmpty();
    }

    @Test
    @DisplayName("Redaction: home path → ~, login → <user>, credential shapes → [redacted]")
    void redact() {
        String log = "INFO: opened /Users/david/NMOX/app (user david)\n"
                + "WARNING: header Authorization: Bearer abcdefghijklmnop\n"
                + "key sk-ant-api03-verysecretvalue123 ghp_0123456789abcdef api_key=hunter2xyz\n"
                + "fine: token count 12";
        String r = ProblemReport.redact(log, "/Users/david", "david");
        assertThat(r).contains("opened ~/NMOX/app (user <user>)");
        assertThat(r).doesNotContain("/Users/david").doesNotContain("abcdefghijklmnop")
                .doesNotContain("sk-ant-").doesNotContain("ghp_0123").doesNotContain("hunter2");
        assertThat(r).contains("[redacted]");
        // a short login never becomes a blanket replacement, and prose survives
        assertThat(ProblemReport.redact("token count 12 by al", "/home/al", "al")).isEqualTo("token count 12 by al");
    }

    @Test
    @DisplayName("The rack's last failed run rides the report — device, command, exit, error lines — or nothing")
    void lastFailure() {
        ProblemReport.LastFailure f = new ProblemReport.LastFailure("VERITAS", "npm test -- --ci", 1,
                java.util.List.of("FAIL src/cart.test.js", "  ● total › applies discount"), 4321);
        String body = ProblemReport.compose("2.65.0", "os", "java", "SEVERE: x", f);
        assertThat(body).contains("**Last failed run**").contains("- Device: VERITAS")
                .contains("- Command: `npm test -- --ci`").contains("- Exit code: 1 after 4321 ms")
                .contains("```\nFAIL src/cart.test.js\n  ● total › applies discount\n```");
        assertThat(body.indexOf("Last failed run")).isLessThan(body.indexOf("Log tail"));
        // a backtick in the command cannot break the markdown code span
        assertThat(ProblemReport.compose("v", "o", "j", "", new ProblemReport.LastFailure("d", "echo `x`", 2,
                java.util.List.of(), 0))).contains("- Command: `echo 'x'`").doesNotContain("after 0 ms");
        assertThat(ProblemReport.compose("v", "o", "j", "", null)).doesNotContain("Last failed run");
    }

    @Test
    @DisplayName("The composed body carries environment first; a clipped URL keeps it and says so")
    void composeAndUrl() {
        String body = ProblemReport.compose("2.64.0", "Mac OS X 15.6 (aarch64)", "25.0.1 (Azul)", "SEVERE: boom");
        assertThat(body).startsWith("**What happened**").contains("- NMOX Studio: 2.64.0")
                .contains("- OS: Mac OS X 15.6 (aarch64)").contains("```\nSEVERE: boom\n```");
        assertThat(ProblemReport.compose(null, null, null, null)).contains("dev build").doesNotContain("Log tail");
        String url = ProblemReport.issueUrl("NMOX Studio 2.64.0: ", body);
        assertThat(url).startsWith(ProblemReport.NEW_ISSUE + "?title=NMOX%20Studio%202.64.0").hasSizeLessThanOrEqualTo(ProblemReport.MAX_URL_CHARS);
        assertThat(ProblemReport.clipped(url)).isFalse();
        String huge = ProblemReport.compose("2.64.0", "os", "java", "x".repeat(20_000));
        String clippedUrl = ProblemReport.issueUrl("t", huge);
        assertThat(clippedUrl).hasSizeLessThanOrEqualTo(ProblemReport.MAX_URL_CHARS);
        assertThat(ProblemReport.clipped(clippedUrl)).isTrue();
        String decoded = URLDecoder.decode(clippedUrl.substring(clippedUrl.indexOf("body=") + 5), StandardCharsets.UTF_8);
        assertThat(decoded).startsWith("**What happened**").contains("- NMOX Studio: 2.64.0").endsWith("for the rest]");
    }

    @Test
    @DisplayName("Every common way a log or a command writes a credential is taken out, and the words around it stay")
    void redactsWhatItUsedToLetThrough() {
        // put together here, so that no scanner takes the test for a leak
        String tail = "0123456789abcdefABCDEF01";
        for (String leak : java.util.List.of("sk-" + "proj-" + tail, "gh" + "s_" + tail, "gl" + "pat-" + tail, "xox" + "b-" + tail,
                "AK" + "IA" + "ABCDEFGHIJKLMNOP", "AS" + "IA" + "ABCDEFGHIJKLMNOP", "AI" + "za" + tail, "np" + "m_" + tail, "do" + "p_v1_" + tail,
                "sk" + "_live_" + tail, "ey" + "J" + tail + ".payload.signature")) {
            assertThat(ProblemReport.redact("before " + leak + " after", "/Users/x", "nobody"))
                    .isEqualTo("before [redacted] after");
        }
        record Case(String line, String secret) {
        }
        for (Case c : java.util.List.of(
                new Case("body {\"password\": \"correct horse\", \"id\": 7}", "horse"),
                new Case("{\"client_secret\":\"abc12345\"}", "abc12345"),
                new Case("DB_PASSWORD=hunter2xyz npm start", "hunter2xyz"),
                new Case("deploy --token abc12345 --prod", "abc12345"),
                new Case("Authorization: Basic dXNlcjpwYXNz", "dXNlcjpwYXNz"),
                new Case("retry with basic dXNlcjpwYXNz", "dXNlcjpwYXNz"),
                new Case("connecting to postgres://shop:s3cr3t@db.example.com/shop", "s3cr3t"),
                new Case("remote https://oauth2:t0k3n@gitlab.com/g/p.git", "t0k3n"),
                new Case("author ada@example.com wrote", "ada@"),
                new Case("-----BEGIN RSA PRIVATE KEY-----\nMIIabc\nMIIdef\n-----END RSA PRIVATE KEY-----", "MII"),
                new Case("-----BEGIN PRIVATE KEY-----\nMIIabc", "MII"))) {
            assertThat(ProblemReport.redact(c.line(), "/Users/x", "nobody")).as(c.line()).doesNotContain(c.secret());
        }
        assertThat(ProblemReport.redact("connecting to postgres://shop:s3cr3t@db.example.com/shop", null, null))
                .as("where it went is what the report is about").isEqualTo("connecting to postgres://[redacted]@db.example.com/shop");
        for (String prose : java.util.List.of("Unexpected token } in JSON at position 4", "task-runner-with-a-long-name-of-its-own",
                "added react@18.2.0", "cloned git@github.com:NMOX/NMOX-Studio.git", "the token: ok", "basic information about it")) {
            assertThat(ProblemReport.redact(prose, "/Users/x", "nobody")).isEqualTo(prose);
        }
    }

    /** Every shape the review of 3.24.14 got through, with a made-up value in it. */
    @Test
    @DisplayName("Whatever this product and its tools write, the value is gone: headers, addresses, flags, JSON in JSON, keys of chains")
    void nothingGetsThrough() {
        String s = "Q7f3kZ9xLm2Pv8Rt4Wb6";
        String hex = "4f3edf983ac636a65a842ce7c78d9aa706d3b113bce9c46f30d7d21715b23b1d";
        for (String line : java.util.List.of(
                "{accept=[*/*], authorization=[Bearer #], user-agent=[x]}", "{Authorization=[Basic #==]}", "\"Authorization\": [\"Bearer #\"]",
                "\"authorization\": [\n  \"Bearer #\"\n]", "Authorization: ApiKey #", "Authorization: Negotiate #",
                "Authorization: AWS4-HMAC-SHA256 Credential=AKID/20261230, Signature=#", "Authorization: Digest username=\"x\", response=\"#\"",
                "Proxy-Authorization: Basic #", "Cookie: session=#; theme=dark", "Set-Cookie: JSESSIONID=#; Path=/", "X-Api-Key: #",
                "{x-goog-api-key=[#]}", "X-Auth-Key: #", "X-Vault-Token: [ # ]", "x-functions-key: #",
                "GET /cb?access%3Dgh" + "p_#", "GET /cb?k%3Dsk-" + "ant-api03-#", "body: user%3Dada%26password%3D#", "MY_gh" + "p_#",
                "https://maps.example.com/js?key=#", "https://mainnet.infura.io/v3/#", "https://eth-mainnet.g.alchemy.com/v2/#",
                "https://x.blob.core.windows.net/c?sv=2022&sig=#%3D", "https://b.s3.amazonaws.com/k?X-Amz-Credential=AKID&X-Amz-Signature=#",
                "https://hooks.slack.com/services/T000/B000/#", "https://discord.com/api/webhooks/123456789/#",
                "forge create --private-key 0x" + hex + " src/A.sol:A", "PRIVATE_KEY=0x" + hex, "(0) 0x" + hex,
                "MNEMONIC=\"legal winner #\"", "forge script --mnemonic \"legal winner #\"", "tool --token \"a #\"",
                "$ curl -u shop:# https://api.example.com", "$ mysql -u root -p# shop", "jdbc:oracle:thin:shop/#@db:1521:xe",
                "jdbc:sqlserver://db;user=sa;password={# x y};encrypt=true", "postgres://shop:abc@#@db/shop", "postgres://shop:p'#@db/shop",
                "mongodb://shop:ab/#@c0.mongodb.net/shop", "//registry.npmjs.org/:_auth=#==", "{\"auths\":{\"ghcr.io\":{\"auth\":\"#\"}}}",
                "{\"password\":\"ab\\\"#\"}", "{\\\"password\\\":\\\"#\\\"}", "{\n  \"password\":\n    \"#\"\n}", "'password' => '#'", ":password=>\"#\"",
                "host=db password='correct horse #'", "<password>#</password>", "Server=db;Uid=sa;Pwd=#;", "SMTP_PASS=#",
                "AccountName=x;AccountKey=#==;EndpointSuffix=core.windows.net", "secret_key_base: #", "credentials=#",
                "hvs.##", "ya29.a0Af#", "GOC" + "SPX-#", "SG" + ".#.#", "gl" + "rt-#", "py" + "pi-AgEI#", "Basic #",
                "Caused by: PSQLException: jdbc:postgresql://db/x?user=u&password=# failed", "\tat x (https://u:#@h/a.js:1:2)",
                "x".repeat(390) + " password=#")) {
            String out = ProblemReport.logPart(line.replace("#", s), "/Users/ada", "ada");
            assertThat(out).as(line).doesNotContain(s.substring(0, 6)).doesNotContain(hex).doesNotContain("winner");
        }
        assertThat(ProblemReport.redact("password=abc x", null, null)).as("a short one").isEqualTo("[redacted] x");
        for (String fine : java.util.List.of("npm ERR! 404 Not Found - GET https://registry.npmjs.org/@acme/tokenizer - Not found",
                "GET http://localhost:5173/node_modules/.vite/deps/@vue/shared.js 404", "https://unpkg.com/react@18.2.0/index.js failed",
                "error TS1005: Unexpected token: 'expected'. at src/a.ts:4", "designTokens: loaded 14 tokens from src/tokens.css",
                "FATAL: password authentication failed for user \"shop\"", "\tat org.nmox.studio.rack.service.KvasirKeys.token(KvasirKeys.java:88)",
                "\tat java.base@25.0.1/java.lang.Thread.run(Thread.java:1474)", "error in icons/logo@home.png", "unknown option --token-limit given to tool",
                "tool --secrets-dir config/secrets --out dist", "basic authentication is off", "GET /api/v1/users/list-of-everything-we-have 500")) {
            assertThat(ProblemReport.logPart(fine, "/Users/ada", "ada")).as("what a report is for").isEqualTo(fine);
        }
    }

    @Test
    @DisplayName("Secrets are looked for in the whole text and only then is it cut: a key across the lines of a log or of a failed run")
    void maskedBeforeItIsCut() {
        String body = "MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcw\n".repeat(60);
        assertThat(ProblemReport.logPart("-----BEGIN PRIVATE KEY-----\n" + body + "-----END PRIVATE KEY-----\nafter", "/h", "nobody"))
                .as("its first line is older than the forty that are kept").isEqualTo("[redacted]\nafter");
        assertThat(ProblemReport.logPart("-----BEGIN PRIVATE KEY-----\n" + body, "/h", "nobody"))
                .as("its last line is not written yet, and its first is not among the forty").isEqualTo("[redacted]");
        assertThat(ProblemReport.logPart("x".repeat(380) + " np" + "m_Q7f3kZ9xLm2Pv8Rt4Wb6Q7f3kZ9xLm2Pv8Rt4Wb6", "/h", "nobody"))
                .as("the cut of a long line leaves too little of it to be known").doesNotContain("Q7f3");
        assertThat(ProblemReport.logPart("vQIBADANBg\n" + body + "-----END RSA PRIVATE KEY-----\nafter", "/h", "nobody"))
                .as("the part of the log that was read begins inside it").isEqualTo("[redacted]\nafter");
        assertThat(ProblemReport.errorPart(java.util.List.of("-----BEGIN RSA PRIVATE KEY-----", "MIIEvQIB", "ggSjAgEA"), "/h", "nobody"))
                .containsExactly("[redacted]");
        assertThat(ProblemReport.errorPart(new org.nmox.studio.rack.engine.KvasirClient.FailureContext("SOLDER", "deploy", 1,
                java.util.List.of("Error: refused", "-----BEGIN PRIVATE KEY-----", "MIIEvQIB", "ggSjAgEA", "-----END PRIVATE KEY-----"), "shop", 1).errorLines(), "/h", "nobody"))
                .as("as the report gets them, from the record of a failed run").containsExactly("Error: refused", "[redacted]");
        assertThat(ProblemReport.errorPart(java.util.List.of("  \"password\":", "    \"Q7f3kZ9x\"", "}"), "/h", "nobody").toString())
                .doesNotContain("Q7f3");
        assertThat(ProblemReport.errorPart(java.util.List.of("x".repeat(9000)), "/h", "nobody").getFirst())
                .hasSizeLessThan(ProblemReport.MAX_LINE_CHARS + 2);
    }

    @Test
    @DisplayName("Of a folded trace the first frames stay, and the first of ours behind them")
    void ourOwnFramesStay() {
        String trace = "java.nio.file.NoSuchFileException: x\n" + "\tat java.base/sun.nio.A.b(A.java:1)\n".repeat(9)
                + "\tat org.nmox.studio.X.reads(X.java:7)\n" + "\tat java.base/java.lang.C.d(C.java:2)\n".repeat(3);
        assertThat(ProblemReport.tail(trace, 40).lines().skip(7).toList())
                .containsExactly("\t[3 more frames]", "\tat org.nmox.studio.X.reads(X.java:7)", "\t[3 more frames]");
    }

    @Test
    @DisplayName("The home folder is found however the log spells it, and a login only where it is a word")
    void homeInEverySpelling() {
        String home = "C:\\Users\\Ada L";
        assertThat(ProblemReport.redact("C:\\Users\\Ada L\\shop | c:\\users\\ada l\\shop | file:/C:/Users/Ada%20L/shop"
                + " | C:/Users/Ada L/shop | \"C:\\\\Users\\\\Ada L\\\\shop\"", home, "Ada L"))
                .doesNotContainIgnoringCase("ada").contains("~\\shop").contains("file:/~/shop");
        assertThat(ProblemReport.redact("/home/dev/shop by dev, a webdev, for developers", "/home/dev", "dev"))
                .isEqualTo("~/shop by <user>, a webdev, for developers");
        assertThat(ProblemReport.redact("file:/C:/Users/J%C3%BCrgen/shop", "C:\\Users\\J\u00fcrgen", "J\u00fcrgen"))
                .as("an address writes such a letter as its bytes").isEqualTo("file:/~/shop");
        assertThat(ProblemReport.redact("/HOME/dev", "/home/dev", null)).as("another folder on Linux").isEqualTo("/HOME/dev");
    }

    @Test
    @DisplayName("The short name Windows gives a home folder is that folder too")
    void theShortName() {
        String home = "C:\\Users\\someonelong";
        assertThat(ProblemReport.redact("# C:\\Users\\SOMEON~1\\AppData\\Local\\Temp\\hs_err_pid1.log and c:/users/someon~1/x", home, "someonelong"))
                .isEqualTo("# ~\\AppData\\Local\\Temp\\hs_err_pid1.log and ~/x");
        assertThat(ProblemReport.redact("C:\\Users\\Public\\x", home, "someonelong")).isEqualTo("C:\\Users\\Public\\x");
    }

    @Test
    @DisplayName("One long stack trace does not push the error before it out of the tail")
    void aTraceIsFolded() {
        String trace = "SEVERE: the reason\njava.io.IOException: gone\n"
                + java.util.stream.IntStream.range(0, 50).mapToObj(i -> "\tat org.nmox.A.b" + i + "(A.java:" + i + ")\n")
                        .collect(java.util.stream.Collectors.joining())
                + "Caused by: something\n\tat org.nmox.C.d(C.java:1)\nINFO: later";
        assertThat(ProblemReport.tail(trace, 40).lines().toList()).containsExactly("SEVERE: the reason", "java.io.IOException: gone",
                "\tat org.nmox.A.b0(A.java:0)", "\tat org.nmox.A.b1(A.java:1)", "\tat org.nmox.A.b2(A.java:2)",
                "\tat org.nmox.A.b3(A.java:3)", "\tat org.nmox.A.b4(A.java:4)", "\tat org.nmox.A.b5(A.java:5)",
                "\t[44 more frames]", "Caused by: something", "\tat org.nmox.C.d(C.java:1)", "INFO: later");
        assertThat(ProblemReport.tail(trace.substring(0, trace.indexOf("Caused by")), 40)).endsWith("\t[44 more frames]");
        assertThat(ProblemReport.shortLines("a\n" + "x".repeat(2000)).lines().toList())
                .containsExactly("a", "x".repeat(ProblemReport.MAX_LINE_CHARS) + "\u2026");
    }

    @Test
    @DisplayName("A report that is too long for the address loses its oldest log lines, and keeps the newest")
    void theNewestLinesStay() {
        String log = java.util.stream.IntStream.range(0, 40).mapToObj(i -> "line " + i + " " + "\u00e9".repeat(60))
                .collect(java.util.stream.Collectors.joining("\n"));
        String url = ProblemReport.issueUrl("t", ProblemReport.compose("3.24.14", "os", "java", log, null));
        assertThat(url).hasSizeLessThanOrEqualTo(ProblemReport.MAX_URL_CHARS).hasSizeGreaterThan(ProblemReport.MAX_URL_CHARS - 800);
        assertThat(ProblemReport.clipped(url)).isTrue();
        String said = URLDecoder.decode(url.substring(url.indexOf("body=") + 5), StandardCharsets.UTF_8);
        assertThat(said).contains("- NMOX Studio: 3.24.14").contains("```\n[older lines left out to fit").contains("line 39 ")
                .doesNotContain("line 0 ").endsWith("\n```\n");
    }

    @Test
    @DisplayName("What a report was always sent back for is in it: what was expected, the installer, the language, the desktop")
    void nothingLeftToAsk() {
        assertThat(ReportProblemAction.environment("/Applications/NMOX Studio.app/Contents/Resources/nmoxstudio/platform",
                java.util.Locale.forLanguageTag("pt-BR"), null, null))
                .containsExactly("Installed as: macOS app (disk image or Homebrew)", "Language: pt-BR");
        assertThat(ReportProblemAction.environment("/opt/nmox-studio/platform", java.util.Locale.ENGLISH, "wayland", "GNOME"))
                .containsExactly("Installed as: .deb package", "Language: en", "Desktop: GNOME, wayland");
        assertThat(ProblemReport.howInstalled("C:\\Users\\ada\\AppData\\Local\\Programs\\NMOX Studio\\platform")).isEqualTo("Windows setup");
        assertThat(ProblemReport.howInstalled("/home/ada/nmoxstudio/platform"))
                .isEqualTo("portable zip, .tar.gz or built from source").doesNotContain("ada");
        assertThat(ProblemReport.howInstalled(null)).isEmpty();
        assertThat(ProblemReport.howInstalled("/opt/nmox-studio-3.24.13/platform")).as("the archive's own folder, unpacked in /opt")
                .isEqualTo("portable zip, .tar.gz or built from source");
        assertThat(ProblemReport.compose("v", "o", "j", java.util.List.of("Language: en"), "", "", ProblemReport.Before.NOTHING, null))
                .contains("**What you expected**").contains("- Java: j\n- Language: en\n");
    }

    @Test
    @DisplayName("A log full of one character does not hold the report up: every pattern reads it once")
    void aHostileLogIsReadInTime() {
        for (String piece : java.util.List.of("-", "a", "a.", "@a.", "://", "token ", "-token", "-----BEGIN PRIVATE KEY-----", "eyJaaaaaaaa.",
                "\tat a(", "\tat a:1", " ", "\"", "authorization: ", "a@", "cookie=[", "basic ", "mysql ", "mysql -", " -u a", "password", "password=\"", "password={", "\\\"", "auth=", "://a:", "a%40", "/v2/a", "?key=",
                "AAAA\n", "0x0", "<token>", "jdbc:oracle:a:b/", "secret-", "\tat org.nmox.A.b(A.java:1)\n")) {
            String log = piece.repeat(64 * 1024 / piece.length());
            org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(20),
                    () -> ProblemReport.tail(ProblemReport.redact(log, "/Users/x", "nobody"), 40), piece);
        }
    }
}
