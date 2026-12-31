package org.nmox.studio.web3.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.web3.engine.AbiCodec;
import org.nmox.studio.web3.engine.ErcStandards;
import org.nmox.studio.web3.engine.InteractSession;
import org.nmox.studio.web3.engine.JsonRpcClient;
import org.nmox.studio.web3.engine.TokenAmounts;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.web3.ui.Web3StudioTopComponent.ACCENT;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.FAIL_RED;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.RP;

/**
 * The line over an attached token (ERC-20, ERC-721): what it says of itself,
 * and the two look-ups beside it. Every call is an {@code eth_call} off the
 * event thread. The token's decimals live here, because the amount a person
 * types is scaled by them: they are unknown again whenever the session or the
 * network changes, and an amount that needs them is refused until then.
 */
@Messages({
    "Web3StudioTopComponent_erc20Reading={0} \u2014 reading token metadata\u2026",
    "Web3StudioTopComponent_tokenLabel={0} token",
    "Web3StudioTopComponent_tokenSummaryA11y={0} token summary",
    "Web3StudioTopComponent_ownerOf=Owner of\u2026",
    "Web3StudioTopComponent_ownerOfTip=eth_call ownerOf(tokenId) \u2014 read-only; "
        + "shows tokenURI too when the ABI carries it",
    "Web3StudioTopComponent_ownerOfA11y=Look up a token's owner",
    "Web3StudioTopComponent_balanceOf=Balance of\u2026",
    "Web3StudioTopComponent_balanceOfTip=eth_call balanceOf(address) \u2014 read-only",
    "Web3StudioTopComponent_balanceOfA11y=Look up a token balance",
    "Web3StudioTopComponent_erc721NotConnected=\u2b21 ERC-721 token \u2014 connect to a network to "
        + "read its name and symbol",
    "Web3StudioTopComponent_nameSymbolAbsent=  \u00b7 name/symbol not in ABI",
    "Web3StudioTopComponent_tokenIdPrompt=Token id:",
    "Web3StudioTopComponent_ownerOfDialogTitle=Owner of \u2014 read-only eth_call",
    "Web3StudioTopComponent_notATokenId=Not a token id \u2014 expected a whole number",
    "Web3StudioTopComponent_ownerOfLine=Owner of #{0}: {1}",
    "Web3StudioTopComponent_tokenUriPart=  \u00b7 tokenURI: {0}",
    "Web3StudioTopComponent_ownerLookupFailed=Owner lookup failed: {0}",
    "Web3StudioTopComponent_erc20NotConnected=\u2b21 ERC-20 \u2014 connect to a network to read "
        + "the token's name, symbol and supply",
    "Web3StudioTopComponent_decimalsPart=  \u00b7 {0,choice,0#{0} decimals|1#{0} decimal|1<{0} decimals}",
    "Web3StudioTopComponent_supplyPart=  \u00b7 supply {0}",
    "Web3StudioTopComponent_supplyRawPart=  \u00b7 supply {0} (raw \u2014 decimals not in ABI)",
    "Web3StudioTopComponent_addressPrompt=Address:",
    "Web3StudioTopComponent_balanceDialogTitle=Token balance \u2014 read-only eth_call",
    "Web3StudioTopComponent_balanceLine=Balance of {0}: {1}",
    "Web3StudioTopComponent_balanceLineRaw=Balance of {0}: {1} (raw)",
    "Web3StudioTopComponent_balanceLookupFailed=Balance lookup failed: {0}"
})
final class TokenStrip {

    private final Web3StudioTopComponent window;

    TokenStrip(Web3StudioTopComponent window) {
        this.window = window;
    }

    /** The attached token's decimals(), read by the strip — null until
     *  known; consulted by the amount-field interpreter (v2.46.0). */
    Integer tokenDecimals;

    /**
     * A one-line token face for an attached artifact that implements a
     * token standard — or null for ordinary contracts. ERC-20 metadata
     * (name/symbol/decimals/totalSupply) is read via {@code eth_call}
     * off the EDT; the optional readers the ABI doesn't carry are shown
     * as honest absents, never invented. The async apply is guarded by
     * session identity (the v1.172.0 law: a result belongs to the
     * session that asked).
     */
    JComponent buildTokenStrip(InteractSession s) {
        ErcStandards.Standard standard = ErcStandards.detect(s.artifact().abi());
        if (standard == null) {
            return null;
        }
        JLabel strip = new JLabel("\u2b21 "
                + (standard == ErcStandards.Standard.ERC20
                        ? Bundle.Web3StudioTopComponent_erc20Reading(standard.label())
                        : Bundle.Web3StudioTopComponent_tokenLabel(standard.label())));
        strip.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        strip.setForeground(ACCENT);
        strip.getAccessibleContext().setAccessibleName(
                Bundle.Web3StudioTopComponent_tokenSummaryA11y(standard.label()));
        JPanel panel = new JPanel(new BorderLayout());
        panel.add(strip, BorderLayout.CENTER);
        if (standard == ErcStandards.Standard.ERC721) {
            JButton ownerButton = new JButton(Bundle.Web3StudioTopComponent_ownerOf());
            ownerButton.setToolTipText(Bundle.Web3StudioTopComponent_ownerOfTip());
            ownerButton.getAccessibleContext().setAccessibleName(
                    Bundle.Web3StudioTopComponent_ownerOfA11y());
            ownerButton.addActionListener(e -> lookupTokenOwner(s));
            JPanel east721 = new JPanel(new FlowLayout(FlowLayout.TRAILING, 4, 2));
            east721.add(ownerButton);
            panel.add(east721, BorderLayout.LINE_END);
            readNftMetadata(s, strip);
        }
        if (standard == ErcStandards.Standard.ERC20) {
            JButton balanceButton = new JButton(Bundle.Web3StudioTopComponent_balanceOf());
            balanceButton.setToolTipText(Bundle.Web3StudioTopComponent_balanceOfTip());
            balanceButton.getAccessibleContext().setAccessibleName(
                    Bundle.Web3StudioTopComponent_balanceOfA11y());
            balanceButton.addActionListener(e -> lookupTokenBalance(s));
            JPanel east = new JPanel(new FlowLayout(FlowLayout.TRAILING, 4, 2));
            east.add(balanceButton);
            panel.add(east, BorderLayout.LINE_END);
            readTokenMetadata(s, strip);
        }
        return panel;
    }

    private record TokenMetadata(String name, String symbol,
            Integer decimals, java.math.BigInteger totalSupply) {
    }

    private void readNftMetadata(InteractSession s, JLabel strip) {
        JsonRpcClient c = window.client;
        if (c == null || s.address() == null) {
            strip.setText(Bundle.Web3StudioTopComponent_erc721NotConnected());
            return;
        }
        RP.post(() -> {
            String name = callOptionalReader(c, s, "name");
            String symbol = callOptionalReader(c, s, "symbol");
            javax.swing.SwingUtilities.invokeLater(() -> {
                if (window.session != s) {
                    return;
                }
                StringBuilder b = new StringBuilder("\u2b21 ERC-721");
                if (name != null) {
                    b.append("  \u201c").append(name).append('\u201d');
                }
                if (symbol != null) {
                    b.append(" (").append(symbol).append(')');
                }
                if (name == null && symbol == null) {
                    b.append(Bundle.Web3StudioTopComponent_nameSymbolAbsent());
                }
                strip.setText(PlainText.plain(b.toString()));
                strip.setToolTipText(PlainText.plain(b.toString()));
            });
        });
    }

    private void lookupTokenOwner(InteractSession s) {
        NotifyDescriptor.InputLine ask = new NotifyDescriptor.InputLine(
                Bundle.Web3StudioTopComponent_tokenIdPrompt(), Bundle.Web3StudioTopComponent_ownerOfDialogTitle());
        java.io.File asked = window.boundDir();
        if (DialogDisplayer.getDefault().notify(ask) != NotifyDescriptor.OK_OPTION || window.leftSince(asked)) {
            return;
        }
        String tokenId = ask.getInputText().trim();
        if (!tokenId.matches("[0-9]+")) {
            window.status(Bundle.Web3StudioTopComponent_notATokenId(), FAIL_RED);
            return;
        }
        JsonRpcClient c = window.client;
        if (c == null) {
            window.status(Bundle.Web3StudioTopComponent_connectFirst(), FAIL_RED);
            return;
        }
        RP.post(() -> {
            try {
                org.nmox.studio.web3.model.AbiEntry ownerOf = s.artifact().abi().stream()
                        .filter(e2 -> "ownerOf".equals(e2.name())
                                && e2.inputs().size() == 1)
                        .findFirst().orElseThrow();
                String owner = AbiCodec.decodeReturn(ownerOf,
                        c.ethCall(s.address(),
                                AbiCodec.encodeCall(ownerOf, List.of(tokenId)))).get(0);
                String line = Bundle.Web3StudioTopComponent_ownerOfLine(tokenId, owner);
                org.nmox.studio.web3.model.AbiEntry tokenUri = s.artifact().abi().stream()
                        .filter(e2 -> "tokenURI".equals(e2.name())
                                && e2.inputs().size() == 1)
                        .findFirst().orElse(null);
                if (tokenUri != null) {
                    try {
                        line += Bundle.Web3StudioTopComponent_tokenUriPart(AbiCodec.decodeReturn(tokenUri,
                                c.ethCall(s.address(), AbiCodec.encodeCall(
                                        tokenUri, List.of(tokenId)))).get(0));
                    } catch (Exception absent) {
                        // a burned/absent token's URI reverts — the owner line stands
                    }
                }
                String shown = line;
                javax.swing.SwingUtilities.invokeLater(() -> window.status(shown, ACCENT));
            } catch (Exception failure) {
                javax.swing.SwingUtilities.invokeLater(() -> window.status(
                        Bundle.Web3StudioTopComponent_ownerLookupFailed(failure.getMessage()), FAIL_RED));
            }
        });
    }

    private void readTokenMetadata(InteractSession s, JLabel strip) {
        JsonRpcClient c = window.client;
        if (c == null || s.address() == null) {
            strip.setText(Bundle.Web3StudioTopComponent_erc20NotConnected());
            return;
        }
        RP.post(() -> {
            String name = callOptionalReader(c, s, "name");
            String symbol = callOptionalReader(c, s, "symbol");
            String decimalsText = callOptionalReader(c, s, "decimals");
            String supplyText = callOptionalReader(c, s, "totalSupply");
            Integer decimals = null;
            try {
                decimals = decimalsText == null ? null : Integer.valueOf(decimalsText);
            } catch (NumberFormatException ignore) {
            }
            java.math.BigInteger supply = null;
            try {
                supply = supplyText == null ? null : new java.math.BigInteger(supplyText);
            } catch (NumberFormatException ignore) {
            }
            TokenMetadata meta = new TokenMetadata(name, symbol, decimals, supply);
            javax.swing.SwingUtilities.invokeLater(() -> {
                if (window.session != s) {
                    return; // re-aim/re-attach while reading (v1.172.0)
                }
                tokenDecimals = meta.decimals();
                String line = tokenStripText(meta);
                strip.setText(PlainText.plain(line));
                // a narrow pane ellipsizes the label — the full line
                // survives as the tooltip (the v1.282.0 truncation law)
                strip.setToolTipText(PlainText.plain(line));
            });
        });
    }

    /** Pure line assembly so the honest-absent rules are testable. */
    static String tokenStripText(Object metadataObject) {
        TokenMetadata m = (TokenMetadata) metadataObject;
        StringBuilder b = new StringBuilder("\u2b21 ERC-20");
        if (m.name() != null || m.symbol() != null) {
            b.append("  \u201c").append(m.name() == null ? "?" : m.name())
                    .append("\u201d");
            if (m.symbol() != null) {
                b.append(" (").append(m.symbol()).append(')');
            }
        } else {
            b.append(Bundle.Web3StudioTopComponent_nameSymbolAbsent());
        }
        if (m.decimals() != null) {
            // the count rides as a NUMBER: a ChoiceFormat branch refuses a String
            b.append(Bundle.Web3StudioTopComponent_decimalsPart(m.decimals()));
        }
        if (m.totalSupply() != null) {
            if (m.decimals() != null) {
                b.append(Bundle.Web3StudioTopComponent_supplyPart(TokenAmounts.toHuman(
                        m.totalSupply(), m.decimals())));
                if (m.symbol() != null) {
                    b.append(' ').append(m.symbol());
                }
            } else {
                b.append(Bundle.Web3StudioTopComponent_supplyRawPart(String.valueOf(m.totalSupply())));
            }
        }
        return b.toString();
    }

    /** eth_calls a zero-arg optional reader; null when absent or failing. */
    private String callOptionalReader(JsonRpcClient c, InteractSession s, String name) {
        org.nmox.studio.web3.model.AbiEntry reader =
                ErcStandards.metadataReader(s.artifact().abi(), name);
        if (reader == null) {
            return null;
        }
        try {
            String hex = c.ethCall(s.address(), AbiCodec.encodeCall(reader, List.of()));
            List<String> out = AbiCodec.decodeReturn(reader, hex);
            return out.isEmpty() ? null : out.get(0);
        } catch (Exception unreadable) {
            return null;
        }
    }

    private void lookupTokenBalance(InteractSession s) {
        NotifyDescriptor.InputLine ask = new NotifyDescriptor.InputLine(
                Bundle.Web3StudioTopComponent_addressPrompt(), Bundle.Web3StudioTopComponent_balanceDialogTitle());
        java.io.File asked = window.boundDir();
        if (DialogDisplayer.getDefault().notify(ask) != NotifyDescriptor.OK_OPTION || window.leftSince(asked)) {
            return;
        }
        String address = ask.getInputText().trim();
        if (!address.matches("0x[0-9a-fA-F]{40}")) {
            window.status(Bundle.Web3StudioTopComponent_notAnAddress(), FAIL_RED);
            return;
        }
        JsonRpcClient c = window.client;
        if (c == null) {
            window.status(Bundle.Web3StudioTopComponent_connectFirst(), FAIL_RED);
            return;
        }
        RP.post(() -> {
            try {
                org.nmox.studio.web3.model.AbiEntry balanceOf =
                        s.artifact().abi().stream()
                                .filter(e2 -> "balanceOf".equals(e2.name())
                                        && e2.inputs().size() == 1)
                                .findFirst().orElseThrow();
                String hex = c.ethCall(s.address(),
                        AbiCodec.encodeCall(balanceOf, List.of(address)));
                String raw = AbiCodec.decodeReturn(balanceOf, hex).get(0);
                String decimalsText = callOptionalReader(c, s, "decimals");
                String line;
                if (decimalsText != null) {
                    line = Bundle.Web3StudioTopComponent_balanceLine(address, TokenAmounts.toHuman(
                            new java.math.BigInteger(raw),
                            Integer.parseInt(decimalsText)));
                } else {
                    line = Bundle.Web3StudioTopComponent_balanceLineRaw(address, raw);
                }
                javax.swing.SwingUtilities.invokeLater(() -> window.status(line, ACCENT));
            } catch (Exception failure) {
                javax.swing.SwingUtilities.invokeLater(() ->
                        window.status(Bundle.Web3StudioTopComponent_balanceLookupFailed(failure.getMessage()),
                                FAIL_RED));
            }
        });
    }
}
