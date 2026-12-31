package org.nmox.studio.editor.grammars;

import org.netbeans.modules.textmate.lexer.api.GrammarRegistration;
import org.openide.filesystems.MIMEResolver;

/**
 * Registers the CSS TextMate grammar (pinned from VS Code 1.151.1,
 * see NOTICE-grammars.md) and its file extension. The platform's
 * textmate-lexer module does the tokenizing and theme mapping.
 */
@GrammarRegistration(grammar = "css.tmLanguage.json", mimeType = "text/css")
@MIMEResolver.ExtensionRegistration(displayName = "#LBL_CssGrammar_LOADER", mimeType = "text/css", extension = {"css"}, position = 2060)
@org.openide.util.NbBundle.Messages("LBL_CssGrammar_LOADER=CSS")
public final class CssGrammar {

    private CssGrammar() {
    }
}
