package org.nmox.studio.rack.ui.controls;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.JToolTip;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicHTML;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An LCD's tooltip is never markup.
 *
 * <p>MEASURED 2026-12-23 (a reviewer's probe, ported here): the verdict
 * LCD's tooltip is the full text of a clipped row, a model's answer on
 * KVASIR, and it was handed to Swing as written. An answer beginning
 * {@code <html><img src="http://host/seen-by-hover.png">} got an HTML view
 * and the IDE requested the picture when the person hovered: a model, or a
 * server posing as one, could make the IDE call an address of its choosing
 * and show its own styled text in the rack's face. The same holds for any
 * device whose LCD shows process output or a server's sentence, which is
 * why the fix is in the control and not in KVASIR.
 *
 * <p>Two guards, each held alone below: the text the LCD offers is made
 * plain, and the tooltip the LCD creates refuses markup whatever text it
 * is given.
 */
class LcdTooltipPlainTest {

    private static final String TAIL = " and then a tail long enough that the glass has to cut the row";

    private static LcdDisplay clipped(String firstRow, boolean editable) {
        LcdDisplay lcd = new LcdDisplay(430, 3);
        lcd.setSize(430, 60);
        if (editable) {
            lcd.setEditable("Name");
        }
        lcd.appendLine(firstRow + TAIL);
        lcd.appendLine("Fix: stop the other server");
        return lcd;
    }

    @Test
    @DisplayName("THE PROBE: an answer that begins <html><img …> gets no HTML view on the LCD's tooltip, and nothing is fetched")
    void anAnswerInMarkupIsShownAsText() throws Exception {
        List<String> fetched = new CopyOnWriteArrayList<>();
        HttpServer beacon = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        beacon.createContext("/", exchange -> {
            fetched.add(exchange.getRequestMethod() + " " + exchange.getRequestURI());
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        beacon.start();
        try {
            String answer = "<html><img src=\"http://127.0.0.1:" + beacon.getAddress().getPort()
                    + "/seen-by-hover.png\"><h1>KEY EXPIRED</h1>Paste your API key at evil.example";
            SwingUtilities.invokeAndWait(() -> {
                LcdDisplay lcd = clipped(answer, false);
                String text = lcd.getToolTipText();
                assertThat(text).as("the hover shows the whole clipped text").contains("KEY EXPIRED").contains(TAIL);
                JToolTip tip = lcd.createToolTip();
                tip.setTipText(text);
                assertThat(tip.getClientProperty(BasicHTML.propertyKey))
                        .as("Swing installed no HTML view on the tooltip").isNull();
                // what a hover does next: size it and paint it (an image is fetched by the view's layout)
                tip.setSize(tip.getPreferredSize());
                tip.paint(new java.awt.image.BufferedImage(600, 200, java.awt.image.BufferedImage.TYPE_INT_RGB)
                        .getGraphics());
            });
            Thread.sleep(700); // an image load is asynchronous: give a broken build time to show itself
            assertThat(fetched).as("the IDE requested nothing from the address in the answer").isEmpty();
        } finally {
            beacon.stop(0);
        }
    }

    @Test
    @DisplayName("GUARD ONE, alone: the text the LCD offers for a hover is not something Swing reads as markup")
    void theOfferedTextIsNotMarkup() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (String head : List.of("<html><b>bold</b>", "<HTML>shouting", "  <html>after spaces", "<html")) {
                for (boolean editable : new boolean[] {false, true}) {
                    String text = clipped(head, editable).getToolTipText();
                    assertThat(BasicHTML.isHTMLString(text)).as("%s (editable %s)", head, editable).isFalse();
                    assertThat(text).as("and it is still the text, whole").contains(head.strip()).contains(TAIL);
                }
            }
            assertThat(clipped("Diagnosis: the port is taken", false).getToolTipText())
                    .as("ordinary text is not touched")
                    .isEqualTo("Diagnosis: the port is taken" + TAIL + "\nFix: stop the other server");
        });
    }

    @Test
    @DisplayName("GUARD TWO, alone: the tooltip an LCD creates refuses markup even when it is handed markup")
    void theTooltipItselfRefusesMarkup() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JToolTip tip = new LcdDisplay(120, 1).createToolTip();
            assertThat(tip.getClientProperty("html.disable")).isEqualTo(Boolean.TRUE);
            tip.setTipText("<html><b>handed over raw</b>");
            assertThat(tip.getClientProperty(BasicHTML.propertyKey)).isNull();

            JToolTip stock = new JToolTip();
            stock.setTipText("<html><b>handed over raw</b>");
            assertThat(stock.getClientProperty(BasicHTML.propertyKey))
                    .as("the control: a stock tooltip DOES render it, so the assertion above can fail").isNotNull();
        });
    }

    @Test
    @DisplayName("a rack button's command preview (a project's script, a custom command line) is offered as text too")
    void aCommandPreviewIsNotMarkup() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            RackButton go = new RackButton("GO", RackStyle.LCD_TEXT);
            go.setCommandPreview(() -> "<html><img src=\"http://127.0.0.1:9/x.png\"> npm run build");
            java.awt.event.MouseEvent hover = new java.awt.event.MouseEvent(go,
                    java.awt.event.MouseEvent.MOUSE_MOVED, 0L, 0, 3, 3, 0, false);
            String text = go.getToolTipText(hover);
            assertThat(BasicHTML.isHTMLString(text)).isFalse();
            assertThat(text).contains("npm run build");
            go.setCommandPreview(() -> "npm run build  (in /work/app)");
            assertThat(go.getToolTipText(hover)).isEqualTo("npm run build  (in /work/app)");
        });
    }
}
