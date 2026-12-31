package org.nmox.studio.editor.grammars;

import org.netbeans.modules.textmate.lexer.api.GrammarRegistration;
import org.openide.filesystems.MIMEResolver;

/**
 * Registers the Cpp TextMate grammar (pinned from VS Code 1.151.1,
 * see NOTICE-grammars.md) and its file extensions. The platform's
 * textmate-lexer module does the tokenizing and theme mapping.
 */
@GrammarRegistration(grammar = "cpp.tmLanguage.json", mimeType = "text/x-cpp")
@MIMEResolver.ExtensionRegistration(displayName = "#LBL_CppGrammar_LOADER", mimeType = "text/x-cpp", extension = {"cpp", "cc", "cxx", "hpp", "hh"}, position = 2040)
@org.openide.util.NbBundle.Messages("LBL_CppGrammar_LOADER=Cpp")
public final class CppGrammar {

    private CppGrammar() {
    }
}
