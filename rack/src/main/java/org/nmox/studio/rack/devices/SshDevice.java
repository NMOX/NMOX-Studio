package org.nmox.studio.rack.devices;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import org.nmox.studio.rack.model.Port;
import org.nmox.studio.rack.model.Signal;
import org.nmox.studio.rack.model.SignalType;
import org.nmox.studio.rack.ui.controls.LcdDisplay;
import org.nmox.studio.rack.ui.controls.RackButton;
import org.nmox.studio.rack.ui.controls.RackStyle;

/**
 * HELM: the rack reaches your servers. Dial user@host and a command,
 * and it runs over ssh with the standard treatment - output on the
 * bus, OK/FAIL/DONE jacks, CI export. BatchMode only: key auth, no
 * password prompts, no hanging pipelines. Patch LAUNCHPAD's OK in and
 * a deploy can finish with a remote migration or service restart.
 */
public class SshDevice extends CommandDevice {

    /** A remote command's "http://localhost:8080" is the REMOTE host's — never this machine's server (v2.69.16). */
    @Override
    protected boolean announcesPrintedServers() {
        return false;
    }


    private final LcdDisplay hostLcd;
    private final LcdDisplay commandLcd;

    public SshDevice() {
        super("ssh", "HELM", "REMOTE RUNNER", new Color(95, 158, 199), 2);

        RackButton run = place(new RackButton("RUN", RackStyle.GO), RackStyle.TRANSPORT_X, 52);
        run.setCommandPreview(this::commandPreview);
        RackButton stop = place(new RackButton("STOP", RackStyle.STOP), RackStyle.TRANSPORT_STOP_X, 52);
        hostLcd = place(new LcdDisplay(180, 1), 180, 46);
        hostLcd.setText("");
        hostLcd.setEditable("user@host");
        commandLcd = place(new LcdDisplay(280, 1), 180, 94);
        commandLcd.setText("");
        commandLcd.setEditable("Remote command");

        run.addActionListener(e -> primaryAction());
        stop.addActionListener(e -> stopByUser());

        // a droplet's address can arrive by cable (infra designer, TAIL of
        // a provisioning log, anything that knows the host)
        addInPort("host", "HOST", SignalType.DATA);

        param("host", hostLcd);
        param("command", commandLcd);
    }

    /** Remote work needs a host, not a local manifest. */
    @Override
    protected boolean requiresProjectManifest() {
        return false;
    }

    /** What RUN says to a host that begins with a dash. */
    static final String HOST_IS_AN_OPTION =
            "A HOST CANNOT BEGIN WITH \u201c-\u201d: SSH WOULD READ IT AS AN OPTION \u2014 NOTHING IS STARTED";

    /** What RUN says while the host or the command is still empty. */
    static final String NOTHING_DIALLED = "DIAL A HOST (USER@HOST) AND A COMMAND FIRST";

    /**
     * The ssh command line, or null where there is none to run.
     *
     * <p>The host is whatever was typed, arrived on the HOST jack or came
     * with a saved rack, and ssh reads a word that begins with a dash as an
     * option. Measured with OpenSSH 10.5p1: a host of
     * {@code -oProxyCommand=…} ran the command it named on THIS machine,
     * unasked, in the home folder (3.15.0's review). So such a host is
     * refused in words ({@link #HOST_IS_AN_OPTION}), and {@code --} stands
     * before the host: measured, ssh then answers "hostname contains
     * invalid characters" and runs nothing.
     */
    @Override
    protected List<String> buildCommand() {
        String host = hostLcd.getText().trim();
        List<String> remote = CommandLineDevice.splitArgs(commandLcd.getText());
        if (host.isEmpty() || remote.isEmpty() || isAnOption(host)) {
            return null;
        }
        List<String> cmd = new ArrayList<>(List.of("ssh",
                "-o", "BatchMode=yes", "-o", "ConnectTimeout=10", "--", host));
        cmd.addAll(remote);
        return cmd;
    }

    static boolean isAnOption(String host) {
        return host.startsWith("-");
    }

    @Override
    protected String noCommandReason() {
        String host = hostLcd.getText().trim();
        if (isAnOption(host)) {
            return HOST_IS_AN_OPTION;
        }
        return NOTHING_DIALLED;
    }

    @Override
    public void receive(Port in, Signal signal) {
        if ("host".equals(in.getId())) {
            if (signal.payload() != null && !signal.payload().isBlank()) {
                onEdt(() -> hostLcd.setText(signal.payload().trim()));
            }
            return;
        }
        super.receive(in, signal);
    }
}
