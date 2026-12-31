package org.nmox.studio.editor.grammars;

import org.netbeans.modules.textmate.lexer.api.GrammarRegistration;
import org.openide.filesystems.MIMEResolver;

/**
 * Registers the Json TextMate grammar (pinned from VS Code 1.151.1,
 * see NOTICE-grammars.md) and its file extensions. The platform's
 * textmate-lexer module does the tokenizing and theme mapping.
 */
@GrammarRegistration(grammar = "json.tmLanguage.json", mimeType = "text/x-json")
@MIMEResolver.ExtensionRegistration(displayName = "#LBL_JsonGrammar_LOADER", mimeType = "text/x-json", extension = {"json"}, position = 2180)
@org.openide.util.NbBundle.Messages("LBL_JsonGrammar_LOADER=Json")
public final class JsonGrammar {

    private JsonGrammar() {
    }
}
