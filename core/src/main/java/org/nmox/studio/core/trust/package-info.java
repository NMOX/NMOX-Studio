/**
 * Workspace Trust's rule and its store: which folders the person said yes
 * to, and whether a tool may be started in a folder.
 *
 * <p>{@link org.nmox.studio.core.trust.TrustRule} is the one class for
 * callers. The rest is how it finds out: where git says a repository is
 * ({@code GitWhere}), whose repository a folder uses ({@code KeptElsewhere}),
 * what a tool would take from the folders above ({@code FoldersAbove}),
 * which folders nobody is asked about ({@code OwnFolders}), and what is
 * stored ({@code TrustStore}).
 *
 * <p>Nobody is asked here. The question, its words and its dialogs are the
 * rack's ({@code WorkspaceTrust}), reached from a module that does not know
 * the rack through {@link org.nmox.studio.core.spi.TrustQuestion}.
 *
 * <p>This package uses {@code core.process}, to ask git, and
 * {@code core.process} needs the rule for every start. So that the two do
 * not name each other, {@code core.process} asks through
 * {@link org.nmox.studio.core.process.FolderTrust}, which
 * {@code TrustedFolders} answers.
 */
package org.nmox.studio.core.trust;
