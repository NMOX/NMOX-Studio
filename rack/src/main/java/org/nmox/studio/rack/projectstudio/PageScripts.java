package org.nmox.studio.rack.projectstudio;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The scripts that a page loads, in its order. What stands in a comment is
 * not loaded: neither an old tag somebody kept there, nor one that only
 * Internet Explorer 8 would read.
 */
final class PageScripts {

    private static final Pattern COMMENT = Pattern.compile("(?s)<!--.*?(?:-->|\\z)");
    private static final Pattern TAG = Pattern.compile("(?i)<script\\b([^>]*)>");
    private static final Pattern SRC = Pattern.compile("(?i)(?<![\\w-])src\\s{0,20}=\\s{0,20}(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))");
    private static final Pattern LATER = Pattern.compile("(?i)(?<![\\w-])(?:defer|async|module)(?![\\w-])");

    /**
     * One of them.
     *
     * @param later whether it runs after the scripts that follow it
     * @param end where the text behind the whole element begins
     */
    record Tag(String src, boolean later, int start, int end) {

        /** The address without what a server is asked with it. */
        String path() {
            return src.replaceFirst("[?#].*", "");
        }

        /** The last part of the address. */
        String file() {
            return path().substring(path().lastIndexOf('/') + 1);
        }

        /** Whether the page asks for it beside itself, where a file can be looked for. */
        boolean beside() {
            return !path().startsWith("/") && !path().contains(":") && !path().contains("{");
        }
    }

    private PageScripts() {
    }

    static List<Tag> of(String html) {
        // blanked and not cut out, so that a place in it is a place in the page
        String live = COMMENT.matcher(html).replaceAll(comment -> " ".repeat(comment.group().length()));
        List<Tag> tags = new ArrayList<>();
        Matcher tag = TAG.matcher(live);
        while (tag.find()) {
            Matcher src = SRC.matcher(tag.group(1));
            if (!src.find()) {
                continue;
            }
            String address = src.group(1) != null ? src.group(1) : src.group(2) != null ? src.group(2) : src.group(3);
            boolean later = LATER.matcher(tag.group(1).substring(0, src.start()) + " " + tag.group(1).substring(src.end())).find();
            int close = live.toLowerCase(java.util.Locale.ROOT).indexOf("</script>", tag.end());
            tags.add(new Tag(address.strip(), later, tag.start(), close < 0 ? tag.end() : close + "</script>".length()));
        }
        return tags;
    }
}
