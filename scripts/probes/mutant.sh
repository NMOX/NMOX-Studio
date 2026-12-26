#!/usr/bin/env bash
# one mutant: replaces a literal that must occur once
set -euo pipefail
C=core/src/main/java/org/nmox/studio/core/process
rep() { A="$2" B="$3" perl -0777 -i -pe 'my $n = () = /\Q$ENV{A}\E/g; die "found $n times: $ENV{A}" unless $n == 1; s/\Q$ENV{A}\E/$ENV{B}/' "$1"; }
case "$1" in
  none) ;;
  bare-first)    rep $C/ToolLocator.java 'if (isProgram(bare, windows)) {' 'if (bare.isFile() && bare.canExecute()) {' ;;
  no-quoting)    rep $C/ProcessSupport.java 'BatchCommand.toStart(ToolLocator.resolveCommand(command))' 'ToolLocator.resolveCommand(command)' ;;
  program-raw)   rep $C/BatchCommand.java "hasSyntax(program) ? '\"' + program + '\"' : program" 'program' ;;
  percent-raw)   rep $C/BatchCommand.java 'append("%%cd:~,%")' 'append(c)' ;;
  quote-escaped) rep $C/BatchCommand.java '.append("\"\"");' '.append("\\\"");' ;;
  brackets-raw)  rep $C/BatchCommand.java '"&|<>()^%\""' '"&|<>^%\""' ;;
  tail-slash)    rep $C/BatchCommand.java 'return out.append("\\".repeat(backslashes))' 'return out' ;;
  prettier-bare) rep editor/src/main/java/org/nmox/studio/editor/format/PrettierFormatter.java 'ToolLocator.foundIn(new File(dir, "node_modules/.bin"), "prettier")' 'new File(dir, "node_modules/.bin/prettier").canExecute() ? new File(dir, "node_modules/.bin/prettier") : null' ;;
  sass-bare) rep editor/src/main/java/org/nmox/studio/editor/sass/SassCompiler.java 'ToolLocator.foundIn(new File(dir, "node_modules/.bin"), "sass")' 'new File(dir, "node_modules/.bin/sass").canExecute() ? new File(dir, "node_modules/.bin/sass") : null' ;;
  inbin-bare) rep editor/src/main/java/org/nmox/studio/editor/lsp/LanguageServers.java 'File found = ToolLocator.foundIn(bin, name);' 'File found = new File(bin, name); if (found.canExecute()) { return found; }' ;;
  folder-first)  rep $C/ProcessSupport.java '        BatchCommand.limitSearch(pb, folder);' '' ;;
  tail-old)      rep $C/BatchCommand.java 'if (backslashes == 0) {' 'out.append("\\".repeat(backslashes)); if (backslashes >= 0) {' ;;
  separators-raw) rep $C/BatchCommand.java ' || has(program, ENDS_A_NAME)' '' ;;
  dots-raw)      rep $C/BatchCommand.java 'while (end > 0 &&' 'while (end < 0 &&' ;;
  phpunit-bare)  rep editor/src/main/java/org/nmox/studio/editor/testing/RunFocusedTestAction.java 'ownOr(new File(root, "vendor/bin"), "phpunit")' 'new File(root, "vendor/bin/phpunit").getAbsolutePath()' ;;
  ask-git)       rep $C/BatchCommand.java '!nameOf(program).startsWith("git.") && ' '' ;;
  never-in)      rep $C/BatchCommand.java 'gate != null && gate.mayStart(folder)' 'false' ;;
  quotes-kept)   rep $C/BatchCommand.java 'program.replace("\"", "")' 'program' ;;
  no-gate-yes)   rep $C/BatchCommand.java 'gate != null && gate.mayStart(folder)' '(gate == null || gate.mayStart(folder))' ;;
  *) exit 9 ;;
esac
git diff --stat -- core editor
