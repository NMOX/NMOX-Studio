package org.nmox.studio.rack.devices;

import java.awt.Color;
import java.util.List;
import javax.swing.SwingUtilities;
import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.SignalType;
import org.nmox.studio.rack.engine.PortScanner;
import org.nmox.studio.rack.engine.PortScanner.PortInfo;
import org.nmox.studio.rack.ui.controls.Knob;
import org.nmox.studio.rack.ui.controls.LcdDisplay;
import org.nmox.studio.rack.ui.controls.Led;
import org.nmox.studio.rack.ui.controls.RackButton;
import org.nmox.studio.rack.ui.controls.RackStyle;

/**
 * SONAR Port Radar: who is listening on localhost, with one-click
 * resolution of the daily EADDRINUSE fight. The sweep maps each port
 * to its owning process - and to its docker container when that's the
 * real owner - and VIEW opens the field ({@link PortField}) with BROWSE and KILL per row.
 */
public class SonarDevice extends RackDevice {

    private static final String[] POLL_RATES = {"off", "10s", "30s", "60s"};
    private static final int[] POLL_MS = {0, 10_000, 30_000, 60_000};

    private static final String COUNT_TIP = "listening TCP ports on this machine";

    private final LcdDisplay countLcd;
    private final LcdDisplay fieldLcd;
    private final Led pingLed;
    private final Knob pollKnob;
    private final javax.swing.Timer poller;
    private final javax.swing.Timer pingFade = new javax.swing.Timer(400, e -> pingOff());

    public SonarDevice() {
        super("sonar", "SONAR", "PORT RADAR", new Color(80, 220, 190), 2);

        RackButton sweep = place(new RackButton("SWEEP", RackStyle.QUERY), RackStyle.TRANSPORT_X, 52);
        RackButton view = place(new RackButton("VIEW", RackStyle.QUERY), RackStyle.TRANSPORT_STOP_X, 52);
        pollKnob = place(new Knob("POLL", POLL_RATES, 2), 184, 40);
        pingLed = place(new Led("PING", new Color(80, 220, 190)), 256, 58);

        countLcd = place(new LcdDisplay(330, 1), 320, 34);
        countLcd.getAccessibleContext().setAccessibleName("open ports");
        fieldLcd = place(new LcdDisplay(330, 1), 320, 66);
        fieldLcd.getAccessibleContext().setAccessibleName("port field");
        countLcd.setText("SWEEP TO SCAN");
        fieldLcd.setText("—");
        countLcd.setToolTipText(PlainText.plain(COUNT_TIP));
        fieldLcd.setToolTipText("the low band of the field — dev servers live here");

        sweep.setToolTipText("Scan localhost for listening ports now");
        view.setToolTipText("The full field: every port, its owner, BROWSE and KILL per row");
        sweep.addActionListener(e -> sweep());
        view.addActionListener(e -> new PortField(SwingUtilities.getWindowAncestor(this), 0, this::landed).open());
        pollKnob.addChangeListener(this::restartPoller);

        param("poll", pollKnob);

        addInPort("run", "RUN", SignalType.TRIGGER);
        addOutPort("out", "OUT", SignalType.DATA);

        poller = new javax.swing.Timer(POLL_MS[2], e -> sweep());
        poller.setRepeats(true);
        pingFade.setRepeats(false);
    }

    private void pingOff() {
        pingLed.setOn(false);
    }

    // ---- sweeping ----

    private void sweep() {
        PortScanner.scan().thenAccept(this::landed);
    }

    /** Shows what a sweep came to, on any thread. One that could not look counts nothing and sends nothing on. */
    void landed(PortScanner.Sweep sweep) {
        List<PortInfo> ports = sweep.ports();
        onEdt(() -> {
            countLcd.setToolTipText(PlainText.plain(sweep.looked() ? COUNT_TIP : sweep.why()));
            if (!sweep.looked()) {
                countLcd.setText("COULD NOT LOOK");
                fieldLcd.setText("VIEW SAYS WHY");
                return;
            }
            pingLed.setOn(true);
            pingFade.restart();
            countLcd.setText(ports.stream().mapToInt(PortInfo::port).distinct().count() + " PORTS LISTENING");
            StringBuilder low = new StringBuilder();
            for (int port : ports.stream().mapToInt(PortInfo::port).distinct().toArray()) {
                if (port >= 3000 && port <= 9999 && low.length() < 30) {
                    if (low.length() > 0) {
                        low.append(" ");
                    }
                    low.append(port);
                }
            }
            fieldLcd.setText(low.length() == 0 ? "DEV BAND QUIET" : "DEV: " + low);
        });
        if (sweep.looked()) {
            emit("out", org.nmox.studio.rack.model.Signal.data(listeningPorts(ports)));
        }
    }

    /**
     * The sweep result as a machine-usable payload: the listening port
     * numbers, ascending and de-duplicated, comma-separated - so a wired
     * downstream device can act on the field instead of parsing prose.
     */
    static String listeningPorts(List<PortInfo> ports) {
        return ports.stream()
                .map(PortInfo::port)
                .distinct()
                .sorted()
                .map(String::valueOf)
                .collect(java.util.stream.Collectors.joining(","));
    }

    private void restartPoller() {
        int ms = POLL_MS[pollKnob.getSelectedIndex()];
        poller.stop();
        if (ms > 0) {
            poller.setDelay(ms);
            poller.setInitialDelay(ms);
            poller.start();
        }
    }

    @Override
    protected void onAttached() {
        sweep();
        restartPoller();
    }

    @Override
    public void dispose() {
        poller.stop();
        pingFade.stop();
        super.dispose();
    }

    @Override
    public void receive(org.nmox.studio.rack.model.Port in,
            org.nmox.studio.rack.model.Signal signal) {
        if ("run".equals(in.getId())) {
            sweep();
        }
    }
}
