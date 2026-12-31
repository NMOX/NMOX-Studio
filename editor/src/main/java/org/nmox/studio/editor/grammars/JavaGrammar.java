package org.nmox.studio.editor.grammars;

import org.netbeans.modules.textmate.lexer.api.GrammarRegistration;
import org.openide.filesystems.MIMEResolver;

/**
 * Registers the Java TextMate grammar (pinned from VS Code 1.151.1,
 * see NOTICE-grammars.md) and its file extensions. The platform's
 * textmate-lexer module does the tokenizing and theme mapping.
 */
@GrammarRegistration(grammar = "java.tmLanguage.json", mimeType = "text/x-java")
@MIMEResolver.ExtensionRegistration(displayName = "#LBL_JavaGrammar_LOADER", mimeType = "text/x-java", extension = {"java"}, position = 2170)
@org.openide.util.NbBundle.Messages("LBL_JavaGrammar_LOADER=Java")
public final class JavaGrammar {

    private JavaGrammar() {
    }
}
