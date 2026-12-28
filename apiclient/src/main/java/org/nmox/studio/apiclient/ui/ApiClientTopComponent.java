package org.nmox.studio.apiclient.ui;

import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.core.util.PlainTables;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.io.File;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToolBar;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import org.nmox.studio.apiclient.api.ApiClient;
import org.nmox.studio.apiclient.api.KeptValues;
import org.nmox.studio.apiclient.api.ApiResponse;
import org.nmox.studio.apiclient.api.TestRunner;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.util.NbBundle.Messages;
import org.openide.util.RequestProcessor;
import org.openide.windows.TopComponent;

/**
 * API Studio: a Postman-style tab for building, saving, sending, and
 * testing HTTP requests. Collections on the left, a request builder in
 * the center (method, URL, params/headers/body/auth/tests), the
 * response below, and an environment selector whose {@code {{vars}}}
 * let one request travel from localhost to prod. The workspace persists
 * as {@code .nmoxapi.json} beside the aimed project, exactly like the
 * rack patch and the infra design — and it follows the rack's aim
 * mid-session: re-aiming saves pending edits to the old project, then
 * rebinds workspace, file pulse, and offers to the new one.
 */
@TopComponent.Description(preferredID = "ApiClientTopComponent",
        persistenceType = TopComponent.PERSISTENCE_ALWAYS)
        // v2.118.0, David's call after the coherence pass measured the
        // first launch: API Studio opened on a seeded sample request nobody asked for.
        // The window is one ⌥⌘ chord, one Welcome link and one Window-menu
        // row away — discovery keeps three surfaces, and the tab strip stops
        // being one of them. Only a userdir with no saved layout is affected;
        // an existing install keeps the layout it has (ledger 96a).
@TopComponent.Registration(mode = "editor", openAtStartup = false, position = 350)
@ActionID(category = "Window", id = "org.nmox.studio.apiclient.ui.ApiClientTopComponent")
@org.openide.awt.ActionReferences({
    @ActionReference(path = "Menu/Window", position = 265),
    // Cmd+Alt (DA-) — the studio row lives in the one digit family no
    // shipped module claims. The old chord opened a platform window
    // instead of this one: ⇧⌘8 was the platform's Palette. Keymaps-profile
    // registrations beat Shortcuts-folder ones, so a layer-only audit
    // misses these; WindowShortcutsTest pins the reserved list.
    @ActionReference(path = "Shortcuts", name = "DA-8")
})
@TopComponent.OpenActionRegistration(displayName = "#CTL_ApiClientAction",
        preferredID = "ApiClientTopComponent")
@Messages({
    "CTL_ApiClientAction=API Studio",
    "CTL_ApiClientTopComponent=API Studio",
    "HINT_ApiClientTopComponent=Postman-style API management and testing",
    // chrome (shift-2970): every user-visible English string of this window
    "ApiClientTopComponent_send=Send",
    "ApiClientTopComponent_runCollection=Run Collection",
    "ApiClientTopComponent_runTab=Run",
    "# {0} - which request, counted from 1",
    "# {1} - how many the collection has",
    "# {2} - the request's name",
    "ApiClientTopComponent_runAt=Sending {0,number,0} of {1,number,0}: {2}",
    "# {0} - the collection's name",
    "ApiClientTopComponent_runEmpty=The collection \"{0}\" has no requests to run.",
    "ApiClientTopComponent_runBusy=A request is still being sent. Wait for it, or press Cancel, and run the collection then.",
    "# {0} - the collection's name",
    "# {1} - how many passed",
    "# {2} - how many the collection has",
    "ApiClientTopComponent_runDone={0}: {1,number,0} of {2,number,0} passed",
    "# {0} - the collection's name",
    "# {1} - how many were sent",
    "# {2} - how many the collection has",
    "# {3} - how many passed",
    "ApiClientTopComponent_runStopped={0}: stopped after {1,number,0} of {2,number,0}, {3,number,0} passed",
    "ApiClientTopComponent_runSelectFirst=Select a collection first, or one of its requests.",
    "# {0} - the request's name",
    "ApiClientTopComponent_runRequestGone=The request \"{0}\" is no longer in the workspace.",
    "# {0} - the request's name",
    "# {1} - its place in the run",
    "# {2} - how many the collection has",
    "ApiClientTopComponent_runAsks=The run is at \"{0}\", request {1,number,0} of {2,number,0}.",
    "# {0} - the request's name",
    "ApiClientTopComponent_sendLeft=The answer to \"{0}\" came after you left its project, and is not shown.",
    "# {0} - the collection's name",
    "ApiClientTopComponent_runDropped=The run of \"{0}\" was stopped, because the workspace was loaded again.",
    "ApiClientTopComponent_cancel=Cancel",
    "ApiClientTopComponent_explain=Explain…",
    "ApiClientTopComponent_treeA11y=Collections and requests",
    "ApiClientTopComponent_paramsA11y=Query parameters",
    "ApiClientTopComponent_environmentA11y=Environment",
    "ApiClientTopComponent_methodA11y=HTTP method",
    "ApiClientTopComponent_urlA11y=Request URL",
    "ApiClientTopComponent_nameA11y=Request name",
    "ApiClientTopComponent_bodyA11y=Request body",
    "ApiClientTopComponent_authTypeA11y=Auth type",
    "ApiClientTopComponent_responseBodyA11y=Response body",
    "ApiClientTopComponent_findA11y=Find in response",
    "ApiClientTopComponent_responseHeadersA11y=Response headers",
    "ApiClientTopComponent_messageA11y=Message",
    // numeric arguments are formatted {n,number,0}: MessageFormat would otherwise
    // group digits (1,234 ms) where the old concatenation printed 1234
    "ApiClientTopComponent_sendTooltip=Send the request  ({0}Enter)",
    "ApiClientTopComponent_environmentLabel= Environment: ",
    "ApiClientTopComponent_variables=Variables…",
    "ApiClientTopComponent_environments=Environments…",
    "ApiClientTopComponent_environmentsTooltip=Add, rename or delete an environment",
    "ApiClientTopComponent_newEnvironmentItem=New Environment…",
    "ApiClientTopComponent_renameEnvironmentItem=Rename Environment…",
    "ApiClientTopComponent_deleteEnvironmentItem=Delete Environment…",
    "ApiClientTopComponent_copyCurl=Copy curl",
    "ApiClientTopComponent_copyCurlTooltip=Copy this request as the exact curl command Send would run",
    "ApiClientTopComponent_copyFetch=Copy fetch",
    "ApiClientTopComponent_copyFetchTooltip=Copy this request as the fetch() call your code would make",
    "ApiClientTopComponent_copyTypes=Copy TS types",
    "ApiClientTopComponent_copyTypesTooltip=Copy TypeScript interfaces for the JSON response on screen",
    "ApiClientTopComponent_typesNeedResponse=Send a request first — types come from the response on screen.",
    "ApiClientTopComponent_typesNotJson=The response is not a JSON object — nothing to type.",
    "ApiClientTopComponent_typesCopied=TypeScript interfaces copied.",
    "ApiClientTopComponent_selectRequestFirst=Select a request first.",
    "ApiClientTopComponent_curlCopied=curl command copied.",
    "# {0} - the names of form rows",
    "ApiClientTopComponent_curlLeftOut=Not in it, because curl cannot write them: {0}.",
    "ApiClientTopComponent_curlCopiedWithSecret=curl command copied — includes the auth secret.",
    "ApiClientTopComponent_fetchCopied=fetch() snippet copied.",
    "ApiClientTopComponent_fetchCopiedWithSecret=fetch() snippet copied — includes the auth secret.",
    "ApiClientTopComponent_nothingToExplain=Nothing to explain yet — send a request first.",
    "ApiClientTopComponent_noRoute=no route",
    "ApiClientTopComponent_kvasirDidNotRun=KVASIR did not run — needs an API key and your consent.",
    "ApiClientTopComponent_importCurlItem=curl command…",
    "ApiClientTopComponent_importHttpItem=.http / .rest file…",
    "ApiClientTopComponent_importOpenApiItem=OpenAPI 3 (JSON/YAML)…",
    "ApiClientTopComponent_importPostmanItem=Postman Collection…",
    "ApiClientTopComponent_importPostmanEnvItem=Postman Environment…",
    "ApiClientTopComponent_importInsomniaItem=Insomnia Export…",
    "ApiClientTopComponent_importHarItem=HAR capture…",
    "ApiClientTopComponent_exportHttpItem=Export collection to .http…",
    // the menu item is PlainText.plain-guarded at the call site, so the
    // library file's name may lead the value without the <html> sniff
    "ApiClientTopComponent_libraryItem={0} · library",
    "ApiClientTopComponent_importHttpTitle=Import .http file",
    "ApiClientTopComponent_httpFilesFilter=.http / .rest request files",
    "ApiClientTopComponent_importOpenApiTitle=Import OpenAPI 3 (JSON or YAML)",
    "ApiClientTopComponent_openApiFilesFilter=OpenAPI documents",
    "ApiClientTopComponent_importPostmanTitle=Import Postman Collection (v2.1)",
    "ApiClientTopComponent_postmanFilesFilter=Postman collections",
    "ApiClientTopComponent_importPostmanEnvTitle=Import Postman Environment",
    "ApiClientTopComponent_postmanEnvFilesFilter=Postman environments",
    "ApiClientTopComponent_importInsomniaTitle=Import Insomnia Export (v4 JSON)",
    "ApiClientTopComponent_insomniaFilesFilter=Insomnia exports",
    "ApiClientTopComponent_importHarTitle=Import HAR capture",
    "ApiClientTopComponent_harFilesFilter=HAR captures",
    "ApiClientTopComponent_exportHttpTitle=Export \"{0}\" as .http",
    "ApiClientTopComponent_httpExportFilesFilter=.http request files",
    "ApiClientTopComponent_importedNamed=Imported \"{0}\": {1,choice,0#{1,number,0} requests|1#{1,number,0} request|1<{1,number,0} requests}",
    "ApiClientTopComponent_importedCount=Imported {0,choice,0#{0,number,0} requests|1#{0,number,0} request|1<{0,number,0} requests}",
    "ApiClientTopComponent_importedFromCapture=Imported {0,choice,0#{0,number,0} requests|1#{0,number,0} request|1<{0,number,0} requests} from the capture",
    "ApiClientTopComponent_variablesInto=, {0,choice,0#{0,number,0} variables|1#{0,number,0} variable|1<{0,number,0} variables} into {1}",
    "ApiClientTopComponent_createdEnvironment=Created environment \"{0}\": {1,choice,0#{1,number,0} variables|1#{1,number,0} variable|1<{1,number,0} variables}",
    "ApiClientTopComponent_updatedEnvironment=Updated environment \"{0}\": {1,choice,0#{1,number,0} variables|1#{1,number,0} variable|1<{1,number,0} variables} added (existing values kept)",
    "ApiClientTopComponent_nothingToExport=Nothing to export — select a collection with requests.",
    "ApiClientTopComponent_exported=Exported {0,choice,0#{0,number,0} requests|1#{0,number,0} request|1<{0,number,0} requests} to {1} — auth stays in your keychain, the file says what to re-add.",
    "ApiClientTopComponent_pasteCurl=Paste a curl command:",
    "ApiClientTopComponent_importCurlTitle=Import curl",
    "ApiClientTopComponent_importedRequest=Imported \"{0}\".",
    "ApiClientTopComponent_duplicate=Duplicate",
    "ApiClientTopComponent_rename=Rename…",
    "ApiClientTopComponent_delete=Delete",
    "ApiClientTopComponent_addCollection=+ Collection",
    "ApiClientTopComponent_addRequest=+ Request",
    "ApiClientTopComponent_importButton=Import…",
    "ApiClientTopComponent_importButtonTooltip=Import curl / .http / OpenAPI / Postman / HAR, or export a collection to .http",
    "ApiClientTopComponent_collections=Collections",
    "ApiClientTopComponent_history=History",
    "ApiClientTopComponent_session=Session",
    "ApiClientTopComponent_keep=Keep",
    "ApiClientTopComponent_keepTip=Keep a value from the answer, such as a login token, for later requests to use as {{name}}",
    "# {0} - how many",
    "ApiClientTopComponent_cookiesSent=Cookies sent: {0,number,0}.",
    "ApiClientTopComponent_historyFailed=failed",
    "ApiClientTopComponent_historyMillis=({0,number,0} ms)",
    "ApiClientTopComponent_historyTooltip=Double-click restores a send as a new request (auth token not carried — re-enter it)",
    "ApiClientTopComponent_restoreAsRequest=Restore as request",
    "ApiClientTopComponent_clearHistory=Clear history",
    "ApiClientTopComponent_restored=Restored from history.",
    "ApiClientTopComponent_restoredReenterAuth=Restored from history — re-enter the auth token (secrets never ride history).",
    "ApiClientTopComponent_clearHistoryConfirm=Clear all {0,number,0} history entries?",
    "ApiClientTopComponent_nameLabel=Name: ",
    "ApiClientTopComponent_params=Params",
    "ApiClientTopComponent_headers=Headers",
    "ApiClientTopComponent_body=Body",
    "ApiClientTopComponent_auth=Auth",
    "ApiClientTopComponent_tests=Tests",
    "ApiClientTopComponent_standards=Standards",
    "ApiClientTopComponent_typeLabel=Type: ",
    "ApiClientTopComponent_tokenLabel=Token (Bearer), or user:password (Basic) — {{vars}} allowed:",
    // the first-run workspace a project gets when it has no
    // .nmoxapi.json yet; base_url stays an identifier and is not here
    "ApiClientTopComponent_starterCollection=My API",
    "ApiClientTopComponent_starterRequest=Health check",
    "ApiClientTopComponent_starterEnvironment=Local",
    "ApiClientTopComponent_signIn=Use an OAuth 2 Sign-In",
    "ApiClientTopComponent_signInTip=Send the token this collection's sign-in keeps. Without one, adds the request that signs in",
    "ApiClientTopComponent_signInItself=This request is the sign-in itself. Select one that needs its token",
    "ApiClientTopComponent_signInHasAuth=Empty the field on this tab and set Type to NONE first: this request has a credential already",
    "# {0} - a request''s name",
    "ApiClientTopComponent_signInAdded=Fill in these fields and the address beside Send. \"{0}\" will send the token",
    "# {0} - a request''s name",
    "# {1} - the name of the request that signs in",
    "ApiClientTopComponent_signInUsed=\"{0}\" now sends the token that \"{1}\" gets",
    "ApiClientTopComponent_keychainNote=<html><small>Stored in the OS keychain, never in .nmoxapi.json. {{vars}} still resolve at send time.</small></html>",
    "ApiClientTopComponent_explainTooltip=Ask KVASIR what this response means (sends a redacted summary — you confirm first)",
    "ApiClientTopComponent_findLabel=Find:",
    "ApiClientTopComponent_saveBody=Save…",
    "ApiClientTopComponent_saveBodyTooltip=Save the RAW response body to a file (not the pretty-printed view)",
    // numeric-only arguments on a PlainText.plain-guarded label: no <html> can lead
    "ApiClientTopComponent_matchCount={0,choice,0#{0,number,0} matches|1#{0,number,0} match|1<{0,number,0} matches}",
    "ApiClientTopComponent_matchesCapped={0,number,0}+ matches",
    "ApiClientTopComponent_noResponseToSave=No response to save — send a request first.",
    "ApiClientTopComponent_saveBodyTitle=Save response body (raw)",
    "ApiClientTopComponent_savedTruncated=Saved (response was truncated at the capture cap).",
    "ApiClientTopComponent_savedFile=Saved {0}.",
    "ApiClientTopComponent_couldNotSave=Could not save: {0}",
    "ApiClientTopComponent_cancelled=Cancelled",
    "ApiClientTopComponent_sending=Sending…",
    "ApiClientTopComponent_unexpectedError=unexpected error",
    "ApiClientTopComponent_sendFailed=Send failed — {0}",
    "ApiClientTopComponent_cancelledAfter=Cancelled  ·  {0,number,0}ms",
    "ApiClientTopComponent_noRouteVerdict=No route — {0}  ·  {1,number,0}ms",
    "ApiClientTopComponent_bodyBrokeVerdict=HTTP {0,number,0} arrived, then {1}  ·  {2,number,0}ms",
    // the verdict strip is PlainText.plain-guarded; {0} is the numeric HTTP status
    "ApiClientTopComponent_verdict={0,number,0}  ·  {1,number,0}ms  ·  {2}",
    "ApiClientTopComponent_truncatedAt=  ·  body truncated at {0}",
    "ApiClientTopComponent_noTests=  No tests on this request.",
    "ApiClientTopComponent_gradeLine=  Security headers grade: {0}",
    "ApiClientTopComponent_nothingToGrade=  No response — nothing to grade.",
    "ApiClientTopComponent_workspaceRoot=Workspace",
    "ApiClientTopComponent_selectRequestToDuplicate=Select a request to duplicate.",
    "ApiClientTopComponent_duplicatedAs=Duplicated as \"{0}\".",
    "ApiClientTopComponent_nameInput=Name:",
    "ApiClientTopComponent_renameTitle=Rename",
    "ApiClientTopComponent_deleteCollectionConfirm=Delete collection \"{0}\" and its {1,choice,0#{1,number,0} requests|1#{1,number,0} request|1<{1,number,0} requests}?",
    "ApiClientTopComponent_deleteCollectionTitle=Delete collection",
    "ApiClientTopComponent_environmentNameInput=Environment name:",
    "ApiClientTopComponent_newEnvironmentTitle=New environment",
    "ApiClientTopComponent_renameEnvironmentTitle=Rename environment",
    "ApiClientTopComponent_deleteEnvironmentTitle=Delete environment",
    "ApiClientTopComponent_deleteEnvironmentConfirm=Delete environment \"{0}\" and its {1,choice,0#{1,number,0} variables|1#{1,number,0} variable|1<{1,number,0} variables}?",
    "ApiClientTopComponent_environmentNameBlank=An environment needs a name — nothing was changed.",
    "ApiClientTopComponent_environmentNameTaken=An environment named \"{0}\" already exists — nothing was changed.",
    "ApiClientTopComponent_environmentAdded=Created environment \"{0}\", now selected.",
    "ApiClientTopComponent_environmentDeleted=Deleted environment \"{0}\".",
    "ApiClientTopComponent_variablesTitle=Variables for \"{0}\"",
    // {0} is the variables as typed in a request: '{{'api_key'}}', '{{'token'}}'
    "ApiClientTopComponent_secretMissing=Not sent — no value on this machine for {0}. A secret variable’s value is kept in each person’s own keychain, never in the shared file: set yours in Variables…",
    "ApiClientTopComponent_secretsLeftAsWritten=Secret variables are copied as written, not filled in: {0}.",
    // {0} is where the request goes, scheme, host and port: https://api.example.com:443
    "ApiClientTopComponent_secretHostTitle=Send a secret to {0}?",
    "ApiClientTopComponent_secretHostAsk=This request would send a secret to {0} in a way that has not been agreed to on this machine:",
    // {0} is the variable as typed in a request: '{{'api_key'}}'; the last argument is one or more of the three secretPlace phrases, joined with "; "
    "ApiClientTopComponent_secretHostLineFirst={0} has not been sent anywhere yet. Where this request puts it: {1}.",
    // {1} is a list of places like https://api.example.com:443
    "ApiClientTopComponent_secretHostLineBefore={0} has only been sent to {1}. Where this request puts it: {2}.",
    // {1} is where it has gone at this host before, {2} where this request newly puts it
    "ApiClientTopComponent_secretHostLinePlace={0} has been sent to this host, but only here: {1}. Where this request puts it now: {2}.",
    "ApiClientTopComponent_secretPlaceCredential=a header or the Auth tab (as a credential)",
    "ApiClientTopComponent_secretPlaceUrl=the URL, in its path or query (servers and proxies usually log those)",
    "ApiClientTopComponent_secretPlaceBody=the body of the request, where the server may store or show it",
    "ApiClientTopComponent_secretHostTokenFirst=This request’s saved token or password has not been sent anywhere yet.",
    // {0} is a place like https://api.example.com:443
    "ApiClientTopComponent_secretHostTokenHome=This request’s saved token or password has not been sent anywhere yet. When it was typed, this request went to {0}.",
    // {0} is a list of places like https://api.example.com:443
    "ApiClientTopComponent_secretHostTokenBefore=This request’s saved token or password has only been sent to {0}.",
    // {0} is where the request goes: https://api.example.com:443
    "ApiClientTopComponent_secretHostTokenOlder=An earlier version of NMOX Studio saved a token or password under this request’s internal id, and it would be sent to {0}. That id comes from the project’s file, so the token may have been saved in this project or in another one whose file was copied here. If you did not save a token for this request in this project, choose Don’t Send.",
    // stands where a variable's name would in secretHostRefused
    "ApiClientTopComponent_secretHostTokenName=this request’s saved token or password",
    "ApiClientTopComponent_secretHostCleartext={0} is plain http, so what is sent there travels unencrypted.",
    "ApiClientTopComponent_secretHostElsewhere=The requests in this folder’s file are not the ones this machine knew here, and a secret above has been sent elsewhere before. If another project has taken this folder over, choose Don’t Send.",
    "ApiClientTopComponent_secretHostWhy=A request can arrive in an import or in a teammate’s commit, and it sends a secret wherever, and however, it says. Send only if {0} is where this secret belongs. Don’t Send changes nothing and is not remembered.",
    "ApiClientTopComponent_secretHostYesSecret=A yes is remembered for each secret named above, for this host (this scheme, name and port, whatever the path) and for the places named.",
    "ApiClientTopComponent_secretHostYesWorkspace=A yes is remembered for this token at this host, and for this folder: a saved token that is typed for a request to this host goes there without another question.",
    // follows secretHostYesWorkspace
    "ApiClientTopComponent_secretHostYesWorkspaceOlder=It also covers the tokens an earlier version saved for this folder’s requests, the first time each is sent.",
    // {0} is a list of places like https://api.example.com:443, {1} is where this request goes
    "ApiClientTopComponent_secretHostYesPairs=The saved tokens of this folder that were typed for {0}, or have been sent there, may then also go to {1} without another question.",
    "ApiClientTopComponent_secretHostSend=Send",
    // {0} is a list of places, {1} how many are not in it
    "ApiClientTopComponent_secretHostMore={0} and {1,number,0} more",
    "ApiClientTopComponent_secretHostDont=Don’t Send",
    "ApiClientTopComponent_secretHostRefused=Not sent — you chose not to send {0} to {1}.",
    // {0} is where the request goes: https://api.example.com:443
    "ApiClientTopComponent_secretHostNobody=Not sent — this request would send a secret to {0} in a way not yet agreed to on this machine, and there is nobody to ask. Send it once from the API Studio window.",
    "ApiClientTopComponent_secretHostUnknown=Not sent — this request would send a secret, and its URL names no host once the variables are filled in.",
    // {0} is the variables as typed in a request: '{{'tenant'}}'
    "ApiClientTopComponent_secretInHost=Not sent — the address of this URL (its scheme, host or port) uses a secret variable: {0}. Where a request goes is shown on screen and remembered on this machine, so it cannot be secret. Make it a plain variable.",
    "ApiClientTopComponent_secretInHeaderName=Not sent — a header’s name uses a secret variable: {0}. A header’s name is not a place for a secret: servers log it and show it. Put the secret in the header’s value.",
    // {0} is ONE variable as typed in a request: '{{'api_key'}}'. Never suggest making it plain: the secret is where it should be, only its value needs encoding
    "ApiClientTopComponent_secretValueNotUrl=Not sent — the value of {0} has a character in it that a URL cannot carry (a space, for example). In the URL box a variable is used exactly as stored: percent-encode the value in Variables…, or move it to a row on the Params tab, which encodes it for you.",
    "ApiClientTopComponent_secretValueMovesHost=Not sent — with the value of {0} filled in, this URL no longer goes to the host you were asked about. The value holds a character that means something in a URL (such as @, /, ? or #): percent-encode it in Variables…",
    // {0} is what the URL starts with: ws:// or ftp://
    "ApiClientTopComponent_schemeRefused=Not sent — API Studio sends http and https requests, and this URL starts with {0}. If the scheme was left out, start the URL with http:// or https://.",
    "ApiClientTopComponent_olderTokenNote=<html><small>A token saved by an earlier version of NMOX Studio will be used. You are asked before such a token first goes to a host.</small></html>",
    // {0} is the variables as typed in a request: '{{'api_key'}}'
    "ApiClientTopComponent_secretLineBreak=Not sent — the value of {0} has a line break in it, and a request header cannot carry one. Set it again in Variables…, without the line break.",
    "ApiClientTopComponent_tokenLineBreak=Not sent — this request’s saved token or password has a line break in it, and a request header cannot carry one. Type it again on the Auth tab, without the line break.",
    "ApiClientTopComponent_tokenNotGivenNote=<html><small>This request has a saved token or password, and the keychain did not give it. Unlock the keychain, or allow the access, and press Send; or type it again.</small></html>",
    "ApiClientTopComponent_tokenNotGiven=Not sent — this request has a saved token or password, and this machine’s keychain did not give it. Unlock the keychain, or allow the access, and press Send again; or type it again on the Auth tab.",
    // {0} is the workspace file's name
    "ApiClientTopComponent_fileTokenTitle=A token arrived in {0}",
    // {0} is a list of request names
    "ApiClientTopComponent_fileTokenNotUsed=The file carried a token for {0}. It was NOT used: a token is already saved for that request on this machine, and that one stays.",
    "ApiClientTopComponent_fileTokenAdopted=The file carried a token for {0}. It was moved to this machine’s keychain. It came from the file, not from you: check the Auth tab before you send.",
    "ApiClientTopComponent_fileTokenLeaving=The token is taken out of {0} by this window’s next save; if the file was ever committed with it, it stays in the file’s history.",
    // {0} is the HTTP status, {1} the URL the server pointed to
    "ApiClientTopComponent_redirectCredential={0} — not followed. The server pointed to another site, {1}, and this request carries a secret, a saved token or a credential in its URL. If that is where it belongs, send it there.",
    // {2} is the header's name as this request sets it
    "ApiClientTopComponent_redirectHeader={0} — not followed. This request sets the header {2}, and the server pointed to another site, {1}. If that is where it belongs, send it there.",
    "ApiClientTopComponent_redirectBody={0} — not followed. The server pointed to another site, {1}, and asked for this request’s body to be sent there. If that is where it belongs, send it there.",
    "ApiClientTopComponent_redirectCleartext={0} — not followed. The server pointed from https to plain http: {1}.",
    // {2} is the limit, a number
    "ApiClientTopComponent_redirectTooMany={0} — not followed. Redirects followed already: {2,number,0}, which is the limit. The server pointed on to {1}.",
    "ApiClientTopComponent_redirectScheme={0} — not followed. The server pointed to {1}, which is not an http or https address.",
    "ApiClientTopComponent_redirectUnreadable={0} — not followed. The server pointed to {1}, which cannot be read as an address.",
    // {0} is how many redirects were followed before the response shown
    "ApiClientTopComponent_redirectsFollowed=Redirects followed: {0,number,0}.",
    "ApiClientTopComponent_explainSecretTitle=Explain a response to a request that used a secret",
    // {0} is the sentence that lists what is sent
    "ApiClientTopComponent_explainSecretLead=Explain sends {0}.",
    "ApiClientTopComponent_explainNoIncludeShort=The response cannot be included: this request sent a secret shorter than {0,number,0} characters, which cannot be told from ordinary text.",
    "ApiClientTopComponent_explainNoIncludeNotText=The response cannot be included: it is not text, so a secret could not be searched for in it.",
    "ApiClientTopComponent_explainWithout=Explain Without the Response",
    "ApiClientTopComponent_explainInclude=Include the Response…",
    "ApiClientTopComponent_explainPreviewTitle=What Explain would send",
    "ApiClientTopComponent_explainPreviewLead=This is exactly what would be sent. Taken out of it: this request’s secrets as written, in any letter case, and their percent-encoded, escaped, hex and base64 forms. A server can still send a secret back changed in a way that cannot be recognised (cut short, masked, reversed, encoded twice). Read it before sending.",
    "ApiClientTopComponent_explainPreviewSend=Send This",
    "ApiClientTopComponent_explainPreviewA11y=The text Explain would send",
    // {0} is a list of variable names
    "ApiClientTopComponent_secretsNotKept=The values set in this edit were not kept: {0}. Set them again.",
    "ApiClientTopComponent_secretHistoryTitle=A value that was in .nmoxapi.json is now a secret",
    "ApiClientTopComponent_secretHistory=From now on the file records only the name: {0}. The old value stays in the file’s history if it was ever committed; if it was, replace the credential at its provider.",
    "ApiClientTopComponent_secretsReadOnly=Nothing was changed. A secret variable cannot be stored, renamed, removed or made plain while {0} is read-only here: that file keeps its name.",
    // {1} is a list of variable names
    "ApiClientTopComponent_importReadOnly=Not imported. This import brings secret variables ({1}), and they cannot be stored while {0} is read-only here: that file keeps their names.",
    "ApiClientTopComponent_secretsFileFailed={0} could not be written, so the change to the secret variables is on screen only.",
    "ApiClientTopComponent_secretsFileRefused={0} had changed on disk, so the change to the secret variables was not written. The file was read again as it is now.",
    "ApiClientTopComponent_secretsStillThere=Nothing was removed from this machine’s keychain. These secret variables still have their values there: {0}.",
    "ApiClientTopComponent_secretsStoredAnyway=The values set in this edit are in this machine’s keychain: {0}.",
    "ApiClientTopComponent_secretsKeychainFailed=The change to the secret variables could not be stored on this machine, so it was not applied and the file was not written.",
    // {0} is the variables as typed in a request: '{{'api_key'}}'
    "ApiClientTopComponent_secretsNotGiven=Nothing was changed: this machine’s keychain gave no value for {0}, which this rename needs. Unlock the keychain, or allow the access, and try again.",
    "ApiClientTopComponent_variablesStale=These edits were not applied: the workspace was reloaded while the dialog was open. Open Variables… again.",
    "ApiClientTopComponent_plainCredentialsTitle=Variables that look like credentials are in .nmoxapi.json as plain text",
    "ApiClientTopComponent_plainCredentialsDetail=Click to open Variables… and tick Secret to move a value to this machine’s keychain: {0}.",
    "ApiClientTopComponent_couldNotRead=Couldn''t read {0} — starting empty",
    "ApiClientTopComponent_backupKept=The unreadable original was kept at {0}.",
    "ApiClientTopComponent_workspaceReadOnly={0} could not be read — the workspace is read-only so nothing overwrites it",
    // 3.4: a teammate's merge left git's markers in the file; nothing is written until it is resolved
    "ApiClientTopComponent_workspaceConflicted={0} has unresolved merge conflicts — resolve them in git; NMOX Studio won’t write it until then",
    "ApiClientTopComponent_workspaceNewer={0} was written by a newer NMOX Studio — it is read-only here so nothing it holds is lost",
    // {0} is the auth scheme's own name (Bearer, Basic)
    "ApiClientTopComponent_tokenMissing=Not sent — this request uses {0} authentication and this machine’s keychain holds no token for it. Tokens stay in each person’s own keychain, never in the shared file: enter yours on the Auth tab.",
    // {0} is the auth type's name as a newer version wrote it
    "ApiClientTopComponent_authUnknown=Not sent — this request’s authentication ({0}) was set by a newer NMOX Studio, and this version cannot apply it.",
    "ApiClientTopComponent_cannotSave=API Studio can't save its workspace",
    "ApiClientTopComponent_notPersisted=Changes are not being persisted: {0}",
    "ApiClientTopComponent_offerCreateEnvironment=Click to create environment \"{0}\" with '{{'{1}'}}' set",
    "ApiClientTopComponent_offerSetVariable=Click to set '{{'{0}'}}' in \"{1}\"",
    "ApiClientTopComponent_serverRunning=A server is running at {0}",
    "ApiClientTopComponent_changedOnDisk={0} changed on disk — Reload?",
    "ApiClientTopComponent_unsavedEditsReload=You have unsaved edits; click to reload from disk and discard them",
    "ApiClientTopComponent_reloaded=Reloaded {0}",
    "ApiClientTopComponent_pickedUpChanges=Picked up changes made outside the studio",
    "ApiClientTopComponent_notWrittenReloaded=Your last change was not written over it — the file was reloaded as it is now",
    "# {0} is the authentication scheme, Bearer or Basic",
    "ApiClientTopComponent_tokenEmpty=Not sent — this request’s {0} credential resolves to nothing: a variable it names is unset or empty in the active environment.",
    "ApiClientTopComponent_basicNoColon=Not sent — this request’s Basic credential has no user:password colon once its variables resolve, so there is no header to send.",
    "ApiClientTopComponent_authHeaderEmpty=Not sent — the Authorization header resolves to no credential: a variable it names is unset or empty in the active environment."
})
public final class ApiClientTopComponent extends TopComponent {

    // sends, rebind reads, and registry pokes are short bounded jobs: they
    // share one small pool instead of a raw thread per click
    private static final RequestProcessor RP = new RequestProcessor("API Studio", 2);

    /**
     * Sends ride their OWN interruptible lane. On the shared two-slot
     * RP, two hung sends silently wedged everything else queued there —
     * re-aim follows, workspace loads, serving refreshes — until the
     * 30s request timeouts fired. Housekeeping must never queue behind
     * the network. {@code interruptThread=true} is what makes Cancel
     * real: {@code Task.cancel()} interrupts a running send and
     * {@code HttpClient.send} unblocks with InterruptedException.
     */
    private static final RequestProcessor SEND_RP =
            new RequestProcessor("API Studio Send", 4, true);

    /** EDT-confined: the in-flight send, so Cancel can reach it. */
    private RequestProcessor.Task inFlight;
    /** EDT-confined: the collection being run, or null. */
    private org.nmox.studio.apiclient.api.CollectionRun run;
    /** EDT. The name of the request a run is sending, for a question it asks. */
    private String asking = "";
    /** EDT. A single send is out, or its answer is still on its way to the window. */
    private boolean sending;
    /** EDT. What is on its way, or was last, is a sign-in in the browser. */
    private boolean signsInNow;
    private final RunPanel runPanel = new RunPanel(OK_GREEN, FAIL_RED, this::showInTree);
    private final JTabbedPane responseTabs = new JTabbedPane();
    /**
     * Workspace writes ride their own single-throughput lane, NOT
     * {@link #RP} — RP's throughput 2 could interleave two writes
     * (debt #16; the careful parts are documented on the lane class).
     */
    private static final org.nmox.studio.core.util.SaveLane SAVES =
            new org.nmox.studio.core.util.SaveLane("API Studio workspace saves");

    private static final Color OK_GREEN = new Color(0x4E, 0xC9, 0x8B);
    private static final Color FAIL_RED = new Color(0xE2, 0x4B, 0x4A);
    private static final Font MONO = new Font(Font.MONOSPACED, Font.PLAIN, 12);

    private Workspace workspace;
    private Request current;
    private final ApiClient client = new ApiClient();
    /** The send itself; a field so a test can make it throw. */
    volatile Sender sender = client::exchange;
    final SessionPanel session = new SessionPanel(this::environmentName);
    private final JTable keepTable = org.nmox.studio.core.util.PlainTables.disableHtml(new JTable());

    interface Sender {
        ApiClient.Outcome apply(Request request, org.nmox.studio.apiclient.api.SecretVariables.Resolved resolved,
                org.nmox.studio.apiclient.api.CookieJar jar);
    }

    private final Timer saveDebounce;
    private boolean loading;

    /**
     * Runs a UI-mutating body with the {@code loading} guard raised, and
     * GUARANTEES the guard falls again. The v1.263.0 rename bug's worst
     * symptom was not the exception — it was the aborted bindRequest
     * leaving {@code loading} stuck true, which silently killed every
     * edit-recording listener from then on: a UI bug promoted to data
     * loss. Removing that trigger fixed the instance; this helper fixes
     * the CLASS — any future throw inside a guarded body can no longer
     * wedge the guard. The only lawful way to raise the flag
     * (source-gated by LoadingGuardShapeTest).
     */
    private void withLoading(Runnable body) {
        loading = true;
        try {
            body.run();
        } finally {
            loading = false;
        }
    }

    /** Rack servings → the {{baseUrl}} offer; null when the rack is absent. */
    private org.nmox.studio.apiclient.api.ServingBridge servingBridge;
    /** One offer per (url + project) per session — recorded at offer time. */
    private final java.util.Set<String> offeredBaseUrls = new java.util.HashSet<>();
    /** Polls .nmoxapi.json for foreign edits while the tab is open. */
    private org.nmox.studio.core.util.FilePulse filePulse;
    /** Distinguishes our own saves from foreign edits. */
    private final org.nmox.studio.core.util.SelfWriteTracker selfWrites =
            new org.nmox.studio.core.util.SelfWriteTracker();
    /**
     * The bound {@code .nmoxapi.json} exists and could not be read, so the
     * workspace on screen is a stand-in and every save would replace work
     * nobody has seen. Unlike a foreign edit there is nothing to reload TO,
     * so writes are refused out loud until the file can be read again.
     */
    private boolean workspaceReadOnly;
    /**
     * What the strip says while {@link #workspaceReadOnly} holds — the one
     * of three reasons that applies (3.4): the file could not be read, it
     * holds git's unresolved merge conflict, or a newer NMOX Studio wrote
     * values this one would drop. Every refused save repeats it.
     */
    private String readOnlyText = "";
    /** Follows the rack's mid-session re-aims; see onProjectReaimed. */
    private final org.nmox.studio.core.spi.ProjectAim.Listener rackListener;
    private boolean rackListenerAttached;
    /** The storm-law core deciding which re-aims load and which loads bind. */
    private final org.nmox.studio.apiclient.api.ProjectRebind rebind;

    private final JTree tree = new JTree();
    private final JComboBox<String> envCombo = new JComboBox<>();
    private final JComboBox<String> methodCombo =
            new JComboBox<>(new String[]{"GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS"});
    // a URL, a request body, a response and its headers are machine text that
    // runs left to right in every language (v2.151.0, the first Hebrew walk)
    private final JTextField urlField = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField());
    private final JTextField nameField = org.nmox.studio.core.util.TextDirection.followsReader(new JTextField());
    private final JButton sendButton = new JButton(Bundle.ApiClientTopComponent_send());
    // send history (v1.197.0)
    private final javax.swing.DefaultListModel<org.nmox.studio.apiclient.model.SendHistory.Entry>
            historyModel = new javax.swing.DefaultListModel<>();
    private final javax.swing.JList<org.nmox.studio.apiclient.model.SendHistory.Entry>
            historyList = new javax.swing.JList<>(historyModel);

    private final JTable paramsTable = org.nmox.studio.core.util.PlainTables.disableHtml(new JTable());
    private final JTable headersTable = org.nmox.studio.core.util.PlainTables.disableHtml(new JTable());
    private final JTextArea bodyArea = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextArea());
    private final FormPanel formPanel = new FormPanel(new JScrollPane(bodyArea), this::boundDir,
            () -> List.copyOf(secretNames(workspace.active())), this::touch, this::bindRequest);
    private final JComboBox<AuthType> authCombo = new JComboBox<>(AuthType.values());
    // A JPasswordField, not a plaintext JTextField (v1.97.0): the token
    // is a secret, so it neither echoes on screen nor is written to the
    // committable .nmoxapi.json — it lives in the OS keychain.
    private final javax.swing.JPasswordField authField = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new javax.swing.JPasswordField());
    private final JTable testsTable = org.nmox.studio.core.util.PlainTables.disableHtml(new JTable());
    {
        tree.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_treeA11y());
        paramsTable.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_paramsA11y());
        headersTable.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_headers());
        testsTable.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_tests());
        keepTable.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_keep());
    }

    private final JLabel statusLabel = new JLabel(" ");
    private final javax.swing.JButton explainButton = new javax.swing.JButton(Bundle.ApiClientTopComponent_explain());
    /** The last delivered response — what Explain would disclose. */
    private ApiResponse lastResponse;
    /** {@link #lastResponse} as it may leave the machine; what Explain is given. Null: no secret was sent. */
    private org.nmox.studio.apiclient.api.SecretRedaction.Disclosable lastDisclosable;
    private String lastMethod;
    private String lastUrl;
    private final JTextArea responseBody = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextArea());
    // response pack (v1.198.0)
    private final JTextField responseFind = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField());
    private final JLabel findCount = new JLabel(" ");
    private final JTextArea responseHeaders = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextArea());
    private final JPanel testResults = new JPanel();
    private final JPanel standardsPanel = new JPanel();

    /**
     * The platform's menu-shortcut modifier (⌘ on macOS, Ctrl elsewhere).
     * A headless JVM has no toolkit and no key events, so any mask serves
     * there — the cross-platform default — which is what lets the window
     * be CONSTRUCTED headless at all (v2.77.0: the name-law contract
     * could not reach this window while the ctor threw HeadlessException;
     * the RackTopComponent idiom).
     */
    private static int menuMask() {
        try {
            return java.awt.Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        } catch (java.awt.HeadlessException ex) {
            return java.awt.event.InputEvent.CTRL_DOWN_MASK;
        }
    }

    public ApiClientTopComponent() {
        setName(Bundle.CTL_ApiClientTopComponent());
        setToolTipText(Bundle.HINT_ApiClientTopComponent());
        setLayout(new BorderLayout());
        // the studios' inputs speak to assistive tech (v2.38.0, the
        // a11y-100 sweep: forty label-less inputs across four studios)
        envCombo.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_environmentA11y());
        methodCombo.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_methodA11y());
        urlField.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_urlA11y());
        nameField.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_nameA11y());
        bodyArea.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_bodyA11y());
        authCombo.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_authTypeA11y());
        responseBody.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_responseBodyA11y());
        responseFind.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_findA11y());
        responseHeaders.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_responseHeadersA11y());

        saveDebounce = new Timer(800, e -> save());
        saveDebounce.setRepeats(false);

        add(buildToolbar(), BorderLayout.NORTH);
        JSplitPane center = org.nmox.studio.core.util.TextDirection.sidesFollowReader(new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                buildTree(), buildEditorAndResponse()));
        center.setDividerLocation(240);
        add(center, BorderLayout.CENTER);

        // ⌘Enter (Ctrl+Enter elsewhere) = the Send button, from anywhere
        // in the tab — including mid-typing in the URL or body field.
        // A component-level InputMap, so it cannot collide with the
        // platform Keymaps profile (the v1.38.1 shortcut-theft class
        // lives in Shortcuts/, not here). It mirrors the button exactly:
        // while a send is in flight the same chord cancels it.
        int menuMask = menuMask();
        getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(
                javax.swing.KeyStroke.getKeyStroke(
                        java.awt.event.KeyEvent.VK_ENTER, menuMask),
                "nmox-send");
        getActionMap().put("nmox-send", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                send();
            }
        });
        String mod = java.awt.event.InputEvent.getModifiersExText(menuMask);
        sendButton.setToolTipText(Bundle.ApiClientTopComponent_sendTooltip(
                mod + (mod.length() > 1 ? "+" : "")));

        rebind = new org.nmox.studio.apiclient.api.ProjectRebind(projectDir());
        rackListener = new org.nmox.studio.core.spi.ProjectAim.Listener() {
            @Override
            public void projectChanged() {
                SwingUtilities.invokeLater(ApiClientTopComponent.this::onProjectReaimed);
            }
        };
        // no workspace read here: the constructor runs during window-system
        // deserialization; componentOpened owns the initial load
    }

    // ---- toolbar: environment + send ----

    private JToolBar buildToolbar() {
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        bar.add(new JLabel(Bundle.ApiClientTopComponent_environmentLabel()));
        envCombo.addActionListener(e -> {
            if (!loading && envCombo.getSelectedItem() != null) {
                workspace.activeEnvironment = (String) envCombo.getSelectedItem();
                // one person's pick, not the team's file (3.4)
                savePersonal();
            }
        });
        bar.add(envCombo);
        JButton editEnv = new JButton(Bundle.ApiClientTopComponent_variables());
        editEnv.addActionListener(e -> editEnvironment());
        bar.add(editEnv);
        // the door to a SECOND environment (there was none: the selector
        // could only ever show what the workspace started with). One menu
        // button, not three: this toolbar clips without a chevron
        JButton environments = new JButton(Bundle.ApiClientTopComponent_environments());
        environments.setToolTipText(Bundle.ApiClientTopComponent_environmentsTooltip());
        environments.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_environmentsTooltip());
        environments.addActionListener(e -> showEnvironmentsMenu(environments));
        bar.add(environments);
        bar.addSeparator();
        methodCombo.setMaximumSize(methodCombo.getPreferredSize());
        methodCombo.addActionListener(e -> {
            if (!loading && current != null) {
                current.method = (String) methodCombo.getSelectedItem();
                // the tree label is "METHOD  name" — repaint it so a
                // GET->POST switch shows immediately (same one-node
                // repaint the rename uses; no reload, no reselect)
                repaintTreeLabel(current);
                touch();
            }
        });
        bar.add(methodCombo);
        urlField.getDocument().addDocumentListener(new SimpleDoc(() -> {
            if (!loading && current != null) {
                current.url = urlField.getText();
                touch();
            }
        }));
        bar.add(urlField);
        sendButton.setForeground(new Color(0x1D, 0x9E, 0x75));
        sendButton.addActionListener(e -> send());
        bar.add(sendButton);
        JButton copyCurl = new JButton(Bundle.ApiClientTopComponent_copyCurl());
        copyCurl.setToolTipText(Bundle.ApiClientTopComponent_copyCurlTooltip());
        copyCurl.addActionListener(e -> copyAsCurl());
        bar.add(copyCurl);
        JButton copyFetch = new JButton(Bundle.ApiClientTopComponent_copyFetch());
        copyFetch.setToolTipText(Bundle.ApiClientTopComponent_copyFetchTooltip());
        copyFetch.addActionListener(e -> copyAsFetch());
        bar.add(copyFetch);
        JButton copyTypes = new JButton(Bundle.ApiClientTopComponent_copyTypes());
        copyTypes.setToolTipText(Bundle.ApiClientTopComponent_copyTypesTooltip());
        copyTypes.addActionListener(e -> copyAsTypes());
        bar.add(copyTypes);
        return bar;
    }

    /**
     * The JSON response on screen as TypeScript interfaces, to the
     * clipboard (v2.33.0) — the response pane's third export beside
     * curl and fetch. Pure emission via {@link
     * org.nmox.studio.apiclient.api.JsonTypes}; a non-JSON response
     * refuses on the status line rather than guessing.
     */
    private void copyAsTypes() {
        String body = responseBody.getText();
        if (body == null || body.isBlank()) {
            status(Bundle.ApiClientTopComponent_typesNeedResponse());
            return;
        }
        String root = current != null && current.name != null && !current.name.isBlank()
                ? current.name.replaceAll("[^A-Za-z0-9_ -]", "") : "Response";
        String types = org.nmox.studio.apiclient.api.JsonTypes.interfacesFor(
                body, root.isBlank() ? "Response" : root);
        if (types == null) {
            status(Bundle.ApiClientTopComponent_typesNotJson());
            return;
        }
        clipboard.accept(types);
        status(Bundle.ApiClientTopComponent_typesCopied());
    }

    /** The current request as a terminal-ready curl command, to the clipboard. */
    private void copyAsCurl() {
        commitEdits();
        if (current == null) {
            status(Bundle.ApiClientTopComponent_selectRequestFirst());
            return;
        }
        Environment env = workspace.active();
        // the PLAIN variables only: a secret variable stays {{name}} in the
        // copied text, and the strip says which (copyStatus)
        Map<String, String> vars = copied(env);
        java.util.Set<String> secrets = secretNames(env);
        Request target = current;
        File dir = boundDir();
        // the rendered command is what Send would run, auth included —
        // a lazily-unhydrated token loads NOW, for this request only
        // (v1.201.0), then the render and clipboard land back on the EDT
        RP.post(() -> {
            hydrateAuthNow(target, dir);
            String left = org.nmox.studio.apiclient.api.CurlCodec.leftOut(target, vars);
            String curl = org.nmox.studio.apiclient.api.CurlCodec.render(
                    org.nmox.studio.apiclient.api.FormFiles.absolute(target, dir), vars);
            SwingUtilities.invokeLater(() -> {
                clipboard.accept(curl);
                status(copyStatus(true, target, secrets)
                        + (left.isEmpty() ? "" : " " + Bundle.ApiClientTopComponent_curlLeftOut(left)));
                if (current == target) {
                    withLoading(() -> authField.setText(target.authToken));
                }
            });
        });
    }

    /** The current request as a fetch() snippet, to the clipboard (v2.31.0). */
    private void copyAsFetch() {
        commitEdits();
        if (current == null) {
            status(Bundle.ApiClientTopComponent_selectRequestFirst());
            return;
        }
        Environment env = workspace.active();
        Map<String, String> vars = copied(env);
        java.util.Set<String> secrets = secretNames(env);
        Request target = current;
        File dir = boundDir();
        // same shape as copyAsCurl: hydrate the token off the EDT
        // (v1.201.0), render, clipboard + honest secret note on the EDT
        RP.post(() -> {
            hydrateAuthNow(target, dir);
            String code = org.nmox.studio.apiclient.api.FetchCodec.render(target, vars);
            SwingUtilities.invokeLater(() -> {
                clipboard.accept(code);
                status(copyStatus(false, target, secrets));
                if (current == target) {
                    withLoading(() -> authField.setText(target.authToken));
                }
            });
        });
    }

    /**
     * Where Copy curl and Copy fetch put their text; a field because a
     * headless test has no system clipboard and this text is exactly what
     * must be read to know a secret variable is not in it.
     */
    java.util.function.Consumer<String> clipboard = text ->
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
                    new java.awt.datatransfer.StringSelection(text), null);

    /**
     * EDT. What Copy curl and Copy fetch resolve {@code {{vars}}} against: a
     * copy of the environment's PLAIN variables. A secret variable is not in
     * it, and cannot be: the model holds a secret's name and never its value
     * ({@code Environment.secrets}). So the copied text keeps
     * {@code {{api_key}}} as written, and a clipboard, a chat window and a
     * shell history get the placeholder. A user who wants the value in a
     * command line types it there.
     */
    static Map<String, String> copyVariables(Environment env) {
        return org.nmox.studio.apiclient.api.SecretVariables.Snapshot.of(null, env).plain();
    }

    /** EDT. The same without the names an answer gave: Send would not use the environment's value for those. */
    private Map<String, String> copied(Environment env) {
        Map<String, String> vars = copyVariables(env);
        vars = new java.util.LinkedHashMap<>(vars);
        vars.keySet().removeAll(session.kept().of(env == null ? "" : env.id).keySet());
        return vars;
    }

    private static java.util.Set<String> secretNames(Environment env) {
        return env == null ? java.util.Set.of() : new java.util.LinkedHashSet<>(env.secrets);
    }

    /**
     * The strip's line after a copy. "Includes the auth secret" is said only
     * when the Auth field holds something that WAS written into the text; an
     * Auth field that is nothing but a secret variable was not, and the line
     * names every secret variable left as written.
     */
    static String copyStatus(boolean curl, Request target, java.util.Set<String> secrets) {
        String token = target.authToken == null ? "" : target.authToken;
        for (String name : org.nmox.studio.apiclient.api.Variables.referenced(token)) {
            if (secrets.contains(name)) {
                token = token.replaceAll("\\{\\{\\s*" + java.util.regex.Pattern.quote(name) + "\\s*}}", "");
            }
        }
        boolean withSecret = target.authType != AuthType.NONE && !token.isBlank();
        String base = curl
                ? (withSecret ? Bundle.ApiClientTopComponent_curlCopiedWithSecret() : Bundle.ApiClientTopComponent_curlCopied())
                : (withSecret ? Bundle.ApiClientTopComponent_fetchCopiedWithSecret() : Bundle.ApiClientTopComponent_fetchCopied());
        java.util.List<String> left = org.nmox.studio.apiclient.api.SecretVariables.mentioned(target,
                org.nmox.studio.apiclient.api.OAuth.leftAsWritten(target, secrets));
        return left.isEmpty() ? base : base + " " + Bundle.ApiClientTopComponent_secretsLeftAsWritten(
                org.nmox.studio.apiclient.api.SecretVariables.braced(left));
    }

    // the strip's verdict/notice model (v2.85.0): a copy notice shows for a
    // moment and the send's verdict comes back — the walk found "curl
    // command copied" erasing "200 · 15ms · 60 B" until the next send
    private final TransientNotice strip = new TransientNotice();
    static final int NOTICE_MILLIS = 2_500;

    private void status(String text) {
        long gen = strip.notice(text);
        show(strip.shown());
        javax.swing.Timer t = new javax.swing.Timer(NOTICE_MILLIS, e -> show(strip.expire(gen)));
        t.setRepeats(false);
        t.start();
    }

    /** Every verdict rides here so the strip remembers what a notice must restore. */
    private void verdict(String text, Color color) {
        show(strip.verdict(text, color));
    }

    private void show(TransientNotice.Shown s) {
        statusLabel.setForeground(s.color());
        statusLabel.setText(PlainText.plain(s.text()));
    }

    /**
     * Forgets the shown response and everything Explain could disclose
     * from it. Package-visible so the re-aim law is testable without a
     * live tab (v1.172.0).
     */
    void clearResponse() {
        dropRun();
        lastResponse = null;
        lastDisclosable = null;
        lastMethod = null;
        lastUrl = null;
        explainButton.setEnabled(false);
        responseBody.setText("");
        responseHeaders.setText("");
        show(strip.clear());
        testResults.removeAll();
        standardsPanel.removeAll();
        // the find bar counts matches in the body just wiped — leaving
        // the old count up would claim matches in a response that no
        // longer exists (v1.200.0; the v1.198.0 refind sites covered the
        // send paths, this is the clearing path)
        refindInBody();
    }

    /** Test seam: what Explain would send right now, or null when disarmed. */
    ApiResponse armedResponse() {
        return explainButton.isEnabled() ? lastResponse : null;
    }

    /**
     * The shown response as Explain may disclose it: with every form of a
     * secret variable's value the server echoed put back to
     * {@code {{name}}}, or with no headers and no body at all when that
     * could not be trusted ({@code SecretRedaction.disclosable}, computed
     * by the send that knew the values; nothing here keeps them). Null
     * when no response is shown.
     */
    org.nmox.studio.apiclient.api.SecretRedaction.Disclosable disclosable() {
        if (lastDisclosable != null) {
            return lastDisclosable;
        }
        return lastResponse == null ? null : new org.nmox.studio.apiclient.api.SecretRedaction.Disclosable(
                lastResponse, org.nmox.studio.apiclient.api.SecretRedaction.Withheld.NOTHING);
    }

    /**
     * What Explain would say it sends, and what it would send BY DEFAULT:
     * the consent line and the opening turn. For a request that used a
     * secret variable that is the status and the response's header names,
     * and nothing else of the response.
     */
    String[] explainDisclosure() {
        org.nmox.studio.apiclient.api.SecretRedaction.Disclosable d = disclosable();
        return d == null ? null : new String[]{
            org.nmox.studio.apiclient.api.ResponseDisclosure.what(d.withheld()),
            org.nmox.studio.apiclient.api.ResponseDisclosure.body(lastMethod, lastUrl, d)};
    }

    /**
     * The same with the redacted response in it: what the person is shown
     * and may then send. Null when the response may not be included (no
     * secret was used, so the default already has it; or a short secret, or
     * a response that is not text).
     */
    String[] explainIncluded() {
        org.nmox.studio.apiclient.api.SecretRedaction.Disclosable d = disclosable();
        String text = d == null ? null
                : org.nmox.studio.apiclient.api.ResponseDisclosure.included(lastMethod, lastUrl, d);
        return text == null ? null : new String[]{
            org.nmox.studio.apiclient.api.ResponseDisclosure.whatIncluded(), text};
    }

    /** What the person chose when Explain was pressed on a response to a request that used a secret. */
    enum ExplainChoice {
        WITHOUT, INCLUDE, CANCEL
    }

    /** EDT: the first question; a field so a headless test can answer it. The boolean: may the response be included. */
    volatile java.util.function.BiFunction<String, Boolean, ExplainChoice> explainQuestion =
            ApiClientTopComponent::showExplainQuestion;
    /** EDT: shows exactly what would be sent; true means send it. */
    volatile java.util.function.Predicate<String> explainPreview = ApiClientTopComponent::showExplainPreview;
    /** Where Explain goes; a field so a test can see what would have left the machine. */
    volatile java.util.function.Supplier<org.nmox.studio.core.spi.KvasirAsk> explainer =
            org.nmox.studio.core.spi.KvasirAsk::find;

    /**
     * Hands KVASIR a summary of the response on screen. The disclosure is
     * assembled here, in the studio that owns the data — the seam carries
     * text only, so the rack can never widen it — and the flow earns its
     * own consent (a response body can carry customer data that no other
     * KVASIR grant ever described).
     *
     * <p>A response to a request that used a secret variable is asked
     * about HERE, every time, before KVASIR's own consent: by default the
     * status and the header names go and nothing else of the response. Two
     * reviews each found a form of a secret the redaction did not know
     * ({@code SecretRedaction}), so the body no longer leaves on the
     * strength of a search. It leaves only from the preview, where the
     * person has been shown the exact text.
     */
    private void explainResponse() {
        org.nmox.studio.core.spi.KvasirAsk kvasir = explainer.get();
        if (kvasir == null || lastResponse == null) {
            status(Bundle.ApiClientTopComponent_nothingToExplain());
            return;
        }
        String title = (lastMethod == null ? "GET" : lastMethod) + " · "
                + (lastResponse.reached() ? String.valueOf(lastResponse.status()) : Bundle.ApiClientTopComponent_noRoute());
        // not lastResponse: a server that echoed a secret variable back has
        // it in the body, and this text leaves the machine
        String[] disclosure = explainDisclosure();
        org.nmox.studio.apiclient.api.SecretRedaction.Withheld withheld = disclosable().withheld();
        if (withheld != org.nmox.studio.apiclient.api.SecretRedaction.Withheld.NOTHING) {
            StringBuilder lead = new StringBuilder(Bundle.ApiClientTopComponent_explainSecretLead(disclosure[0]));
            if (withheld == org.nmox.studio.apiclient.api.SecretRedaction.Withheld.SHORT_SECRET) {
                lead.append("\n\n").append(Bundle.ApiClientTopComponent_explainNoIncludeShort(
                        org.nmox.studio.apiclient.api.SecretRedaction.MIN_LENGTH));
            } else if (withheld == org.nmox.studio.apiclient.api.SecretRedaction.Withheld.NOT_TEXT) {
                lead.append("\n\n").append(Bundle.ApiClientTopComponent_explainNoIncludeNotText());
            }
            String[] included = explainIncluded();
            ExplainChoice choice = explainQuestion.apply(lead.toString(), included != null);
            if (choice == ExplainChoice.INCLUDE && included != null) {
                if (!explainPreview.test(included[1])) {
                    return;
                }
                disclosure = included;
            } else if (choice != ExplainChoice.WITHOUT) {
                return;
            }
        }
        boolean started = kvasir.explain(new org.nmox.studio.core.spi.KvasirAsk.Disclosure(
                "api.response", title, disclosure[0], disclosure[1],
                "What does this response mean, and what should I check first?"));
        if (!started) {
            status(Bundle.ApiClientTopComponent_kvasirDidNotRun());
        }
    }

    /** EDT. "Explain Without the Response" is the default button. */
    private static ExplainChoice showExplainQuestion(String text, Boolean mayInclude) {
        String title = Bundle.ApiClientTopComponent_explainSecretTitle();
        String without = Bundle.ApiClientTopComponent_explainWithout();
        String include = Bundle.ApiClientTopComponent_explainInclude();
        Object[] options = Boolean.TRUE.equals(mayInclude)
                ? new Object[]{without, include, NotifyDescriptor.CANCEL_OPTION}
                : new Object[]{without, NotifyDescriptor.CANCEL_OPTION};
        NotifyDescriptor d = new NotifyDescriptor(
                org.nmox.studio.core.util.PlainDialogs.plain(text, title), title,
                NotifyDescriptor.DEFAULT_OPTION, NotifyDescriptor.QUESTION_MESSAGE, options, without);
        Object answer = DialogDisplayer.getDefault().notify(d);
        return without.equals(answer) ? ExplainChoice.WITHOUT
                : include.equals(answer) ? ExplainChoice.INCLUDE : ExplainChoice.CANCEL;
    }

    /** EDT. The exact text, read-only, and Cancel as the default: nothing goes on Enter. */
    private static boolean showExplainPreview(String text) {
        String title = Bundle.ApiClientTopComponent_explainPreviewTitle();
        String send = Bundle.ApiClientTopComponent_explainPreviewSend();
        // a request line, headers and a body: machine text, like the response body beside it
        javax.swing.JTextArea area = org.nmox.studio.core.util.TextDirection.keepLeftToRight(
                new javax.swing.JTextArea(text, 24, 80));
        area.setEditable(false);
        area.setFont(MONO);
        area.setCaretPosition(0);
        area.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_explainPreviewA11y());
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(org.nmox.studio.core.util.PlainDialogs.plain(
                Bundle.ApiClientTopComponent_explainPreviewLead(), title), BorderLayout.NORTH);
        panel.add(new JScrollPane(area), BorderLayout.CENTER);
        NotifyDescriptor d = new NotifyDescriptor(panel, title,
                NotifyDescriptor.DEFAULT_OPTION, NotifyDescriptor.PLAIN_MESSAGE,
                new Object[]{send, NotifyDescriptor.CANCEL_OPTION}, NotifyDescriptor.CANCEL_OPTION);
        return send.equals(DialogDisplayer.getDefault().notify(d));
    }

    /**
     * The Import… menu: the format family, the export, and — when
     * {@code ~/.nmox/api-library.d} has entries — the library section
     * (v1.297.0). A library item imports through the exact
     * {@link #importHttpFrom} implementation the chooser and the editor
     * gesture share, so the off-EDT read, the refusals, and the
     * secrets-law Authorization lift reach it by construction.
     */
    private void showImportMenu(javax.swing.JButton anchor,
            java.util.List<org.nmox.studio.apiclient.api.HttpLibrary.Entry> library) {
        javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
        javax.swing.JMenuItem curl = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_importCurlItem());
        curl.addActionListener(a -> importCurl());
        javax.swing.JMenuItem http = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_importHttpItem());
        http.addActionListener(a -> importHttpFile());
        javax.swing.JMenuItem openapi = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_importOpenApiItem());
        openapi.addActionListener(a -> importOpenApi());
        javax.swing.JMenuItem postman = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_importPostmanItem());
        postman.addActionListener(a -> importPostman());
        javax.swing.JMenuItem postmanEnv = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_importPostmanEnvItem());
        postmanEnv.addActionListener(a -> importPostmanEnv());
        javax.swing.JMenuItem insomnia = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_importInsomniaItem());
        insomnia.addActionListener(a -> importInsomnia());
        javax.swing.JMenuItem har = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_importHarItem());
        har.addActionListener(a -> importHar());
        javax.swing.JMenuItem export = new javax.swing.JMenuItem(
                Bundle.ApiClientTopComponent_exportHttpItem());
        export.addActionListener(a -> exportHttp());
        menu.add(curl);
        menu.add(http);
        menu.add(openapi);
        menu.add(postman);
        menu.add(postmanEnv);
        menu.add(insomnia);
        menu.add(har);
        if (!library.isEmpty()) {
            menu.addSeparator();
            for (org.nmox.studio.apiclient.api.HttpLibrary.Entry entry : library) {
                javax.swing.JMenuItem item =
                        new javax.swing.JMenuItem(PlainText.plain(Bundle.ApiClientTopComponent_libraryItem(entry.name())));
                item.setToolTipText(PlainText.plain(entry.file().getAbsolutePath()));
                item.addActionListener(a -> importHttpFrom(entry.file()));
                menu.add(item);
            }
        }
        menu.addSeparator();
        menu.add(export);
        menu.show(anchor, 0, anchor.getHeight());
    }

    /** Import a REST Client .http/.rest file as a whole collection. */
    private void importHttpFile() {
        java.io.File file = new org.openide.filesystems.FileChooserBuilder(
                ApiClientTopComponent.class)
                .setTitle(Bundle.ApiClientTopComponent_importHttpTitle())
                .setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                        Bundle.ApiClientTopComponent_httpFilesFilter(), "http", "rest"))
                .showOpenDialog();
        if (file == null) {
            return;
        }
        importHttpFrom(file);
    }

    /**
     * The one .http import implementation, shared by the chooser path
     * above and the editor gesture ({@link #importHttpFileFromEditor}) —
     * a fix to either (the off-EDT read law, refusals, the secrets-law
     * Authorization lift in the codec) reaches both by construction.
     */
    private void importHttpFrom(java.io.File file) {
        // read + parse off the EDT (the v1.108.0 Load-Patch law), apply on it
        RP.post(() -> {
            org.nmox.studio.apiclient.api.HttpFileCodec.Imported got;
            try {
                String text = java.nio.file.Files.readString(file.toPath());
                got = org.nmox.studio.apiclient.api.HttpFileCodec.parse(text);
            } catch (java.io.IOException | IllegalArgumentException ex) {
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.DialogDisplayer.getDefault().notify(
                                new org.openide.NotifyDescriptor.Message(org.nmox.studio.core.util.PlainDialogs.plain(ex.getMessage(), Bundle.ApiClientTopComponent_messageA11y()),
                                        org.openide.NotifyDescriptor.ERROR_MESSAGE)));
                return;
            }
            java.awt.EventQueue.invokeLater(() -> applyHttpImport(file, got));
        });
    }

    /**
     * The editor gesture (v1.195.0): front the tab and import this
     * on-disk .http file — no chooser. Safe against an unopened tab:
     * {@code open()} runs {@code componentOpened}, whose workspace load
     * is synchronous, so the import can never land on an unbound
     * workspace and be clobbered by the initial load.
     */
    public static void importHttpFileFromEditor(java.io.File file) {
        SwingUtilities.invokeLater(() -> {
            org.openide.windows.TopComponent tc = org.openide.windows.WindowManager
                    .getDefault().findTopComponent("ApiClientTopComponent");
            if (tc instanceof ApiClientTopComponent api) {
                api.open();
                api.requestActive();
                api.importHttpFrom(file);
            }
        });
    }

    /** Import an OpenAPI 3 JSON document as a whole collection. */
    private void importOpenApi() {
        java.io.File file = new org.openide.filesystems.FileChooserBuilder(
                ApiClientTopComponent.class)
                .setTitle(Bundle.ApiClientTopComponent_importOpenApiTitle())
                .setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                        Bundle.ApiClientTopComponent_openApiFilesFilter(), "json", "yaml", "yml"))
                .showOpenDialog();
        if (file == null) {
            return;
        }
        RP.post(() -> {
            org.nmox.studio.apiclient.api.OpenApiCodec.Imported got;
            try {
                got = org.nmox.studio.apiclient.api.OpenApiCodec.parse(
                        java.nio.file.Files.readString(file.toPath()));
            } catch (java.io.IOException | IllegalArgumentException ex) {
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.DialogDisplayer.getDefault().notify(
                                new org.openide.NotifyDescriptor.Message(org.nmox.studio.core.util.PlainDialogs.plain(ex.getMessage(), Bundle.ApiClientTopComponent_messageA11y()),
                                        org.openide.NotifyDescriptor.ERROR_MESSAGE)));
                return;
            }
            java.awt.EventQueue.invokeLater(() -> applyCollectionImport(got.title(), got.requests(),
                    got.variables(), got.secrets(), got.notes(), false));
        });
    }

    private void applyHttpImport(java.io.File file,
            org.nmox.studio.apiclient.api.HttpFileCodec.Imported got) {
        // file-level @vars go where every import's variables go (ImportMerge)
        applyCollectionImport(file.getName(), got.requests(), got.variables(), got.notes(), true);
    }

    /**
     * EDT. Where every whole-collection import lands — .http, OpenAPI,
     * Postman, Insomnia, HAR — so the five of them cannot drift apart
     * again: the requests become a collection, the variables go where
     * {@link org.nmox.studio.apiclient.api.ImportMerge} says (and the
     * environment selector is rebuilt when that made or chose one — it
     * never was, so an environment an import created could not be picked
     * until a reload), and everything the importer could not bring across
     * whole goes to {@link #reportImport}.
     *
     * @param anonymous the collection is named after a file the user just
     *        picked, so the summary counts requests instead of repeating it
     */
    void applyCollectionImport(String name, java.util.List<Request> requests,
            Map<String, String> variables, java.util.List<String> importerNotes, boolean anonymous) {
        applyCollectionImport(name, requests, variables, java.util.Set.of(), importerNotes, anonymous);
    }

    /**
     * @param markedSecret variables that are secret whatever they are called
     *        (a Postman API key's, by its auth kind)
     */
    void applyCollectionImport(String name, java.util.List<Request> requests,
            Map<String, String> variables, java.util.Set<String> markedSecret,
            java.util.List<String> importerNotes, boolean anonymous) {
        if (secretHold > 0) {
            // an earlier secret edit is between the keychain and the file
            afterHold.add(() -> applyCollectionImport(name, requests, variables, markedSecret,
                    importerNotes, anonymous));
            return;
        }
        if (refusedReadOnly(org.nmox.studio.apiclient.api.ImportMerge.secretNames(variables, markedSecret))) {
            return;
        }
        Collection c = new Collection();
        c.name = name;
        c.requests.addAll(requests);
        workspace.collections.add(c);
        org.nmox.studio.apiclient.api.ImportMerge.Outcome merged =
                org.nmox.studio.apiclient.api.ImportMerge.variables(workspace, name, variables, markedSecret);
        if (merged.environmentsChanged()) {
            rebuildEnvironments();
        }
        rebuildTree();
        current = c.requests.get(0);
        restoreSelection();
        noteHomes(c.requests);
        // a variable that arrived as a secret: its value goes to the keychain,
        // then the file is written, now (commitSecrets); with none, the
        // debounce is armed as for any edit
        commitSecrets(merged.target(), merged.ops());
        StringBuilder msg = new StringBuilder(anonymous
                ? Bundle.ApiClientTopComponent_importedCount(c.requests.size())
                : Bundle.ApiClientTopComponent_importedNamed(c.name, c.requests.size()));
        if (merged.added() > 0) {
            msg.append(Bundle.ApiClientTopComponent_variablesInto(merged.added(), merged.target().name));
        }
        // where the variables went leads: it decides what every request resolves to
        java.util.List<String> notes = new java.util.ArrayList<>(merged.notes());
        notes.addAll(importerNotes);
        reportImport(msg.append('.').toString(), notes);
    }

    /**
     * EDT. The one end of every import. The strip gets the summary and, when
     * the importer left notes, the fact that a report exists; the notes
     * themselves are shown until the user closes them
     * ({@link ImportReport}) — they used to be joined into the strip, which
     * clears after {@link #NOTICE_MILLIS}.
     */
    private void reportImport(String summary, java.util.List<String> notes) {
        status(ImportReport.stripLine(summary, notes));
        if (!notes.isEmpty()) {
            // deferred a dispatch: a dialog opened while the file chooser is
            // still disposing can stack behind the main window
            SwingUtilities.invokeLater(() -> reportDialog.accept(summary, notes));
        }
    }

    /**
     * Every keychain call a secret variable makes runs here: one thread, so
     * one edit's three steps finish before the next edit's first. It is NOT
     * the save lane (the event thread drains that one before a reload, and
     * a keychain call can sit behind an OS prompt), and the event thread
     * never waits on it.
     */
    private static final RequestProcessor KEYCHAIN = new RequestProcessor("API Studio keychain", 1);

    /** How long a secret edit waits for its own file write before it gives up and deletes nothing. */
    private static final int WRITE_WAIT_SECONDS = 30;

    /**
     * EDT-confined. Above zero while a secret edit's values are on their
     * way INTO the keychain: no file write is queued (it would drop a value
     * from the file before the keychain has it) and no reload or re-aim is
     * applied (it would replace the workspace the edit was made in).
     */
    private int secretHold;
    /** EDT-confined: a save was wanted during the hold. */
    private boolean saveHeld;
    /** EDT-confined: what waits for the hold to end, in order. */
    private final java.util.List<Runnable> afterHold = new java.util.ArrayList<>();

    /** EDT. Runs now, or as soon as no secret edit is between the keychain and the file. */
    private void whenSecretsSettle(Runnable work) {
        if (secretHold > 0) {
            afterHold.add(work);
        } else {
            work.run();
        }
    }

    /**
     * EDT, after the model took an edit to an environment's secrets. The
     * edit is finished in three steps, in this order, and the middle one is
     * not the debounce's (a secret's edit is written NOW):
     * <ol>
     * <li>keychain lane: {@code SecretVariables.store}, the half that only
     *     adds (new values, a renamed secret's copy);</li>
     * <li>the file write, through {@link #save} like any other;</li>
     * <li>keychain lane, ONLY if that write succeeded:
     *     {@code SecretVariables.finish}, the deletes.</li>
     * </ol>
     * The first cut did the keychain's whole half first and let the file
     * follow 800 ms later. A review measured what that cost: a secret made
     * plain while the file had changed on disk was deleted, the write was
     * refused, and the reload brought the secret back with no value. Now a
     * write that is refused or fails deletes nothing, and the strip says
     * where the values are.
     *
     * <p>The caller has already refused a read-only workspace, in words.
     */
    private void commitSecrets(Environment env,
            java.util.List<org.nmox.studio.apiclient.api.SecretVariables.Op> ops) {
        if (env == null || ops.isEmpty()) {
            touch();
            return;
        }
        Workspace edited = workspace;
        File dir = boundDir();
        String environmentId = env.id;
        saveDebounce.stop();
        secretHold++;
        KEYCHAIN.post(() -> {
            org.nmox.studio.apiclient.api.SecretVariables.Pending stored = null;
            String why = Bundle.ApiClientTopComponent_secretsKeychainFailed();
            try {
                stored = org.nmox.studio.apiclient.api.SecretVariables.store(dir, environmentId, ops);
            } catch (org.nmox.studio.apiclient.api.SecretVariables.NotGivenException locked) {
                why = Bundle.ApiClientTopComponent_secretsNotGiven(locked.names());
            } catch (RuntimeException ex) {
                // the class only: a message could quote what it was storing
                java.util.logging.Logger.getLogger(ApiClientTopComponent.class.getName()).log(
                        java.util.logging.Level.WARNING,
                        "API Studio could not store a secret variable: {0}", ex.getClass().getName());
            }
            org.nmox.studio.apiclient.api.SecretVariables.Pending pending = stored;
            String notStored = why;
            java.util.concurrent.CompletableFuture<Written> written = new java.util.concurrent.CompletableFuture<>();
            SwingUtilities.invokeLater(() -> {
                try {
                    if (pending == null) {
                        // The model says "secret" for a value the keychain
                        // does not hold. Nothing of it may reach the file:
                        // not the save the debounce wanted during the hold
                        // (a keychain prompt can outlast 800 ms), and not
                        // anything queued behind this edit. So the held
                        // save is dropped and the reload goes FIRST.
                        saveDebounce.stop();
                        saveHeld = false;
                        afterHold.add(0, () -> {
                            if (workspace == edited) {
                                loadWorkspace();
                            }
                            verdict(notStored, FAIL_RED);
                        });
                        written.complete(Written.NOT_STORED);
                    } else if (workspace != edited || workspaceReadOnly) {
                        written.complete(Written.REFUSED); // cannot happen while the hold defers reloads; the floor
                    } else {
                        saveNow(written);
                    }
                } finally {
                    releaseSecretHold();
                }
            });
            Written outcome;
            try {
                outcome = written.get(WRITE_WAIT_SECONDS, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                outcome = Written.FAILED;
            } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException lost) {
                outcome = Written.FAILED;
            }
            if (pending == null) {
                return; // said, and the workspace read again, on the EDT above
            }
            if (outcome == Written.WRITTEN) {
                org.nmox.studio.apiclient.api.SecretVariables.finish(pending);
                return;
            }
            Written how = outcome;
            if (!WorkspaceIO.holdsEnvironment(dir, environmentId)) {
                // The file has no record of this environment's id (its first
                // secret was this edit), so the id is minted again at the
                // next load and nothing would ever read what was stored
                // under this one. A review measured the old notice telling a
                // person the value was "in this machine's keychain". It is
                // taken back out, and the notice says to set it again.
                java.util.List<String> gone = org.nmox.studio.apiclient.api.SecretVariables.discard(pending);
                java.util.List<String> still = new java.util.ArrayList<>(pending.stored());
                still.removeAll(gone);
                SwingUtilities.invokeLater(() -> secretsNotWritten(how, java.util.List.of(), still, gone));
                return;
            }
            if (outcome == Written.REFUSED) {
                org.nmox.studio.apiclient.api.SecretVariables.undo(pending);
            }
            java.util.List<String> kept = pending.leaving();
            java.util.List<String> set = org.nmox.studio.apiclient.api.SecretVariables.storedAnyway(
                    pending, outcome == Written.REFUSED);
            SwingUtilities.invokeLater(() -> secretsNotWritten(how, kept, set, java.util.List.of()));
        });
    }

    /** What became of the file write a secret edit was waiting for. */
    enum Written {
        /** The file holds the edit. */
        WRITTEN,
        /** The file had changed on disk, or is read-only: nothing was written and the workspace was read again. */
        REFUSED,
        /** The write threw, or never reported. The edit is still on screen. */
        FAILED,
        /** The keychain half itself failed, so no write was tried. */
        NOT_STORED
    }

    /** EDT. The hold ends: the save a held edit wanted goes out, then whatever waited for it. */
    private void releaseSecretHold() {
        if (--secretHold > 0) {
            return;
        }
        if (saveHeld) {
            saveHeld = false;
            save();
        }
        java.util.List<Runnable> waiting = new java.util.ArrayList<>(afterHold);
        afterHold.clear();
        waiting.forEach(Runnable::run);
    }

    /**
     * EDT. A secret edit's file write did not happen, so nothing was
     * removed from the keychain; this says so, and names the secrets whose
     * values are therefore still there (the ones the edit removed, renamed
     * or made plain) and the ones it gave a value, which the keychain
     * holds whatever became of the file; or, for an environment the file
     * has no id for, the ones whose values were NOT kept ({@code notKept}).
     */
    private void secretsNotWritten(Written outcome, java.util.List<String> kept, java.util.List<String> set,
            java.util.List<String> notKept) {
        if (outcome == Written.REFUSED && kept.isEmpty() && set.isEmpty() && notKept.isEmpty()) {
            return; // writeRefused has said the edit was not written, and nothing else is true
        }
        StringBuilder text = new StringBuilder(outcome == Written.REFUSED
                ? Bundle.ApiClientTopComponent_secretsFileRefused(WorkspaceIO.FILENAME)
                : Bundle.ApiClientTopComponent_secretsFileFailed(WorkspaceIO.FILENAME));
        if (!notKept.isEmpty()) {
            text.append(' ').append(Bundle.ApiClientTopComponent_secretsNotKept(String.join(", ", notKept)));
        }
        if (!kept.isEmpty()) {
            text.append(' ').append(Bundle.ApiClientTopComponent_secretsStillThere(String.join(", ", kept)));
        }
        if (!set.isEmpty()) {
            text.append(' ').append(Bundle.ApiClientTopComponent_secretsStoredAnyway(String.join(", ", set)));
        }
        verdict(text.toString(), FAIL_RED);
        secretNotice.accept(Bundle.ApiClientTopComponent_cannotSave(), text.toString());
    }

    /** A notification that stays until read; a field so a headless test can see it. */
    java.util.function.BiConsumer<String, String> secretNotice = (title, detail) -> balloon(title, detail, false, null);

    /**
     * Test seam, never the EDT: returns when every secret edit made so far
     * has finished all three of its steps.
     */
    void awaitSecrets() {
        if (SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("the keychain lane needs the event thread to finish");
        }
        awaitKeychain();
    }

    /** Off the EDT: behind every keychain task queued so far. False when the wait ran out. */
    private static boolean awaitKeychain() {
        try {
            return KEYCHAIN.post(() -> { }).waitFinished((WRITE_WAIT_SECONDS + 5) * 1000L);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * EDT. Why a read-only workspace takes no change to a secret variable,
     * said before anything is dropped. A secret's NAME is kept in the file
     * that cannot be written here, so a value stored now would belong to a
     * name that exists nowhere; a review measured the old behaviour (the
     * keychain call was skipped without a word, the import report said
     * "stored", and Send went out with the old value).
     */
    private void refuseSecretsReadOnly(String text) {
        verdict(text, FAIL_RED);
        secretNotice.accept(readOnlyText, text);
    }

    /** EDT. True, having said why, when this import would store a secret in a workspace that cannot be written. */
    private boolean refusedReadOnly(java.util.List<String> importedSecrets) {
        if (!workspaceReadOnly || importedSecrets.isEmpty()) {
            return false;
        }
        refuseSecretsReadOnly(Bundle.ApiClientTopComponent_importReadOnly(
                WorkspaceIO.FILENAME, String.join(", ", importedSecrets)));
        return true;
    }

    /** Shows the import report; a field so a headless test can stand in for the dialog. */
    java.util.function.BiConsumer<String, java.util.List<String>> reportDialog = ImportReport::show;

    /** EDT. The environment selector, from the model: every environment, the active one chosen. */
    private void rebuildEnvironments() {
        withLoading(() -> {
            DefaultComboBoxModel<String> envs = new DefaultComboBoxModel<>();
            workspace.environments.forEach(env -> envs.addElement(env.name));
            envCombo.setModel(envs);
            if (workspace.active() != null) {
                envCombo.setSelectedItem(workspace.activeEnvironment);
            }
        });
    }

    /** Import a Postman Collection v2.x export as a whole collection. */
    private void importPostman() {
        java.io.File file = new org.openide.filesystems.FileChooserBuilder(
                ApiClientTopComponent.class)
                .setTitle(Bundle.ApiClientTopComponent_importPostmanTitle())
                .setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                        Bundle.ApiClientTopComponent_postmanFilesFilter(), "json", "postman_collection"))
                .showOpenDialog();
        if (file == null) {
            return;
        }
        RP.post(() -> {
            org.nmox.studio.apiclient.api.PostmanCodec.Imported got;
            try {
                got = org.nmox.studio.apiclient.api.PostmanCodec.parse(
                        java.nio.file.Files.readString(file.toPath()));
            } catch (java.io.IOException | IllegalArgumentException ex) {
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.DialogDisplayer.getDefault().notify(
                                new org.openide.NotifyDescriptor.Message(org.nmox.studio.core.util.PlainDialogs.plain(ex.getMessage(), Bundle.ApiClientTopComponent_messageA11y()),
                                        org.openide.NotifyDescriptor.ERROR_MESSAGE)));
                return;
            }
            java.awt.EventQueue.invokeLater(() -> applyCollectionImport(got.name(), got.requests(),
                    got.variables(), got.secrets(), got.notes(), false));
        });
    }

    /**
     * Export the selected collection as a .http file — the other half
     * of the v1.166.0 import. Auth never leaves the keychain; the file
     * says so per request.
     */
    private void exportHttp() {
        Collection c = selectedCollection();
        if (c == null || c.requests.isEmpty()) {
            status(Bundle.ApiClientTopComponent_nothingToExport());
            return;
        }
        java.io.File file = new org.openide.filesystems.FileChooserBuilder(
                ApiClientTopComponent.class)
                .setTitle(Bundle.ApiClientTopComponent_exportHttpTitle(c.name))
                .setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                        Bundle.ApiClientTopComponent_httpExportFilesFilter(), "http", "rest"))
                .showSaveDialog();
        if (file == null) {
            return;
        }
        java.io.File target = file.getName().contains(".") ? file
                : new java.io.File(file.getParentFile(), file.getName() + ".http");
        String text = org.nmox.studio.apiclient.api.HttpFileCodec.render(c);
        int n = c.requests.size();
        RP.post(() -> {
            try {
                java.nio.file.Files.writeString(target.toPath(), text);
            } catch (java.io.IOException ex) {
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.DialogDisplayer.getDefault().notify(
                                new org.openide.NotifyDescriptor.Message(org.nmox.studio.core.util.PlainDialogs.plain(ex.getMessage(), Bundle.ApiClientTopComponent_messageA11y()),
                                        org.openide.NotifyDescriptor.ERROR_MESSAGE)));
                return;
            }
            java.awt.EventQueue.invokeLater(() -> status(
                    Bundle.ApiClientTopComponent_exported(n, target.getName())));
        });
    }

    /**
     * Import a Postman environment into an API Studio environment. A value
     * Postman marks secret, or whose name says credential, becomes a secret
     * variable: the name in .nmoxapi.json, the value in the keychain
     * (it used to be left out, or imported as plain text and named).
     * Same-name merges never clobber what is already set, secret or plain.
     */
    private void importPostmanEnv() {
        java.io.File file = new org.openide.filesystems.FileChooserBuilder(
                ApiClientTopComponent.class)
                .setTitle(Bundle.ApiClientTopComponent_importPostmanEnvTitle())
                .setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                        Bundle.ApiClientTopComponent_postmanEnvFilesFilter(), "json", "postman_environment"))
                .showOpenDialog();
        if (file == null) {
            return;
        }
        RP.post(() -> {
            org.nmox.studio.apiclient.api.PostmanCodec.ImportedEnvironment got;
            try {
                got = org.nmox.studio.apiclient.api.PostmanCodec.parseEnvironment(
                        java.nio.file.Files.readString(file.toPath()));
            } catch (java.io.IOException | IllegalArgumentException ex) {
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.DialogDisplayer.getDefault().notify(
                                new org.openide.NotifyDescriptor.Message(org.nmox.studio.core.util.PlainDialogs.plain(ex.getMessage(), Bundle.ApiClientTopComponent_messageA11y()),
                                        org.openide.NotifyDescriptor.ERROR_MESSAGE)));
                return;
            }
            java.awt.EventQueue.invokeLater(() -> applyEnvironmentImport(got));
        });
    }

    /** Import an Insomnia v4 export as a whole collection. */
    private void importInsomnia() {
        java.io.File file = new org.openide.filesystems.FileChooserBuilder(
                ApiClientTopComponent.class)
                .setTitle(Bundle.ApiClientTopComponent_importInsomniaTitle())
                .setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                        Bundle.ApiClientTopComponent_insomniaFilesFilter(), "json"))
                .showOpenDialog();
        if (file == null) {
            return;
        }
        RP.post(() -> {
            org.nmox.studio.apiclient.api.InsomniaCodec.Imported got;
            try {
                got = org.nmox.studio.apiclient.api.InsomniaCodec.parse(
                        java.nio.file.Files.readString(file.toPath()));
            } catch (java.io.IOException | IllegalArgumentException ex) {
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.DialogDisplayer.getDefault().notify(
                                new org.openide.NotifyDescriptor.Message(org.nmox.studio.core.util.PlainDialogs.plain(ex.getMessage(), Bundle.ApiClientTopComponent_messageA11y()),
                                        org.openide.NotifyDescriptor.ERROR_MESSAGE)));
                return;
            }
            java.awt.EventQueue.invokeLater(() -> applyCollectionImport(got.name(), got.requests(),
                    got.variables(), got.secrets(), got.notes(), false));
        });
    }

    /** Import a browser HAR capture — the Network tab becomes requests. */
    private void importHar() {
        java.io.File file = new org.openide.filesystems.FileChooserBuilder(
                ApiClientTopComponent.class)
                .setTitle(Bundle.ApiClientTopComponent_importHarTitle())
                .setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                        Bundle.ApiClientTopComponent_harFilesFilter(), "har", "json"))
                .showOpenDialog();
        if (file == null) {
            return;
        }
        RP.post(() -> {
            org.nmox.studio.apiclient.api.HarCodec.Imported got;
            try {
                got = org.nmox.studio.apiclient.api.HarCodec.parse(
                        java.nio.file.Files.readString(file.toPath()));
            } catch (java.io.IOException | IllegalArgumentException ex) {
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.DialogDisplayer.getDefault().notify(
                                new org.openide.NotifyDescriptor.Message(org.nmox.studio.core.util.PlainDialogs.plain(ex.getMessage(), Bundle.ApiClientTopComponent_messageA11y()),
                                        org.openide.NotifyDescriptor.ERROR_MESSAGE)));
                return;
            }
            java.awt.EventQueue.invokeLater(() -> applyHarImport(file, got));
        });
    }

    /**
     * EDT. An imported environment is the one the user came for: it is
     * selected, and the selector is rebuilt so it can be seen at all (it
     * never was — a new environment stayed unpickable until the workspace
     * was reloaded).
     */
    void applyEnvironmentImport(org.nmox.studio.apiclient.api.PostmanCodec.ImportedEnvironment got) {
        if (secretHold > 0) {
            afterHold.add(() -> applyEnvironmentImport(got));
            return;
        }
        if (refusedReadOnly(org.nmox.studio.apiclient.api.ImportMerge.secretNames(got.values(), got.secrets()))) {
            return;
        }
        org.nmox.studio.apiclient.api.ImportMerge.Outcome merged =
                org.nmox.studio.apiclient.api.ImportMerge.environment(workspace, got.name(), got.values(),
                        got.secrets());
        rebuildEnvironments();
        commitSecrets(merged.target(), merged.ops());
        String summary = (merged.created()
                ? Bundle.ApiClientTopComponent_createdEnvironment(merged.target().name, merged.added())
                : Bundle.ApiClientTopComponent_updatedEnvironment(merged.target().name, merged.added())) + ".";
        java.util.List<String> notes = new java.util.ArrayList<>(merged.notes());
        notes.addAll(got.notes());
        reportImport(summary, notes);
    }

    /** EDT. A capture has no variables and names itself after its file. */
    private void applyHarImport(java.io.File file, org.nmox.studio.apiclient.api.HarCodec.Imported got) {
        Collection c = new Collection();
        c.name = file.getName();
        c.requests.addAll(got.requests());
        workspace.collections.add(c);
        rebuildTree();
        current = c.requests.get(0);
        restoreSelection();
        noteHomes(c.requests);
        touch();
        reportImport(Bundle.ApiClientTopComponent_importedFromCapture(c.requests.size()) + ".", got.notes());
    }

    /** Paste a curl command, get a saved request — the reverse of Copy curl. */
    private void importCurl() {
        javax.swing.JTextArea area = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new javax.swing.JTextArea(8, 60));
        area.setLineWrap(true);
        javax.swing.JPanel panel = new javax.swing.JPanel(new BorderLayout(0, 6));
        panel.add(new JLabel(Bundle.ApiClientTopComponent_pasteCurl()), BorderLayout.NORTH);
        panel.add(new JScrollPane(area), BorderLayout.CENTER);
        org.openide.DialogDescriptor dd = new org.openide.DialogDescriptor(
                panel, Bundle.ApiClientTopComponent_importCurlTitle());
        if (org.openide.DialogDisplayer.getDefault().notify(dd)
                != org.openide.DialogDescriptor.OK_OPTION) {
            return;
        }
        org.nmox.studio.apiclient.api.CurlCodec.Imported got;
        try {
            got = org.nmox.studio.apiclient.api.CurlCodec.parse(area.getText());
        } catch (IllegalArgumentException ex) {
            org.openide.DialogDisplayer.getDefault().notify(
                    new org.openide.NotifyDescriptor.Message(
                            org.nmox.studio.core.util.PlainDialogs.plain(ex.getMessage(), Bundle.ApiClientTopComponent_messageA11y()), org.openide.NotifyDescriptor.ERROR_MESSAGE));
            return;
        }
        Collection c = selectedCollection();
        if (c == null) {
            if (workspace.collections.isEmpty()) {
                addCollection();
            }
            c = workspace.collections.get(workspace.collections.size() - 1);
        }
        c.requests.add(got.request());
        rebuildTree();
        current = got.request();
        restoreSelection();
        noteHomes(List.of(got.request()));
        touch();
        reportImport(Bundle.ApiClientTopComponent_importedRequest(got.request().name), got.notes());
    }

    // ---- left: collections tree ----

    private JPanel buildTree() {
        JPanel panel = new JPanel(new BorderLayout());
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        tree.setRootVisible(false);
        tree.addTreeSelectionListener(e -> onTreeSelect());
        // Delete also lives where the platform puts it: the context menu
        // and the Delete key — reachable regardless of panel geometry
        javax.swing.JPopupMenu treeMenu = new javax.swing.JPopupMenu();
        javax.swing.JMenuItem runItem = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_runCollection());
        runItem.addActionListener(e -> runSelected());
        treeMenu.add(runItem);
        treeMenu.addSeparator();
        javax.swing.JMenuItem duplicateItem = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_duplicate());
        duplicateItem.addActionListener(e -> duplicateSelected());
        treeMenu.add(duplicateItem);
        javax.swing.JMenuItem renameItem = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_rename());
        renameItem.addActionListener(e -> renameSelected());
        treeMenu.add(renameItem);
        treeMenu.addSeparator();
        javax.swing.JMenuItem deleteItem = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_delete());
        deleteItem.addActionListener(e -> deleteSelected());
        treeMenu.add(deleteItem);
        // Duplicate/Rename/Delete read the tree SELECTION; a right-click
        // must therefore select what it hit first — a request delete has
        // no confirm and wipes the keychain token, so acting on a stale
        // selection is silent data loss (v1.270.0 arc review)
        org.nmox.studio.core.util.Popups.selectOnTrigger(tree);
        tree.setComponentPopupMenu(treeMenu);
        tree.getInputMap().put(javax.swing.KeyStroke.getKeyStroke("DELETE"), "nmox-delete");
        tree.getInputMap().put(javax.swing.KeyStroke.getKeyStroke("BACK_SPACE"), "nmox-delete");
        tree.getActionMap().put("nmox-delete", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                deleteSelected();
            }
        });
        // ⌘D / Ctrl+D duplicates — the Postman muscle memory, scoped to
        // the tree so it can't shadow an editor binding elsewhere
        tree.getInputMap().put(javax.swing.KeyStroke.getKeyStroke(
                java.awt.event.KeyEvent.VK_D,
                menuMask()),
                "nmox-duplicate");
        tree.getActionMap().put("nmox-duplicate", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                duplicateSelected();
            }
        });
        panel.add(new JScrollPane(tree), BorderLayout.CENTER);

        // a 2x2 grid, not a JToolBar: a toolbar clips without a chevron,
        // and four buttons cannot fit one row at minimum panel width no
        // matter the margins — the v1.167.0/v1.182.0 "Dele" class, closed
        // structurally. Every button is visible at every width.
        JPanel tools = new JPanel(new java.awt.GridLayout(2, 2, 2, 2));
        // a button too: a context menu is out of reach without a mouse, and
        // the chord beside Send's (⇧⌘Enter) is the platform's Show Editor Only
        JButton runBtn = new JButton(Bundle.ApiClientTopComponent_runCollection());
        runBtn.addActionListener(e -> runSelected());
        JButton addCol = new JButton(Bundle.ApiClientTopComponent_addCollection());
        addCol.addActionListener(e -> addCollection());
        JButton addReq = new JButton(Bundle.ApiClientTopComponent_addRequest());
        addReq.addActionListener(e -> addRequest());
        // one Import… menu button: two separate buttons overflowed the
        // toolbar at the default panel width and silently hid Delete
        // (2026-07-26 gauntlet find — a JToolBar clips without a chevron)
        JButton importBtn = new JButton(Bundle.ApiClientTopComponent_importButton());
        importBtn.setToolTipText(Bundle.ApiClientTopComponent_importButtonTooltip());
        importBtn.addActionListener(e -> {
            // the library scan is file IO — off the EDT (v1.33.1), menu on
            // the callback, button disabled until it shows so two fast
            // clicks cannot stack two popups (the v1.296.0 review find,
            // applied here on day one instead of re-learned)
            importBtn.setEnabled(false);
            RP.post(() -> {
                java.util.List<org.nmox.studio.apiclient.api.HttpLibrary.Entry> library =
                        org.nmox.studio.apiclient.api.HttpLibrary.list();
                java.awt.EventQueue.invokeLater(() -> {
                    importBtn.setEnabled(true);
                    showImportMenu(importBtn, library);
                });
            });
        });
        // (menu construction lives in showImportMenu so the library scan can
        // feed it from off the EDT)
        JButton del = new JButton(Bundle.ApiClientTopComponent_delete());
        del.addActionListener(e -> deleteSelected());
        tools.add(addCol);
        tools.add(addReq);
        tools.add(importBtn);
        tools.add(del);
        JPanel south = new JPanel(new BorderLayout(2, 2));
        south.add(runBtn, BorderLayout.NORTH);
        south.add(tools, BorderLayout.CENTER);
        panel.add(south, BorderLayout.SOUTH);

        // v1.197.0: the left panel is tabbed — Collections | History.
        // History is the DB Studio parity request: every send leaves a
        // findable row (authored model only; see SendHistory's law).
        javax.swing.JTabbedPane leftTabs = new javax.swing.JTabbedPane();
        leftTabs.addTab(Bundle.ApiClientTopComponent_collections(), panel);
        leftTabs.addTab(Bundle.ApiClientTopComponent_history(), buildHistoryPanel());
        leftTabs.addTab(Bundle.ApiClientTopComponent_session(), session);
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.add(leftTabs, BorderLayout.CENTER);
        return wrapper;
    }

    // ---- left panel: send history (v1.197.0) ----

    private JPanel buildHistoryPanel() {
        // the row shows the sent METHOD and URL, and a request imported from
        // Postman/HAR/OpenAPI carries an external URL — keep markup literal
        // so a crafted one can't make the IDE fetch it at paint time
        // (the v1.208.0 class; v1.311.0 extends the sweep to cell renderers)
        historyList.setCellRenderer(org.nmox.studio.core.util.PlainTables.plain(
                new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list,
                    Object value, int index, boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, focus);
                if (value instanceof org.nmox.studio.apiclient.model.SendHistory.Entry e) {
                    String when = org.nmox.studio.core.util.Clocks.display(e.timestamp);
                    String outcome = e.status == 0 ? Bundle.ApiClientTopComponent_historyFailed() : String.valueOf(e.status);
                    // LRM first: a method and URL read left to right, and an
                    // Arabic clock (`2:14 م`) would otherwise set the row's
                    // paragraph direction, as it did in DB Studio's history
                    setText("‎" + when + "  " + e.method + " " + e.url
                            + "  → " + outcome
                            + (e.durationMs > 0 ? " " + Bundle.ApiClientTopComponent_historyMillis(e.durationMs) : ""));
                }
                return this;
            }
        }));
        historyList.setToolTipText(Bundle.ApiClientTopComponent_historyTooltip());
        historyList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) {
                    restoreFromHistory(historyList.getSelectedValue());
                }
            }
        });
        javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
        javax.swing.JMenuItem restore = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_restoreAsRequest());
        restore.addActionListener(e -> restoreFromHistory(historyList.getSelectedValue()));
        menu.add(restore);
        javax.swing.JMenuItem clear = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_clearHistory());
        clear.addActionListener(e -> clearHistory());
        menu.add(clear);
        org.nmox.studio.core.util.Popups.selectOnTrigger(historyList);
        historyList.setComponentPopupMenu(menu);

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(new JScrollPane(historyList), BorderLayout.CENTER);
        return panel;
    }

    /** EDT. Repopulates the list from the workspace, newest first. */
    private void refreshHistory() {
        historyModel.clear();
        for (org.nmox.studio.apiclient.model.SendHistory.Entry e : workspace.history) {
            historyModel.addElement(e);
        }
    }

    /** EDT. Records the SENT request (not whatever is selected now). */
    private void recordHistory(Request sent, int status, long durationMs) {
        org.nmox.studio.apiclient.model.SendHistory.record(workspace.history,
                org.nmox.studio.apiclient.model.SendHistory.of(
                        System.currentTimeMillis(), sent, status, durationMs));
        refreshHistory();
        // a Send used to rewrite the committed .nmoxapi.json (3.4): the
        // history is this person's, so it goes to their own state only
        savePersonal();
    }

    private void restoreFromHistory(org.nmox.studio.apiclient.model.SendHistory.Entry entry) {
        if (entry == null) {
            return;
        }
        if (workspace.collections.isEmpty()) {
            workspace.collections.add(new Collection());
        }
        Collection target = selectedCollection() != null
                ? selectedCollection() : workspace.collections.get(0);
        Request restored = org.nmox.studio.apiclient.model.SendHistory.restore(entry);
        target.requests.add(restored);
        rebuildTree();
        selectRequest(target.name, restored.name);
        touch();
        org.openide.awt.StatusDisplayer.getDefault().setStatusText(
                org.nmox.studio.core.util.PlainStatus.text(entry.authType == AuthType.NONE
                ? Bundle.ApiClientTopComponent_restored()
                : Bundle.ApiClientTopComponent_restoredReenterAuth()));
    }

    private void clearHistory() {
        if (workspace.history.isEmpty()) {
            return;
        }
        // the v1.98.0 safe-default idiom: Enter must not destroy
        Object answer = org.openide.DialogDisplayer.getDefault().notify(
                new org.openide.NotifyDescriptor(
                        Bundle.ApiClientTopComponent_clearHistoryConfirm(workspace.history.size()),
                        Bundle.ApiClientTopComponent_clearHistory(),
                        org.openide.NotifyDescriptor.YES_NO_OPTION,
                        org.openide.NotifyDescriptor.QUESTION_MESSAGE,
                        null, org.openide.NotifyDescriptor.NO_OPTION));
        if (answer != org.openide.NotifyDescriptor.YES_OPTION) {
            return;
        }
        workspace.history.clear();
        refreshHistory();
        savePersonal();
    }

    // ---- center: request editor over response viewer ----

    private JSplitPane buildEditorAndResponse() {
        JPanel editor = new JPanel(new BorderLayout());
        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.LINE_AXIS));
        top.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        top.add(new JLabel(Bundle.ApiClientTopComponent_nameLabel()));
        nameField.getDocument().addDocumentListener(new SimpleDoc(() -> {
            if (!loading && current != null) {
                current.name = nameField.getText();
                // Repaint THIS node's label only. reload() + restoreSelection()
                // re-entered the tree's own selection listener -> onTreeSelect ->
                // bindRequest -> nameField.setText() while this very document was
                // mid-notification, which Swing answers with
                // IllegalStateException("Attempt to mutate in notification") — and
                // the aborted setText left the typed name SCRAMBLED (typing
                // "HN top stories" produced "N top storiesH": the first keystroke
                // reset the caret to 0, so every later character landed in front)
                // while the whole tree collapsed. Shipped broken since API Studio
                // itself (v1.19.0); found live against the Hacker News API.
                // nodeChanged fires only treeNodesChanged: the renderer repaints,
                // no selection event, no re-entry, expansion state preserved.
                repaintTreeLabel(current);
                touch();
            }
        }));
        top.add(nameField);
        editor.add(top, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab(Bundle.ApiClientTopComponent_params(), new JScrollPane(paramsTable));
        tabs.addTab(Bundle.ApiClientTopComponent_headers(), new JScrollPane(headersTable));
        bodyArea.setFont(MONO);
        bodyArea.getDocument().addDocumentListener(new SimpleDoc(() -> {
            if (!loading && current != null) {
                current.body = bodyArea.getText();
                touch();
            }
        }));
        tabs.addTab(Bundle.ApiClientTopComponent_body(), formPanel);
        tabs.addTab(Bundle.ApiClientTopComponent_auth(), buildAuthPanel());
        tabs.addTab(Bundle.ApiClientTopComponent_tests(), new JScrollPane(testsTable));
        tabs.addTab(Bundle.ApiClientTopComponent_keep(), null, new JScrollPane(keepTable),
                Bundle.ApiClientTopComponent_keepTip());
        editor.add(tabs, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, editor, buildResponsePanel());
        split.setDividerLocation(300);
        return split;
    }

    private JPanel buildAuthPanel() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.PAGE_AXIS));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JPanel row = new JPanel();
        row.setLayout(new BoxLayout(row, BoxLayout.LINE_AXIS));
        row.add(new JLabel(Bundle.ApiClientTopComponent_typeLabel()));
        authCombo.addActionListener(e -> {
            if (!loading && current != null) {
                current.authType = (AuthType) authCombo.getSelectedItem();
                touch();
                refreshTokenNote();
            }
        });
        row.add(authCombo);
        panel.add(row);
        panel.add(new JLabel(" "));
        panel.add(new JLabel(Bundle.ApiClientTopComponent_tokenLabel()));
        authField.getDocument().addDocumentListener(new SimpleDoc(() -> {
            if (!loading && current != null) {
                if (authField.getPassword().length > 0) {
                    emptied.remove(current);
                } else if (keptTokens.containsKey(current)) {
                    emptied.add(current);
                }
                current.authToken = new String(authField.getPassword());
                // typed value is the truth — a later lazy hydration must
                // not refill a deliberately cleared field from the keychain
                hydratedAuth.add(current);
                noteHomes(List.of(current));
                touch();
                if (blank(current.authToken)) {
                    refreshTokenNote(); // cleared: an older release's token would be used again, and the line says so
                } else {
                    showTokenNote(TokenNote.NONE); // a token typed here is the one that will be used
                }
            }
        }));
        panel.add(authField);
        tokenNote.setVisible(false);
        panel.add(tokenNote);
        panel.add(new JLabel(Bundle.ApiClientTopComponent_keychainNote()));
        panel.add(new JLabel(" "));
        JButton signIn = new JButton(Bundle.ApiClientTopComponent_signIn());
        signIn.setToolTipText(Bundle.ApiClientTopComponent_signInTip());
        signIn.addActionListener(e -> useSignIn());
        panel.add(signIn);
        for (java.awt.Component c : panel.getComponents()) {
            ((javax.swing.JComponent) c).setAlignmentX(0f); // one edge, the side reading starts from
        }
        return panel;
    }

    private JPanel buildResponsePanel() {
        JPanel panel = new JPanel(new BorderLayout());
        statusLabel.setFont(statusLabel.getFont().deriveFont(Font.BOLD));
        statusLabel.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        JPanel north = new JPanel(new BorderLayout());
        north.add(statusLabel, BorderLayout.CENTER);
        // KVASIR is a SOFT dependency (ledger 30): with no rack in the
        // platform the lookup misses and the button simply never appears
        if (org.nmox.studio.core.spi.KvasirAsk.find() != null) {
            explainButton.setToolTipText(Bundle.ApiClientTopComponent_explainTooltip());
            explainButton.setEnabled(false);
            explainButton.addActionListener(e -> explainResponse());
            north.add(explainButton, BorderLayout.LINE_END);
        }
        panel.add(north, BorderLayout.NORTH);
        JTabbedPane tabs = responseTabs;
        responseBody.setEditable(false);
        responseBody.setFont(MONO);
        tabs.addTab(Bundle.ApiClientTopComponent_body(), buildBodyTab());
        responseHeaders.setEditable(false);
        responseHeaders.setFont(MONO);
        tabs.addTab(Bundle.ApiClientTopComponent_headers(), new JScrollPane(responseHeaders));
        testResults.setLayout(new BoxLayout(testResults, BoxLayout.PAGE_AXIS));
        tabs.addTab(Bundle.ApiClientTopComponent_tests(), new JScrollPane(testResults));
        standardsPanel.setLayout(new BoxLayout(standardsPanel, BoxLayout.PAGE_AXIS));
        tabs.addTab(Bundle.ApiClientTopComponent_standards(), new JScrollPane(standardsPanel));
        panel.add(tabs, BorderLayout.CENTER);
        return panel;
    }

    // ---- response pack: find-in-body + save (v1.198.0) ----

    /** Body tab: the response text over a find bar with an honest count. */
    private JPanel buildBodyTab() {
        JPanel body = new JPanel(new BorderLayout());
        body.add(new JScrollPane(responseBody), BorderLayout.CENTER);

        JPanel bar = new JPanel(new BorderLayout(6, 0));
        bar.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        bar.add(new JLabel(Bundle.ApiClientTopComponent_findLabel()), BorderLayout.LINE_START);
        bar.add(responseFind, BorderLayout.CENTER);
        JPanel east = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.TRAILING, 6, 0));
        east.add(findCount);
        JButton saveBody = new JButton(Bundle.ApiClientTopComponent_saveBody());
        saveBody.setToolTipText(Bundle.ApiClientTopComponent_saveBodyTooltip());
        saveBody.addActionListener(e -> saveResponseBody());
        east.add(saveBody);
        bar.add(east, BorderLayout.LINE_END);
        body.add(bar, BorderLayout.SOUTH);

        responseFind.getDocument().addDocumentListener(new SimpleDoc(this::refindInBody));
        // Enter jumps to the next match (wrapping); Escape hands focus back
        responseFind.addActionListener(e -> jumpToNextMatch());
        responseFind.getInputMap().put(javax.swing.KeyStroke.getKeyStroke("ESCAPE"), "nmox-find-done");
        responseFind.getActionMap().put("nmox-find-done", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                responseBody.requestFocusInWindow();
            }
        });
        // ⌘F / Ctrl+F in the body focuses the find field — the muscle memory
        responseBody.getInputMap().put(javax.swing.KeyStroke.getKeyStroke(
                java.awt.event.KeyEvent.VK_F,
                menuMask()),
                "nmox-find-in-body");
        responseBody.getActionMap().put("nmox-find-in-body", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                responseFind.requestFocusInWindow();
                responseFind.selectAll();
            }
        });
        return body;
    }

    /** EDT. Re-highlights all matches and updates the count label. */
    private void refindInBody() {
        responseBody.getHighlighter().removeAllHighlights();
        String query = responseFind.getText();
        java.util.List<Integer> matches =
                ResponseSearch.matches(responseBody.getText(), query);
        for (int at : matches) {
            try {
                responseBody.getHighlighter().addHighlight(at, at + query.length(),
                        new javax.swing.text.DefaultHighlighter.DefaultHighlightPainter(
                                new Color(255, 200, 0, 120)));
            } catch (javax.swing.text.BadLocationException ex) {
                break; // text changed under us; the next refind heals it
            }
        }
        findCount.setText(PlainText.plain(query.isEmpty() ? " "
                : matches.size() >= ResponseSearch.MAX_MATCHES
                        ? Bundle.ApiClientTopComponent_matchesCapped(matches.size())
                        : Bundle.ApiClientTopComponent_matchCount(matches.size())));
    }

    private void jumpToNextMatch() {
        java.util.List<Integer> matches =
                ResponseSearch.matches(responseBody.getText(), responseFind.getText());
        int at = ResponseSearch.next(matches, responseBody.getCaretPosition());
        if (at >= 0) {
            responseBody.setCaretPosition(at);
            responseBody.moveCaretPosition(at + responseFind.getText().length());
            responseBody.requestFocusInWindow();
        }
    }

    /**
     * Saves the RAW body of the response on screen — lastResponse.body(),
     * never the pretty-printed display text — off the EDT. A truncated
     * capture (the 8 MB response cap) is said out loud, not hidden.
     */
    private void saveResponseBody() {
        ApiResponse toSave = lastResponse;
        if (toSave == null || !toSave.reached()) {
            org.openide.awt.StatusDisplayer.getDefault().setStatusText(
                    Bundle.ApiClientTopComponent_noResponseToSave());
            return;
        }
        java.io.File file = new org.openide.filesystems.FileChooserBuilder("api-response-save")
                .setTitle(Bundle.ApiClientTopComponent_saveBodyTitle())
                .setFilesOnly(true)
                .showSaveDialog();
        if (file == null) {
            return;
        }
        RP.post(() -> {
            try {
                java.nio.file.Files.write(file.toPath(),
                        toSave.body().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                String note = toSave.truncated()
                        ? Bundle.ApiClientTopComponent_savedTruncated()
                        : Bundle.ApiClientTopComponent_savedFile(file.getName());
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.awt.StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(note)));
            } catch (java.io.IOException ex) {
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.awt.StatusDisplayer.getDefault().setStatusText(
                                Bundle.ApiClientTopComponent_couldNotSave(ex.getMessage())));
            }
        });
    }

    // ---- sending ----

    /**
     * Sends the starter request for the documentation forge (v2.163.0).
     * API Studio's picture is a response — status, timing, headers, body —
     * and an unsent request shows none of it. The collection, request and
     * environment names are the PRODUCT's translations (v2.130.0), so this
     * takes no fixture content: it sends whatever this language's starter
     * workspace calls its one request.
     *
     * <p>Package-private and reached only from {@link DocsApi}, a
     * {@code DocsScene}; nothing but the forge looks one up.
     */
    void docsSendStarter() {
        if (workspace == null || workspace.collections.isEmpty()) {
            return;
        }
        Collection collection = workspace.collections.get(0);
        if (collection.requests.isEmpty()) {
            return;
        }
        selectRequest(collection.name, collection.requests.get(0).name);
        send();
    }

    /**
     * EDT. Runs the collection the selection is in, and with no selection
     * none: "the first one" is a fine place to add a request to and no
     * answer to "send everything". A right-click on empty space and every
     * Delete leave nothing selected, and a review saw a DELETE sent from a
     * collection the person was not in.
     */
    private void runSelected() {
        Collection c = tree.isSelectionEmpty() ? null : selectedCollection();
        if (c == null) {
            org.openide.awt.StatusDisplayer.getDefault().setStatusText(Bundle.ApiClientTopComponent_runSelectFirst());
        } else {
            runCollection(c);
        }
    }

    /** EDT. What is on the screen is what goes: a cell still being typed in counts as typed. */
    private void commitEdits() {
        for (JTable t : List.of(paramsTable, headersTable, testsTable, keepTable, formPanel.table)) {
            if (t.isEditing()) {
                t.getCellEditor().stopCellEditing();
            }
        }
    }

    private void send() {
        if (run != null) {
            run.stop(); // Cancel ends the whole run, not this request only
        }
        if (inFlight != null && !inFlight.isFinished()) {
            // the button reads "Cancel" — interrupt the running send
            // (the worker's failure path resets the UI); if it hadn't
            // started yet, nothing will run, so reset here
            if (inFlight.cancel()) {
                inFlight = null;
                sending = false;
                sendButton.setText(Bundle.ApiClientTopComponent_send());
                verdict(Bundle.ApiClientTopComponent_cancelled(), Color.GRAY);
                endRun();
            }
            return;
        }
        if (current == null || run != null) {
            return;
        }
        commitEdits();
        sendButton.setText(Bundle.ApiClientTopComponent_cancel());
        verdict(Bundle.ApiClientTopComponent_sending(), Color.GRAY);
        File from = boundDir();
        sending = true;
        Request live = current;
        dispatch(live, workspace.active(), new Landing() {
            /** False when the window shows another project by now: its strip and its history are not this send's. */
            private boolean stillHere(String name) {
                sending = false;
                if (java.util.Objects.equals(from, boundDir())) {
                    return true;
                }
                sendButton.setText(Bundle.ApiClientTopComponent_send());
                verdict(" ", Color.GRAY);
                org.openide.awt.StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(
                        Bundle.ApiClientTopComponent_sendLeft(name)));
                return false;
            }

            @Override
            public void refused(String why, boolean byThePerson) {
                if (!stillHere(live.name)) {
                    return;
                }
                sendButton.setText(Bundle.ApiClientTopComponent_send());
                verdict(why, FAIL_RED);
            }

            @Override
            public void waiting(String what) {
                if (sending && java.util.Objects.equals(from, boundDir())) {
                    verdict(what, Color.GRAY);
                }
            }

            @Override
            public void answered(Answer a) {
                if (!stillHere(a.sent().name)) {
                    return;
                }
                // the SENT request, not whatever is selected by now
                recordHistory(a.sent(), a.response().reached() ? a.response().status() : 0,
                        a.response().millis());
                showResponse(a.response(), a.results(), a.display(), a.sent(), a.followed());
                if (responseTabs.getSelectedComponent() == runPanel) {
                    responseTabs.setSelectedIndex(0); // fix a row's request, Send: the answer is what was asked for
                }
                lastDisclosable = a.disclosable();
                if (a.notFollowed() != null) {
                    verdict(a.notFollowed(), Color.GRAY);
                }
            }

            @Override
            public void broke(Request sent, String message) {
                if (!stillHere(sent.name)) {
                    return;
                }
                recordHistory(sent, 0, 0);
                sendButton.setText(Bundle.ApiClientTopComponent_send());
                verdict(message, FAIL_RED);
            }
        });
    }

    /** What one send came back with, made ready for the window off the EDT. */
    private record Answer(Request sent, ApiResponse response, List<TestRunner.Result> results, String display,
            String followed, org.nmox.studio.apiclient.api.SecretRedaction.Disclosable disclosable, String notFollowed) {
    }

    /** Where a send's end is told: one of these, once, on the EDT, unless it was cancelled before it began. */
    private interface Landing {

        /** Nothing was sent. @param byThePerson they were asked, and said no */
        void refused(String why, boolean byThePerson);

        void answered(Answer answer);

        /** Not sent yet, and why: somebody is signing in in the browser. */
        void waiting(String what);

        /** The send itself failed, in a way it does not know. */
        void broke(Request sent, String message);
    }

    /**
     * EDT. Sends every request of a collection, one after the other, each
     * through {@link #dispatch}: whatever would stop or ask about a single
     * send does so here too.
     */
    void runCollection(Collection collection) {
        if (collection == null) {
            return;
        }
        // `sending` and not the task: a finished task's answer may still be on its way here
        if (run != null || sending) {
            org.openide.awt.StatusDisplayer.getDefault().setStatusText(Bundle.ApiClientTopComponent_runBusy());
            return;
        }
        if (collection.requests.isEmpty()) {
            verdict(Bundle.ApiClientTopComponent_runEmpty(collection.name), Color.GRAY);
            return;
        }
        commitEdits();
        run = new org.nmox.studio.apiclient.api.CollectionRun(workspace, collection);
        runPanel.show(List.of());
        if (responseTabs.indexOfComponent(runPanel) < 0) {
            responseTabs.addTab(Bundle.ApiClientTopComponent_runTab(), runPanel);
        }
        responseTabs.setSelectedComponent(runPanel);
        sendButton.setText(Bundle.ApiClientTopComponent_cancel());
        runNext();
    }

    private void runNext() {
        org.nmox.studio.apiclient.api.CollectionRun mine = run;
        Request live = mine.next();
        runPanel.show(mine.rows());
        if (live == null) {
            endRun();
            return;
        }
        verdict(Bundle.ApiClientTopComponent_runAt(mine.rows().size() + 1, mine.total(), live.name), Color.GRAY);
        asking = live.name;
        File from = boundDir();
        dispatch(live, mine.environment(), new Landing() {
            @Override
            public void refused(String why, boolean byThePerson) {
                goOn(() -> {
                    mine.refused(live, why);
                    if (byThePerson) {
                        // the next request would very likely ask the same: no means no more
                        mine.stop();
                    }
                });
            }

            @Override
            public void waiting(String what) {
                if (run == mine) {
                    verdict(what, Color.GRAY);
                }
            }

            @Override
            public void answered(Answer a) {
                remember(a.sent(), a.response().reached() ? a.response().status() : 0, a.response().millis());
                goOn(() -> mine.answered(live, a.response(), a.results(), a.notFollowed()));
            }

            @Override
            public void broke(Request sent, String message) {
                remember(sent, 0, 0);
                goOn(() -> mine.answered(live, ApiResponse.failure(0, message), List.of(), null));
            }

            /** What went out is in this project's history, whether or not the run is still there to hear of it. */
            private void remember(Request sent, int status, long millis) {
                if (java.util.Objects.equals(from, boundDir())) {
                    recordHistory(sent, status, millis);
                }
            }

            private void goOn(Runnable told) {
                if (run == mine) { // else the window has moved on to another workspace
                    told.run();
                    runNext();
                }
            }
        });
    }

    /** EDT. The run is over: says how it went. Its rows stay until the next one. */
    private void endRun() {
        org.nmox.studio.apiclient.api.CollectionRun over = run;
        if (over == null) {
            return;
        }
        run = null;
        runPanel.show(over.rows());
        sendButton.setText(Bundle.ApiClientTopComponent_send());
        verdict(over.cutShort()
                ? Bundle.ApiClientTopComponent_runStopped(over.name(), over.sent(), over.total(), over.passed())
                : Bundle.ApiClientTopComponent_runDone(over.name(), over.passed(), over.total()),
                over.passed() == over.total() ? OK_GREEN : FAIL_RED);
    }

    /** EDT. Results belong to the workspace they were made in; a run under way ends with it. */
    private void dropRun() {
        responseTabs.remove(runPanel);
        runPanel.show(List.of());
        if (run == null) {
            return;
        }
        String name = run.name();
        abandonRun();
        sendButton.setText(Bundle.ApiClientTopComponent_send());
        org.openide.awt.StatusDisplayer.getDefault().setStatusText(
                org.nmox.studio.core.util.PlainStatus.text(Bundle.ApiClientTopComponent_runDropped(name)));
    }

    /**
     * EDT. Nothing more of the run is sent, and what is out lands nowhere.
     * The task is let go of as well: a worker that a keychain prompt holds
     * does not hear the cancel, and the next Send must be a send.
     */
    private void abandonRun() {
        run.stop();
        run = null;
        if (inFlight != null) {
            inFlight.cancel();
            inFlight = null;
        }
    }

    /**
     * EDT. The window that asked is closed, or shows another project: nobody
     * is waiting for this sign-in here, so its answer is not listened for
     * any more and no code is sent.
     */
    private void leaveSignIn() {
        if (signsInNow && inFlight != null && !inFlight.isFinished() && inFlight.cancel()) {
            // it had not begun, and says nothing itself
            inFlight = null;
            sending = false;
            sendButton.setText(Bundle.ApiClientTopComponent_send());
            verdict(Bundle.ApiClientTopComponent_cancelled(), Color.GRAY);
        }
    }

    /** EDT. Goes to a request, if the workspace still has it. */
    void showInTree(Request request) {
        DefaultMutableTreeNode node = findNode(request);
        if (node == null) {
            org.openide.awt.StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(
                    Bundle.ApiClientTopComponent_runRequestGone(request.name)));
        }
        if (node != null) {
            TreePath path = new TreePath(node.getPath());
            tree.setSelectionPath(path);
            tree.scrollPathToVisible(path);
        }
    }

    /**
     * EDT. Sends one request, filled in from this environment, and tells
     * the landing how it ended. Every send there is goes through here.
     */
    private void dispatch(Request live, Environment environment, Landing landing) {
        // The model is EDT-confined, so the worker gets a COPY of the plain
        // variables and the secrets' names. The secrets' values are read
        // there, from the keychain, for this one send (SecretVariables):
        // they never enter the model, which is why the file, the history
        // and the copies cannot hold them.
        String environmentId = environment == null ? "" : environment.id;
        KeptValues kept = session.kept();
        // the values as they are now, and who would give the ones that are not there yet
        Map<String, KeptValues.One> have = kept.of(environmentId);
        Map<String, String> keepers = KeptValues.keepers(workspace, live);
        org.nmox.studio.apiclient.api.SecretVariables.Snapshot snapshot =
                org.nmox.studio.apiclient.api.SecretVariables.Snapshot.of(boundDir(), environment)
                        .keeping(have.keySet());
        // ONE copy of the request, taken here on the EDT. The worker asks
        // about, resolves and dials this copy and nothing else: it used to
        // hold the model's own object, which the EDT goes on editing, so
        // the URL asked about and the URL dialled were two reads of it.
        // A sign-in is written out here as the form it is, so every question
        // and rule below reads what will go out.
        Request request = org.nmox.studio.apiclient.api.OAuth.asSent(Request.snapshot(live));
        java.util.Set<org.nmox.studio.apiclient.api.OAuth.Ask> agreedSignIns = session.signIns();
        signsInNow = org.nmox.studio.apiclient.api.OAuth.opensBrowser(request);
        // the file's request ids: what says whether this folder still holds
        // the project this machine knew here (SecretLedger.takenOver)
        java.util.List<String> fileIds = requestIds(workspace);
        // A token typed a moment ago is stored BEFORE the question, not by
        // the debounce after it: what the ledger remembers is about the
        // value in the keychain, and the question must be about this one.
        // One that a save already put on the lane is waited for as well.
        TokenPush push = workspaceReadOnly ? null : tokenPush(live);
        java.util.concurrent.CompletableFuture<Boolean> inItsSlot = new java.util.concurrent.CompletableFuture<>();
        if (blank(request.authToken) && push == null) {
            inItsSlot.complete(true);
        } else {
            SAVES.save(() -> {
                try {
                    if (push != null) {
                        push(snapshot.workspaceDir(), push);
                    }
                } finally {
                    // false: a workspace that is read-only here, a keychain that did not keep it, a ledger
                    // that cannot be written. Then it is not the token the ledger knows this request by
                    inItsSlot.complete(blank(request.authToken)
                            || request.authToken.equals(keptTokens.get(live)));
                }
            });
        }
        String home = blank(live.authToken) ? null : homeOf(live);
        // this project's, to the end of this send, wherever the window goes meanwhile
        org.nmox.studio.apiclient.api.CookieJar jar = session.jar();
        inFlight = SEND_RP.post(() -> {
            boolean delivered = false;
            boolean[] saidNo = new boolean[1];
            SecretHosts.Asker door = ask -> {
                SecretHosts.Answer answer = askHost(ask);
                saidNo[0] = answer == SecretHosts.Answer.DONT;
                return answer;
            };
            String failure = Bundle.ApiClientTopComponent_unexpectedError();
            org.nmox.studio.apiclient.api.SecretVariables.Resolved resolved =
                    org.nmox.studio.apiclient.api.SecretVariables.Resolved.plain(snapshot.plain());
            org.nmox.studio.apiclient.api.SecretRedaction redaction = resolved.redaction(request);
            try {
                File dir = snapshot.workspaceDir();
                // Every refusal that needs no secret's value comes first, so
                // nothing is read from the keychain for a send that is going
                // to be refused anyway. First of all: a URL that is not http
                // or https, which no question should offer to send to.
                String refused = new SecretHosts(snapshot, request,
                        org.nmox.studio.apiclient.api.SecretVariables.named(request, snapshot.secrets()))
                        .schemeRefusal();
                if (refused == null && request.foreignAuthType != null) {
                    refused = credentialRefusal(request);
                }
                org.nmox.studio.apiclient.api.FormFiles.Found files =
                        org.nmox.studio.apiclient.api.FormFiles.find(request, dir);
                if (refused == null) {
                    refused = files.refusal();
                }
                boolean needsToken = request.authType == AuthType.BEARER || request.authType == AuthType.BASIC;
                boolean slotHasIt = false;
                if (refused == null && needsToken) {
                    try {
                        slotHasIt = inItsSlot.get();
                    } catch (InterruptedException cancelled) {
                        // Cancel, while the keychain was being asked: nothing was dialled, and nothing is now
                        Thread.currentThread().interrupt();
                        refused = Bundle.ApiClientTopComponent_cancelled();
                    } catch (java.util.concurrent.ExecutionException broken) {
                        slotHasIt = false; // asked about as a token that is in no slot
                    }
                }
                boolean looked = hydratedAuth.contains(live);
                if (refused == null && needsToken && blank(request.authToken)) {
                    // this workspace folder's own slot for the request: the
                    // read that showing the request makes, made here for one
                    // that was sent before it was shown. Its text is known
                    // BEFORE the question, so a {{variable}} it names is
                    // asked about like any other.
                    request.authToken = hydrateAuthNow(live, dir);
                    if (looked && blank(request.authToken) && notGiven(live, dir)) {
                        // the keychain was asked before and gave nothing,
                        // though this folder has one: the person was told
                        // to unlock it and press Send, so it is asked again,
                        // once per press
                        hydratedAuth.remove(live);
                        request.authToken = hydrateAuthNow(live, dir);
                    }
                    SwingUtilities.invokeLater(() -> {
                        if (current == live) {
                            if (!String.valueOf(live.authToken).contentEquals(
                                    java.nio.CharBuffer.wrap(authField.getPassword()))) {
                                withLoading(() -> authField.setText(live.authToken));
                            }
                            refreshTokenNote();
                        }
                    });
                }
                boolean held = needsToken && !blank(request.authToken);
                // the Auth tab's credential is a secret too (SecretHosts)
                SecretHosts.Saved saved = !held ? SecretHosts.Saved.NONE
                        : SecretHosts.onlyReferences(request.authToken) ? SecretHosts.Saved.NONE
                        : slotHasIt ? SecretHosts.Saved.HERE : SecretHosts.Saved.TYPED;
                if (refused == null && needsToken && !held) {
                    // Nothing typed and nothing in this workspace's slot. Is
                    // there one an older release kept under the bare id? A
                    // yes or a no, not the token. No means nothing is saved
                    // anywhere, and that is said before any question: a
                    // review was asked to approve a host for a token that
                    // did not exist.
                    if (olderTokenWaits(dir, request.id)) {
                        saved = SecretHosts.Saved.OLDER;
                    } else {
                        refused = notGiven(live, dir) ? Bundle.ApiClientTopComponent_tokenNotGiven()
                                : credentialRefusal(request);
                    }
                }
                java.util.List<String> named =
                        org.nmox.studio.apiclient.api.SecretVariables.named(request, snapshot.secrets());
                Map<String, KeptValues.One> used = KeptValues.used(have, request, snapshot.secrets());
                if (refused == null) {
                    java.util.Set<String> known = new java.util.HashSet<>(snapshot.plain().keySet());
                    known.addAll(snapshot.secrets());
                    known.addAll(have.keySet());
                    refused = KeptValues.notYet(request, keepers, known);
                }
                org.nmox.studio.apiclient.api.OAuth.Checked signIn = refused != null ? null : signInCheck(snapshot, request);
                if (signIn != null) {
                    refused = signIn.refusal();
                }
                if (refused == null) {
                    refused = keptMisplaced(snapshot, request, used);
                }
                if (refused == null && held && named.isEmpty()) {
                    refused = credentialRefusal(request, resolved.with(used).vars());
                }
                boolean takenOver = refused == null && (!named.isEmpty() || saved != SecretHosts.Saved.NONE)
                        && org.nmox.studio.apiclient.api.SecretLedger.takenOver(dir, fileIds);
                SecretHosts hosts = new SecretHosts(snapshot, request, named, saved, home, takenOver);
                if (refused == null && !named.isEmpty()) {
                    // a value typed or imported a moment ago is still on its
                    // way to the keychain on its lane: wait for it
                    awaitKeychain();
                }
                if (refused == null) {
                    // where would they go, and in what? Asked before the
                    // keychain is read and before anything is dialled
                    refused = hosts.refusalBeforeKeychain(door);
                }
                boolean yes = hosts.answeredYes();
                if (refused == null && saved == SecretHosts.Saved.OLDER) {
                    // after a yes, and only then: what an older release kept
                    // under the bare id, copied to this workspace's slot
                    request.authToken = adoptOlderToken(live, dir);
                    if (!org.nmox.studio.apiclient.api.Variables.referenced(request.authToken).isEmpty()) {
                        // it names variables ("{{token}}" was a thing to type
                        // then as now), and they were not in the question
                        // above because the text was not known. They go
                        // through the same door before one is read.
                        named = org.nmox.studio.apiclient.api.SecretVariables.named(request, snapshot.secrets());
                        hosts = new SecretHosts(snapshot, request, named,
                                SecretHosts.onlyReferences(request.authToken) ? SecretHosts.Saved.NONE
                                        : SecretHosts.Saved.HERE, null, takenOver);
                        if (!named.isEmpty()) {
                            awaitKeychain();
                        }
                        refused = hosts.refusalBeforeKeychain(door);
                        yes |= hosts.answeredYes();
                    }
                }
                if (yes && takenOver) {
                    // the person read "another project may have taken this
                    // folder over" and sent: this file is the folder's now
                    org.nmox.studio.apiclient.api.SecretLedger.knownIds(dir, fileIds);
                }
                if (refused == null && !named.isEmpty()) {
                    resolved = org.nmox.studio.apiclient.api.SecretVariables.resolve(snapshot, request);
                    redaction = resolved.redaction(request);
                    refused = secretRefusal(resolved);
                    if (refused == null) {
                        refused = hosts.refusalAfterKeychain(resolved.with(KeptValues.used(have, request, snapshot.secrets())));
                    }
                }
                if (refused == null) {
                    // an older token can have brought a name with it (above)
                    used = KeptValues.used(have, request, snapshot.secrets());
                    refused = keptMisplaced(snapshot, request, used);
                }
                if (refused == null) {
                    refused = keptRefusal(kept, used, snapshot, request, saidNo);
                    resolved = resolved.with(used);
                    redaction = resolved.redaction(request); // the token too, now that it is known
                }
                if (refused == null && !used.isEmpty() && !java.util.Objects.equals(
                        SecretHosts.originNow(snapshot, request), org.nmox.studio.apiclient.api.SecretLedger.originOf(
                                ApiClient.resolvedUrl(request, resolved.vars())))) {
                    refused = KeptValues.movesHost(used.keySet());
                }
                if (refused == null) {
                    refused = hosts.lineBreakRefusal(resolved);
                }
                Map<String, String> vars = resolved.vars();
                if (refused == null) {
                    refused = credentialRefusal(request, vars);
                }
                if (refused == null && !files.files().isEmpty()) {
                    // last of all: everything else that could stop this send has been settled
                    refused = fileRefusal(files.files(), snapshot, request, saidNo);
                }
                if (refused == null && signIn != null && signIn.ask() != null) {
                    // nothing can stop this send now but the person
                    refused = signInRefusal(signIn.ask(), agreedSignIns, saidNo);
                    if (refused == null) {
                        SwingUtilities.invokeLater(() -> landing.waiting(org.nmox.studio.apiclient.api.OAuth.waiting()));
                        org.nmox.studio.apiclient.api.OAuth.Brought brought =
                                org.nmox.studio.apiclient.api.OAuth.signIn(signIn.ask(), systemBrowser);
                        refused = brought == null ? Bundle.ApiClientTopComponent_cancelled() : brought.refusal();
                        if (refused == null) {
                            Map<String, KeptValues.One> all = new java.util.LinkedHashMap<>(used);
                            all.putAll(brought.values());
                            resolved = resolved.with(all);
                            redaction = resolved.redaction(request);
                        }
                    }
                }
                String refusal = refused;
                if (refusal != null) {
                    // 3.4: a teammate's clone has none of this person's
                    // tokens; sending anyway went out with no Authorization
                    // header and read as the API's fault. Refused, in words,
                    // and nothing is recorded — nothing was sent.
                    delivered = true;
                    SwingUtilities.invokeLater(() -> landing.refused(refusal, saidNo[0]));
                    return;
                }
                // the resolved-aware send: it refuses a missing secret itself
                // (the floor under the words above) and takes any secret's
                // value back out of a failure message before it is shown
                ApiClient.Outcome outcome = sender.apply(request, resolved, jar);
                redaction = resolved.redaction(request, outcome.cookies());
                ApiResponse response = outcome.response();
                List<TestRunner.Result> results = new java.util.ArrayList<>(TestRunner.run(request, response));
                results.addAll(kept.take(request, response, outcome.origin(), environmentId, snapshot.secrets()));
                // a login's own answer has the token in it: Explain holds it back like any other
                // and so are the ones beside it that no Keep row names, a refresh token for one
                Map<String, String> given = new java.util.LinkedHashMap<>(response.status() >= 400 ? Map.of()
                        : KeptValues.credentials(kept.of(environmentId), request));
                if (request.sendsSignIn() || !given.isEmpty()) {
                    org.nmox.studio.apiclient.api.OAuth.credentials(response.body()).forEach(given::putIfAbsent);
                }
                redaction = resolved.redaction(request, outcome.cookies(), given);
                // the pretty re-parse belongs HERE: on the EDT it froze
                // the paint thread for megabyte bodies (ledger 52a)
                String display = response.reached()
                        ? WorkspaceIO.prettyForDisplay(response.body()) : null;
                // what Explain may send on: here, where the values are known
                org.nmox.studio.apiclient.api.SecretRedaction.Disclosable disclosable =
                        redaction.disclosable(response);
                // a redirect that was not followed: say why, and where it
                // pointed. A server wrote that URL and may have put the
                // request's own secret in it, so it is redacted first.
                String notFollowed = redirectStopped(outcome, redaction);
                java.util.List<String> besides = new java.util.ArrayList<>();
                if (outcome.hops() > 0) {
                    besides.add(Bundle.ApiClientTopComponent_redirectsFollowed(outcome.hops()));
                }
                if (!outcome.cookies().values().isEmpty()) {
                    besides.add(Bundle.ApiClientTopComponent_cookiesSent(outcome.cookies().values().size()));
                }
                String followed = besides.isEmpty() ? null : besides(besides,
                        !java.awt.ComponentOrientation.getOrientation(java.util.Locale.getDefault()).isLeftToRight());
                delivered = true;
                SwingUtilities.invokeLater(() -> {
                    session.refresh();
                    landing.answered(new Answer(request, response, results,
                            display, followed, disclosable, notFollowed));
                });
            } catch (RuntimeException ex) {
                // neither the strip nor the log may carry a secret's value
                // that an exception happened to quote
                failure = redaction.text(String.valueOf(ex.getMessage()));
                java.util.logging.Logger.getLogger(ApiClientTopComponent.class.getName())
                        .log(java.util.logging.Level.WARNING, "API send worker failed", redaction.throwable(ex));
            } finally {
                if (!delivered) {
                    // a throwing worker must never leave Send dead and the
                    // status stuck on "Sending…" until restart
                    String message = Bundle.ApiClientTopComponent_sendFailed(failure);
                    SwingUtilities.invokeLater(() -> landing.broke(request, message));
                }
            }
        });
    }

    /**
     * The strip's notes in a row. In a right-to-left language each is
     * isolated: two Hebrew sentences with a dot between them are one run to
     * the bidi algorithm, and the first one's number came out at its far end.
     */
    static String besides(java.util.List<String> notes, boolean rightToLeft) {
        return notes.stream().map(n -> rightToLeft ? "\u2068" + n + "\u2069" : n)
                .collect(java.util.stream.Collectors.joining("  ·  "));
    }

    private static boolean blank(String text) {
        return text == null || text.isBlank();
    }

    /** What a server wrote, for one line: no control characters, and an end. Redacted BEFORE it is cut. */
    private static String shortened(String text) {
        String line = text.replaceAll("\\p{Cntrl}+", " ");
        String cut = org.nmox.studio.apiclient.api.ResponseDisclosure.cap(line, 300);
        return cut.length() < line.length() ? cut + "…" : cut;
    }

    /**
     * The strip's words for a redirect that was not followed, or null. The
     * rule is {@code ApiClient.exchange}'s, one for every request; this
     * says which part of it stopped this one.
     */
    static String redirectStopped(ApiClient.Outcome outcome,
            org.nmox.studio.apiclient.api.SecretRedaction redaction) {
        if (outcome.stop() == ApiClient.Stop.NONE || outcome.pointedTo() == null) {
            return null;
        }
        int status = outcome.response().status();
        String to = shortened(redaction.text(outcome.pointedTo()));
        return switch (outcome.stop()) {
            case CREDENTIAL -> Bundle.ApiClientTopComponent_redirectCredential(status, to);
            // the header's name is the request's own text; a variable in it was filled in, so it is searched too
            case HEADER -> Bundle.ApiClientTopComponent_redirectHeader(status, to,
                    redaction.text(String.valueOf(outcome.header())));
            case BODY -> Bundle.ApiClientTopComponent_redirectBody(status, to);
            case CLEARTEXT -> Bundle.ApiClientTopComponent_redirectCleartext(status, to);
            case TOO_MANY -> Bundle.ApiClientTopComponent_redirectTooMany(status, to, ApiClient.MAX_HOPS);
            case SCHEME -> Bundle.ApiClientTopComponent_redirectScheme(status, to);
            case UNREADABLE -> Bundle.ApiClientTopComponent_redirectUnreadable(status, to);
            case NONE -> null;
        };
    }

    /** EDT: puts the host question; a field so a headless test can answer it. */
    volatile java.util.function.Function<SecretHosts.Ask, SecretHosts.Answer> hostQuestion =
            this::showHostQuestion;

    /**
     * EDT. The question's words. A run says which of its requests is asking:
     * the person picked a collection, and the strip that names the request
     * is behind the dialog.
     */
    String questionText(SecretHosts.Ask ask) {
        return ofTheRun(SecretHosts.question(ask));
    }

    private String ofTheRun(String text) {
        return run == null ? text : Bundle.ApiClientTopComponent_runAsks(asking, run.rows().size() + 1, run.total())
                + "\n\n" + text;
    }

    /**
     * Send worker: the question goes to the EDT and the worker waits for
     * the answer, with nothing dialled and no keychain lane held. A wait
     * that is cancelled (the Send button reads Cancel meanwhile) or breaks
     * is a no.
     */
    private SecretHosts.Answer askHost(SecretHosts.Ask ask) {
        return askAndWait(() -> hostQuestion.apply(ask));
    }

    private static SecretHosts.Answer askAndWait(java.util.function.Supplier<SecretHosts.Answer> question) {
        SecretHosts.Answer[] answer = {SecretHosts.Answer.DONT};
        try {
            SwingUtilities.invokeAndWait(() -> answer[0] = question.get());
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            return SecretHosts.Answer.DONT;
        } catch (java.lang.reflect.InvocationTargetException broken) {
            return SecretHosts.Answer.DONT;
        }
        return answer[0];
    }

    /** EDT: puts the question about a form's files; a field so a headless test can answer it. */
    volatile java.util.function.Function<org.nmox.studio.apiclient.api.FormFiles.Ask, SecretHosts.Answer> fileQuestion =
            ask -> showQuestion(org.nmox.studio.apiclient.api.FormFiles.title(ask),
                    ofTheRun(org.nmox.studio.apiclient.api.FormFiles.question(ask)));

    /**
     * Send worker. Why the form's files stay here, or null when they go: each
     * has been agreed to for this address, now or before, and only then is
     * a row given its file ({@code FormFiles.attach}).
     */
    private String fileRefusal(List<org.nmox.studio.apiclient.api.FormFiles.One> files,
            org.nmox.studio.apiclient.api.SecretVariables.Snapshot snapshot, Request request, boolean[] saidNo) {
        File dir = snapshot.workspaceDir();
        String origin = SecretHosts.originNow(snapshot, request);
        if (origin == null) {
            return org.nmox.studio.apiclient.api.FormFiles.noOrigin();
        }
        var ask = new org.nmox.studio.apiclient.api.FormFiles.Ask(origin,
                org.nmox.studio.apiclient.api.FormFiles.unasked(dir, files, origin));
        if (!ask.files().isEmpty()) {
            SecretHosts.Answer answer = askAndWait(() -> fileQuestion.apply(ask));
            if (answer != SecretHosts.Answer.SEND) {
                saidNo[0] = answer == SecretHosts.Answer.DONT;
                return saidNo[0] ? org.nmox.studio.apiclient.api.FormFiles.declined(ask)
                        : org.nmox.studio.apiclient.api.FormFiles.nobody(ask);
            }
            org.nmox.studio.apiclient.api.FormFiles.allow(dir, ask.files(), origin);
        }
        return org.nmox.studio.apiclient.api.FormFiles.attach(request, dir, files);
    }

    /** EDT: puts the question about values kept from another server's answer; a field so a headless test can answer it. */
    volatile java.util.function.Function<KeptValues.Ask, SecretHosts.Answer> keptQuestion =
            ask -> showQuestion(KeptValues.title(ask), ofTheRun(KeptValues.question(ask)));

    /** EDT: puts the question about a sign-in; a field so a headless test can answer it. */
    volatile java.util.function.Function<org.nmox.studio.apiclient.api.OAuth.Ask, SecretHosts.Answer> signInQuestion =
            ask -> showQuestion(org.nmox.studio.apiclient.api.OAuth.title(ask),
                    ofTheRun(org.nmox.studio.apiclient.api.OAuth.question(ask)), org.nmox.studio.apiclient.api.OAuth.open());

    /** Send worker: opens an address in the person's own browser, false when there is none; a field for a test's. */
    volatile java.util.function.Predicate<String> systemBrowser = ApiClientTopComponent::browse;

    private static boolean browse(String url) {
        try {
            if (java.awt.Desktop.isDesktopSupported()
                    && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
                return true;
            }
        } catch (java.io.IOException | RuntimeException none) {
            java.util.logging.Logger.getLogger(ApiClientTopComponent.class.getName()).log(
                    java.util.logging.Level.INFO, "no browser opened: {0}", none.getClass().getName());
        }
        return false;
    }

    /** Send worker. What stands in the way of a sign-in before anybody is asked, or null for a request that is not one. */
    private static org.nmox.studio.apiclient.api.OAuth.Checked signInCheck(
            org.nmox.studio.apiclient.api.SecretVariables.Snapshot snapshot, Request request) {
        java.util.Set<String> known = new java.util.HashSet<>(snapshot.plain().keySet());
        known.addAll(snapshot.secrets());
        known.addAll(snapshot.kept());
        return org.nmox.studio.apiclient.api.OAuth.check(request, snapshot.plain(), known,
                ApiClient.resolvedUrl(request, SecretHosts.standIns(snapshot)));
    }

    /** Send worker. Why no browser is opened, or null: this very sign-in was agreed to, now or since the project was opened. */
    private String signInRefusal(org.nmox.studio.apiclient.api.OAuth.Ask ask,
            java.util.Set<org.nmox.studio.apiclient.api.OAuth.Ask> agreed, boolean[] saidNo) {
        if (agreed.contains(ask)) {
            return null;
        }
        SecretHosts.Answer answer = askAndWait(() -> signInQuestion.apply(ask));
        if (answer != SecretHosts.Answer.SEND) {
            saidNo[0] = answer == SecretHosts.Answer.DONT;
            return saidNo[0] ? org.nmox.studio.apiclient.api.OAuth.declined(ask) : org.nmox.studio.apiclient.api.OAuth.nobody();
        }
        agreed.add(ask);
        return null;
    }

    /** Why a value kept from an answer may not stand where the request has it, or null. */
    private static String keptMisplaced(org.nmox.studio.apiclient.api.SecretVariables.Snapshot snapshot,
            Request request, Map<String, KeptValues.One> used) {
        List<String> inAddress = SecretHosts.inAddress(snapshot, request, used.keySet());
        if (!inAddress.isEmpty()) {
            return KeptValues.inAddress(inAddress);
        }
        List<String> inName = org.nmox.studio.apiclient.api.SecretVariables.inHeaderNames(request, used.keySet());
        if (!inName.isEmpty()) {
            return KeptValues.inHeaderName(inName);
        }
        // the values themselves, every secret still a stand-in: does the URL go where it is written to go?
        String written = SecretHosts.originNow(snapshot, request);
        if (written == null) {
            return null; // said by what comes next
        }
        for (Map.Entry<String, KeptValues.One> e : used.entrySet()) {
            Map<String, String> vars = SecretHosts.standIns(snapshot);
            vars.put(e.getKey(), e.getValue().value());
            String url = ApiClient.resolvedUrl(request, vars);
            if (!SecretHosts.readable(url)) {
                return KeptValues.notUrl(List.of(e.getKey()));
            }
            if (!written.equals(org.nmox.studio.apiclient.api.SecretLedger.originOf(url))) {
                return KeptValues.movesHost(java.util.Set.of(e.getKey()));
            }
        }
        return null;
    }

    /** Send worker. Why the values kept from answers stay here, or null when they go. */
    private String keptRefusal(KeptValues kept, Map<String, KeptValues.One> used,
            org.nmox.studio.apiclient.api.SecretVariables.Snapshot snapshot, Request request, boolean[] saidNo) {
        if (used.isEmpty()) {
            return null;
        }
        String origin = SecretHosts.originNow(snapshot, request);
        if (origin == null) {
            return KeptValues.noOrigin();
        }
        KeptValues.Ask ask = kept.unasked(used, snapshot.environmentId(), origin);
        if (!ask.from().isEmpty()) {
            SecretHosts.Answer answer = askAndWait(() -> keptQuestion.apply(ask));
            if (answer != SecretHosts.Answer.SEND) {
                saidNo[0] = answer == SecretHosts.Answer.DONT;
                return saidNo[0] ? KeptValues.declined(ask) : KeptValues.nobody(ask);
            }
            kept.allow(ask, snapshot.environmentId());
        }
        return null;
    }

    private String environmentName(String id) {
        return workspace.environments.stream().filter(e -> e.id.equals(id)).map(e -> e.name).findFirst().orElse(null);
    }

    /** How tall a question's text may get before it scrolls: it fits a laptop's screen with its buttons. */
    static final int QUESTION_HEIGHT = 380;

    /**
     * A question's text, which scrolls when it is long, so the buttons are
     * always on the screen (a review measured one 765 pixels tall). Neither
     * the text nor the scroll pane is a focus stop: the keyboard stays on
     * the buttons, with Don't Send first, and the arrow and page keys scroll
     * from there.
     */
    static javax.swing.JScrollPane questionPane(String text, String title) {
        javax.swing.JTextArea area = org.nmox.studio.core.util.PlainDialogs.plain(text, title);
        area.setCaretPosition(0); // the top is what is shown first
        int width = area.getPreferredSize().width;
        area.setSize(width, Short.MAX_VALUE);
        int height = area.getPreferredSize().height;
        javax.swing.JScrollPane scroll = new javax.swing.JScrollPane(area,
                javax.swing.ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setFocusable(false);
        scroll.getVerticalScrollBar().setFocusable(false);
        scroll.getVerticalScrollBar().setUnitIncrement(area.getFontMetrics(area.getFont()).getHeight());
        scroll.getAccessibleContext().setAccessibleName(title);
        scroll.setPreferredSize(new java.awt.Dimension(
                width + scroll.getVerticalScrollBar().getPreferredSize().width + 4, Math.min(height, QUESTION_HEIGHT)));
        javax.swing.InputMap keys = scroll.getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        String[][] bound = {{"UP", "unitScrollUp"}, {"DOWN", "unitScrollDown"}, {"PAGE_UP", "scrollUp"},
            {"PAGE_DOWN", "scrollDown"}, {"HOME", "scrollHome"}, {"END", "scrollEnd"}};
        for (String[] key : bound) {
            keys.put(javax.swing.KeyStroke.getKeyStroke(key[0]), key[1]);
        }
        return scroll;
    }

    /**
     * EDT. "Don't Send" is the default button, so Enter and Escape both
     * keep the secret here. With no display there is nobody to ask, and a
     * question nobody saw is not answered yes; the send says so.
     */
    private SecretHosts.Answer showHostQuestion(SecretHosts.Ask ask) {
        return java.awt.GraphicsEnvironment.isHeadless() ? SecretHosts.Answer.NOBODY
                : showQuestion(Bundle.ApiClientTopComponent_secretHostTitle(ask.host()), questionText(ask));
    }

    private static SecretHosts.Answer showQuestion(String title, String text) {
        return showQuestion(title, text, Bundle.ApiClientTopComponent_secretHostSend());
    }

    private static SecretHosts.Answer showQuestion(String title, String text, String send) {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            return SecretHosts.Answer.NOBODY;
        }
        String dont = Bundle.ApiClientTopComponent_secretHostDont();
        javax.swing.JScrollPane question = questionPane(text, title); // PlainDialogs text in it
        NotifyDescriptor d = new NotifyDescriptor(
                question, title,
                NotifyDescriptor.DEFAULT_OPTION, NotifyDescriptor.WARNING_MESSAGE,
                new Object[]{send, dont}, dont);
        return send.equals(DialogDisplayer.getDefault().notify(d))
                ? SecretHosts.Answer.SEND : SecretHosts.Answer.DONT;
    }

    /**
     * Why a send is refused for its secret variables, or null when it is
     * not: the request names a secret that has no value on this machine (a
     * teammate's clone, a second checkout, a value never set). It used to
     * be impossible to say, because a variable was always in the file; now
     * the alternative to refusing would be sending {@code {{api_key}}}
     * itself, or nothing, to a server.
     */
    static String secretRefusal(org.nmox.studio.apiclient.api.SecretVariables.Resolved resolved) {
        return resolved.missing().isEmpty() ? null : Bundle.ApiClientTopComponent_secretMissing(
                org.nmox.studio.apiclient.api.SecretVariables.braced(resolved.missing()));
    }

    /**
     * Why a request may not be sent as it stands, or null when it may
     * (3.4). Pure over the request after its token was looked up, so the
     * words are tested without a window.
     */
    static String credentialRefusal(Request request) {
        return credentialRefusal(request, Map.of());
    }

    /** The same, with the active environment's variables resolved (3.4). */
    static String credentialRefusal(Request request, Map<String, String> vars) {
        String scheme = request.authType == AuthType.BASIC ? "Basic" : "Bearer";
        return switch (ApiClient.credential(request, vars)) {
            case PRESENT -> null;
            case MISSING -> Bundle.ApiClientTopComponent_tokenMissing(scheme);
            case EMPTY -> Bundle.ApiClientTopComponent_tokenEmpty(scheme);
            case NO_COLON -> Bundle.ApiClientTopComponent_basicNoColon();
            case HEADER_EMPTY -> Bundle.ApiClientTopComponent_authHeaderEmpty();
            case UNKNOWN_TYPE -> Bundle.ApiClientTopComponent_authUnknown(request.foreignAuthType);
        };
    }

    /**
     * @param sent the request this response answers, as it was when Send
     *        was pressed
     * @param followed the strip's words for redirects that were followed, or null
     */
    private void showResponse(ApiResponse r, List<TestRunner.Result> results, String display,
            Request sent, String followed) {
        sendButton.setText(Bundle.ApiClientTopComponent_send());
        sendButton.setEnabled(true);
        // remember what Explain would send: the response actually shown
        lastResponse = r;
        lastDisclosable = null; // the send sets it, right after this, when a secret went out
        // ...and the request it ANSWERS. These read the selection until
        // 3.14: pick another request while a send was out, and Explain put
        // that one's method and URL over this response.
        lastMethod = sent.method;
        lastUrl = sent.url;
        explainButton.setEnabled(true);
        if (r.bodyBroke()) {
            // the server answered and the body broke off: say both halves
            verdict(Bundle.ApiClientTopComponent_bodyBrokeVerdict(r.headStatus(), r.error(), r.millis()),
                    FAIL_RED);
            responseBody.setText(r.error());
            refindInBody();
        } else if (!r.reached()) {
            boolean cancelled = ApiClient.CANCELLED.equals(r.error());
            verdict(cancelled ? Bundle.ApiClientTopComponent_cancelledAfter(r.millis())
                    : Bundle.ApiClientTopComponent_noRouteVerdict(r.error(), r.millis()), cancelled ? Color.GRAY : FAIL_RED);
            responseBody.setText(cancelled ? "" : r.error());
            refindInBody();
        } else {
            verdict(Bundle.ApiClientTopComponent_verdict(r.status(), r.millis(), humanBytes(r.bytes()))
                    + (r.truncated() ? Bundle.ApiClientTopComponent_truncatedAt(humanBytes(r.bytes())) : "")
                    + (followed == null ? "" : "  ·  " + followed), r.ok() ? OK_GREEN : FAIL_RED);
            responseBody.setText(display == null ? r.body() : display);
            refindInBody();
            responseBody.setCaretPosition(0);
        }
        StringBuilder h = new StringBuilder();
        r.headers().forEach((k, v) -> h.append(k).append(": ").append(String.join(", ", v)).append('\n'));
        responseHeaders.setText(h.toString());
        responseHeaders.setCaretPosition(0);

        testResults.removeAll();
        if (results.isEmpty()) {
            testResults.add(new JLabel(Bundle.ApiClientTopComponent_noTests()));
        }
        for (TestRunner.Result res : results) {
            JLabel line = new JLabel(PlainText.plain((res.passed() ? "  ✓  " : "  ✗  ")
                    + res.description() + "   (" + res.detail() + ")"));
            line.setForeground(res.passed() ? OK_GREEN : FAIL_RED);
            testResults.add(line);
        }
        testResults.revalidate();
        testResults.repaint();

        // the security-header standards, graded on every send
        standardsPanel.removeAll();
        if (r.reached()) {
            org.nmox.studio.apiclient.api.HeaderGrader.Report report =
                    org.nmox.studio.apiclient.api.HeaderGrader.grade(r.headers());
            JLabel gradeLine = new JLabel(Bundle.ApiClientTopComponent_gradeLine(report.grade()));
            gradeLine.setFont(gradeLine.getFont().deriveFont(Font.BOLD));
            gradeLine.setForeground("A".equals(report.grade()) || "B".equals(report.grade())
                    ? OK_GREEN : FAIL_RED);
            standardsPanel.add(gradeLine);
            for (var check : report.checks()) {
                String mark = switch (check.verdict()) {
                    case PASS -> "  ✓  ";
                    case WARN -> "  !  ";
                    case MISS -> "  ✗  ";
                };
                JLabel line = new JLabel(PlainText.plain(mark + check.standard() + "   — " + check.detail()));
                line.setForeground(switch (check.verdict()) {
                    case PASS -> OK_GREEN;
                    case WARN -> new Color(0xE8, 0xC4, 0x4A);
                    case MISS -> FAIL_RED;
                });
                standardsPanel.add(line);
            }
        } else {
            standardsPanel.add(new JLabel(Bundle.ApiClientTopComponent_nothingToGrade()));
        }
        standardsPanel.revalidate();
        standardsPanel.repaint();
    }

    // ---- tree model + selection ----

    private void rebuildTree() {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode(Bundle.ApiClientTopComponent_workspaceRoot());
        for (Collection c : workspace.collections) {
            DefaultMutableTreeNode cn = new DefaultMutableTreeNode(c);
            for (Request r : c.requests) {
                cn.add(new DefaultMutableTreeNode(r));
            }
            root.add(cn);
        }
        tree.setModel(new DefaultTreeModel(root));
        for (int i = 0; i < tree.getRowCount(); i++) {
            tree.expandRow(i);
        }
        tree.setCellRenderer(new RequestTreeRenderer());
    }

    private void onTreeSelect() {
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
        if (node != null && node.getUserObject() instanceof Request r) {
            bindRequest(r);
        }
    }

    private void bindRequest(Request r) {
        current = r;
        withLoading(() -> {
            nameField.setText(r.name);
            methodCombo.setSelectedItem(r.method);
            urlField.setText(r.url);
            bodyArea.setText(r.body);
            formPanel.show(r);
            authCombo.setSelectedItem(r.authType);
            authField.setText(r.authToken);
            paramsTable.setModel(new PairTableModel(r.params, this::touch));
            headersTable.setModel(new PairTableModel(r.headers, this::touch));
            testsTable.setModel(new TestsTableModel(r.tests, this::touch));
            TestsTableModel.install(testsTable);
            keepTable.setModel(new KeepTableModel(r.keeps, this::touch));
            KeepTableModel.install(keepTable);
        });
        hydrateAuth(r, () -> {
            if (current == r) {
                withLoading(() -> authField.setText(r.authToken));
            }
        });
        refreshTokenNote();
    }

    /**
     * Requests whose keychain entry was consulted (or made moot by an
     * edit/migration) this session. v1.201.0: tokens hydrate LAZILY,
     * per request, on first display or use — the old bulk read at tab
     * open consulted every entry at once, which after any binary change
     * (every upgrade) meant a macOS password prompt at startup. A
     * consulted id is never re-read, so a denied prompt stays denied
     * for the session instead of re-firing on every selection.
     *
     * <p>The REQUEST and not its id: a look-up that is still waiting on the
     * keychain when the workspace is reloaded must not mark the reloaded
     * request, which has the same id and has not been looked up.
     */
    private final java.util.Set<Request> hydratedAuth
            = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /**
     * The token this folder's own keychain slot holds for a request, or is
     * about to hold (its write is on the save lane): never blank. In memory
     * only, like the model's own copy.
     *
     * <p>THE difference between a field somebody emptied and a look-up that
     * found nothing. A save used to push the token of every request that
     * had been looked up, and an empty one is a delete: a review had a
     * keychain answer nothing once (locked, or its prompt denied), and the
     * next ordinary save deleted the token that was there. Now an empty
     * token is pushed only over one that is in this map, which means it was
     * on this screen, and only a person can have taken it off.
     */
    private final Map<Request, String> keptTokens = new java.util.concurrent.ConcurrentHashMap<>();
    /** EDT-confined: for each token typed or brought in this session, where its request went at that moment. */
    private final Map<Request, Home> homes = new java.util.HashMap<>();

    /** @param origin null when the request's URL did not resolve */
    private record Home(String token, String origin) {

        /** Never the token. */
        @Override
        public String toString() {
            return "Home[" + origin + "]";
        }
    }

    /** EDT. The person typed these requests' tokens just now, or they arrived in an import. */
    private void noteHomes(java.util.List<Request> requests) {
        for (Request r : requests) {
            if (!blank(r.authToken)) {
                homes.put(r, new Home(r.authToken, originNow(r)));
            }
        }
    }

    private String originNow(Request r) {
        return SecretHosts.originNow(org.nmox.studio.apiclient.api.SecretVariables.Snapshot.of(
                boundDir(), workspace.active()), r);
    }

    /** EDT. The home of the token the request holds: noted as it was typed, else where the request goes now. */
    private String homeOf(Request r) {
        Home noted = homes.get(r);
        return noted != null && noted.token().equals(r.authToken) ? noted.origin() : originNow(r);
    }

    /** One change to a request's keychain slot. @param token {@code ""}: the person emptied the field */
    private record TokenPush(Request request, String id, String token, String home) {

        /** Never the token. */
        @Override
        public String toString() {
            return "TokenPush[" + id + (token.isEmpty() ? ", cleared" : "") + "]";
        }
    }

    /**
     * EDT. What the keychain owes this request, or null for nothing. The
     * caller puts it on the save lane: every token goes there in the order
     * the person made the changes.
     */
    private TokenPush tokenPush(Request r) {
        String now = r.authToken == null ? "" : r.authToken;
        String kept = keptTokens.get(r);
        if (now.isEmpty()) {
            return keptTokens.remove(r) == null ? null : new TokenPush(r, r.id, "", null);
        }
        if (now.equals(kept)) {
            return null;
        }
        keptTokens.put(r, now);
        return new TokenPush(r, r.id, now, homeOf(r));
    }

    /** Save lane. */
    private void push(File dir, TokenPush push) {
        if (push.token().isEmpty()) {
            org.nmox.studio.apiclient.api.SavedTokens.clear(dir, List.of(push.id()));
            return;
        }
        org.nmox.studio.apiclient.api.SavedTokens.Result how = org.nmox.studio.apiclient.api.SavedTokens.Result.NOT_KEPT;
        try {
            how = org.nmox.studio.apiclient.api.SavedTokens.store(dir, push.id(), push.token(), push.home());
        } catch (RuntimeException ex) {
            // the class only: a message could quote what it was storing. The file is still written
            java.util.logging.Logger.getLogger(ApiClientTopComponent.class.getName()).log(
                    java.util.logging.Level.WARNING, "the keychain did not take a request''s token: {0}",
                    ex.getClass().getName());
        }
        if (how != org.nmox.studio.apiclient.api.SavedTokens.Result.SAVED) {
            // it is not there: the next save or send tries again, and
            // emptying the field meanwhile takes nothing out of the slot
            keptTokens.remove(push.request(), push.token());
        }
    }

    /**
     * Off the EDT. The keychain gave nothing for this request, and the
     * ledger says this folder's slot holds a token for it: locked, or its
     * prompt was denied. Not when the person emptied the field: that is on
     * its way to the ledger.
     */
    private boolean notGiven(Request r, File dir) {
        return !keptTokens.containsKey(r) && !emptied.contains(r)
                && org.nmox.studio.apiclient.api.SecretLedger.tokens(dir, r.id).saved();
    }

    /** The requests whose token the person took out of the field and has not typed again. */
    private final java.util.Set<Request> emptied = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** One look-up at a time: a second one waits for the first one's answer. Never taken on the EDT. */
    private final Object hydrating = new Object();

    /** EDT → keychain read on RP → {@code onDoneEdt} on the EDT; at once when the request was looked up already. */
    private void hydrateAuth(Request r, Runnable onDoneEdt) {
        if (r == null) {
            return;
        }
        if (hydratedAuth.contains(r)) {
            // it may have been marked since the caller last read the model
            onDoneEdt.run();
            return;
        }
        File dir = boundDir();
        RP.post(() -> {
            hydrateAuthNow(r, dir);
            SwingUtilities.invokeLater(onDoneEdt);
        });
    }

    /**
     * Off-EDT only (keyring calls may block on OS prompts). Fills the
     * in-memory token from the keychain — but only a BLANK one, so a
     * value the user typed or an import carried is never clobbered.
     *
     * <p>The slot read is THIS workspace folder's own for the request
     * ({@code ApiSecrets.readToken}). Through 3.16.0 it was the bare request
     * id, which the shared file supplies: a file in another folder that
     * reused an id showed, and sent, this person's token. What an older
     * release left under the bare id is read in one place only, a Send the
     * person has said yes to ({@link #adoptOlderToken}).
     *
     * <p>A request counts as looked up only once the keychain has ANSWERED.
     * It was marked before the read, and selecting a request starts two
     * look-ups (the field's, and the line's under it): the second saw the
     * mark, took the request for one with no token, and put an empty field
     * on the screen over a token that was there (three loads in four
     * hundred, measured). A save in that moment was worse: it pushes the
     * token of every looked-up request, and an empty one is a delete.
     *
     * @return the request's token as this session now holds it, or {@code ""}
     */
    private String hydrateAuthNow(Request r, File dir) {
        if (r == null) {
            return "";
        }
        synchronized (hydrating) {
            if (!hydratedAuth.contains(r)) {
                if (blank(r.authToken)) {
                    String tok = org.nmox.studio.apiclient.api.ApiSecrets.readToken(dir, r.id);
                    // typed, or cleared, while the keychain was being asked: that is the truth
                    if (!tok.isEmpty() && !hydratedAuth.contains(r)) {
                        r.authToken = tok;
                        keptTokens.put(r, tok); // after the model has it: a token here and none there means emptied
                    }
                }
                hydratedAuth.add(r);
            }
        }
        return r.authToken == null ? "" : r.authToken;
    }

    /**
     * Send worker, after a yes to the host question and never before: the
     * token an older release kept for this request under its bare id is
     * COPIED to this workspace's slot ({@code ApiSecrets.adoptLegacyToken};
     * the bare-id slot keeps it, for the project it may really belong to),
     * the model takes it on the EDT, and this workspace stops looking at
     * the older slot for this request: a token the person clears later
     * stays cleared.
     *
     * @return the token, or {@code ""} when there was none
     */
    private String adoptOlderToken(Request live, File dir) {
        String old = org.nmox.studio.apiclient.api.ApiSecrets.adoptLegacyToken(dir, live.id);
        if (old.isEmpty()) {
            return "";
        }
        try {
            SwingUtilities.invokeAndWait(() -> {
                if (live.authToken == null || live.authToken.isBlank()) {
                    live.authToken = old;
                    keptTokens.put(live, old);
                    if (current == live) {
                        withLoading(() -> authField.setText(old));
                        showTokenNote(TokenNote.NONE);
                    }
                }
            });
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            return "";
        } catch (java.lang.reflect.InvocationTargetException broken) {
            return "";
        }
        if (org.nmox.studio.apiclient.api.ApiSecrets.holdsToken(dir, live.id)) {
            // the copy is really there (a keychain can drop a save): from
            // now on this workspace's own slot is the request's token
            org.nmox.studio.apiclient.api.SecretLedger.settle(dir, List.of(live.id));
        } else {
            keptTokens.remove(live, old);
        }
        return old;
    }

    /**
     * Off the EDT. True when a token an older release kept under this
     * request's bare id is still this workspace's to ask about: one is
     * there (a yes or a no, {@code ApiSecrets.holdsOlderToken}), and this
     * workspace has neither adopted it nor had a token of its own for the
     * request since.
     */
    private static boolean olderTokenWaits(File dir, String requestId) {
        return !org.nmox.studio.apiclient.api.SecretLedger.tokens(dir, requestId).olderSettled()
                && org.nmox.studio.apiclient.api.ApiSecrets.holdsOlderToken(requestId);
    }

    /** The line under the Auth field, for an empty field over a token that exists. */
    private final JLabel tokenNote = new JLabel(Bundle.ApiClientTopComponent_olderTokenNote());

    /**
     * EDT. An empty Auth field says "no token", and twice that is not so.
     * After an upgrade the token is still under the older release's slot,
     * which is not read before a yes; a review measured what that looked
     * like (a token gone) and what people did (pasted it again). And a
     * keychain that is locked, or whose prompt was denied, gives nothing for
     * a token this folder has. The line under the field says which. Whether
     * one is there is asked off the EDT, as a yes or a no.
     */
    private void refreshTokenNote() {
        Request r = current;
        if (r == null || !usesToken(r) || !blank(r.authToken)) {
            showTokenNote(TokenNote.NONE);
            return;
        }
        File dir = boundDir();
        RP.post(() -> {
            // its own slot first (the same read the selection makes, once per request)
            TokenNote note = !hydrateAuthNow(r, dir).isBlank() ? TokenNote.NONE
                    : olderTokenWaits(dir, r.id) ? TokenNote.OLDER
                    : notGiven(r, dir) ? TokenNote.NOT_GIVEN : TokenNote.NONE;
            SwingUtilities.invokeLater(() -> {
                if (current == r) {
                    showTokenNote(usesToken(r) && blank(r.authToken) ? note : TokenNote.NONE);
                }
            });
        });
    }

    private static boolean usesToken(Request r) {
        return r.authType == AuthType.BEARER || r.authType == AuthType.BASIC;
    }

    /** What the line under the Auth field says. */
    private enum TokenNote { NONE, OLDER, NOT_GIVEN }

    private void showTokenNote(TokenNote note) {
        switch (note) {
            case OLDER -> tokenNote.setText(Bundle.ApiClientTopComponent_olderTokenNote());
            case NOT_GIVEN -> tokenNote.setText(Bundle.ApiClientTopComponent_tokenNotGivenNote());
            case NONE -> { }
        }
        tokenNote.setVisible(note != TokenNote.NONE);
        // a screen reader hears it with the field it is about, without the
        // markup (the label's own accessible name is stripped by the platform)
        authField.getAccessibleContext().setAccessibleDescription(
                note == TokenNote.NONE ? null : tokenNote.getText().replaceAll("<[^>]+>", ""));
    }

    /** EDT: every request id of a workspace, in file order. */
    private static java.util.List<String> requestIds(Workspace w) {
        java.util.List<String> ids = new java.util.ArrayList<>();
        if (w != null) {
            for (Collection c : w.collections) {
                for (Request r : c.requests) {
                    ids.add(r.id);
                }
            }
        }
        return ids;
    }

    private void restoreSelection() {
        if (current == null) {
            return;
        }
        DefaultMutableTreeNode n = findNode(current);
        if (n != null) {
            tree.setSelectionPath(new TreePath(n.getPath()));
        }
    }

    /** The tree node whose user object IS {@code userObject}, else null. */
    private DefaultMutableTreeNode findNode(Object userObject) {
        DefaultMutableTreeNode root = (DefaultMutableTreeNode) tree.getModel().getRoot();
        java.util.Enumeration<javax.swing.tree.TreeNode> en = root.depthFirstEnumeration();
        while (en.hasMoreElements()) {
            DefaultMutableTreeNode n = (DefaultMutableTreeNode) en.nextElement();
            if (n.getUserObject() == userObject) {
                return n;
            }
        }
        return null;
    }

    /**
     * Repaints one node's label after its model object changed — the
     * SAFE alternative to reload()+restoreSelection() when the caller
     * may be inside a Swing notification. {@code nodeChanged} fires only
     * treeNodesChanged, so no TreeSelectionListener runs and nothing
     * re-enters the editor bindings; selection and expansion survive.
     */
    private void repaintTreeLabel(Object userObject) {
        DefaultMutableTreeNode n = findNode(userObject);
        if (n != null) {
            ((DefaultTreeModel) tree.getModel()).nodeChanged(n);
        }
    }

    /**
     * Opens API Studio with a DRAFT request for {@code verb} + {@code
     * path} (v2.34.0, "Test in API Studio" on a route line): the
     * request lands in a "From the editor" collection with the url
     * spelled {@code {{base_url}}<path>} so the active environment
     * aims it, the tree rebuilds, and the draft is selected ready to
     * Send. EDT-safe from any thread; same-name drafts are reused
     * rather than duplicated (running the gesture twice on a route is
     * not a request to make two requests).
     */
    public static void openWithDraft(String verb, String path) {
        java.awt.EventQueue.invokeLater(() -> {
            org.openide.windows.TopComponent tc = org.openide.windows.WindowManager
                    .getDefault().findTopComponent("ApiClientTopComponent");
            if (!(tc instanceof ApiClientTopComponent api)) {
                return;
            }
            tc.open();
            tc.requestActive();
            String name = verb + " " + path;
            Collection home = null;
            for (Collection c : api.workspace.collections) {
                if ("From the editor".equals(c.name)) {
                    home = c;
                    break;
                }
            }
            if (home == null) {
                home = new Collection();
                home.name = "From the editor";
                api.workspace.collections.add(home);
            }
            Request draft = null;
            for (Request r : home.requests) {
                if (name.equals(r.name)) {
                    draft = r;
                    break;
                }
            }
            if (draft == null) {
                draft = new Request();
                draft.name = name;
                draft.method = verb;
                draft.url = "{{base_url}}" + path;
                home.requests.add(draft);
                api.touch();
            }
            api.rebuildTree();
            api.selectRequest("From the editor", name);
        });
    }

    /**
     * Finds and selects the request named {@code requestName} inside the
     * collection named {@code collectionName}, scrolling it into view. Used
     * by Quick Search to jump straight to a hit. Best-effort: a no-op if the
     * tree isn't built yet or nothing matches.
     */
    public void selectRequest(String collectionName, String requestName) {
        if (collectionName == null || requestName == null) {
            return;
        }
        javax.swing.tree.TreeModel model = tree.getModel();
        if (model == null || !(model.getRoot() instanceof DefaultMutableTreeNode root)) {
            return;
        }
        java.util.Enumeration<javax.swing.tree.TreeNode> en = root.depthFirstEnumeration();
        while (en.hasMoreElements()) {
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) en.nextElement();
            if (!(node.getUserObject() instanceof Request r)) {
                continue;
            }
            if (!requestName.equals(r.name)) {
                continue;
            }
            if (node.getParent() instanceof DefaultMutableTreeNode parent
                    && parent.getUserObject() instanceof Collection c
                    && !collectionName.equals(c.name)) {
                continue;
            }
            TreePath path = new TreePath(node.getPath());
            tree.setSelectionPath(path);
            tree.scrollPathToVisible(path);
            return;
        }
    }

    // ---- CRUD ----

    private Collection selectedCollection() {
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
        if (node == null) {
            return workspace.collections.isEmpty() ? null : workspace.collections.get(0);
        }
        if (node.getUserObject() instanceof Collection c) {
            return c;
        }
        if (node.getUserObject() instanceof Request r) {
            for (Collection c : workspace.collections) {
                if (c.requests.contains(r)) {
                    return c;
                }
            }
        }
        return workspace.collections.isEmpty() ? null : workspace.collections.get(0);
    }

    private void addCollection() {
        Collection c = new Collection();
        c.name = "New collection";
        workspace.collections.add(c);
        rebuildTree();
        touch();
    }

    /**
     * EDT. Has the current request use the token of its collection's sign-in,
     * and makes that request when there is none: first in the collection,
     * where Run Collection comes to it first, and shown, because its fields
     * are what is needed next.
     */
    void useSignIn() {
        Request r = current;
        Collection c = r == null ? null : workspace.collections.stream().filter(x -> x.requests.contains(r))
                .findFirst().orElse(null);
        if (c == null) {
            status(Bundle.ApiClientTopComponent_selectRequestFirst());
            return;
        }
        Request signIn = c.requests.stream().filter(x -> org.nmox.studio.apiclient.api.OAuth.keeps(x) != null)
                .findFirst().orElse(null);
        if (signIn == r) {
            status(Bundle.ApiClientTopComponent_signInItself());
            return;
        }
        boolean fresh = signIn == null;
        if (fresh) {
            signIn = org.nmox.studio.apiclient.api.OAuth.request("",
                    new org.nmox.studio.apiclient.model.ApiModel.SignIn(), freeToken());
        }
        String token = "{{" + org.nmox.studio.apiclient.api.OAuth.keeps(signIn) + "}}";
        boolean has = r.authType != AuthType.NONE && !(r.authType == AuthType.BEARER && token.equals(r.authToken))
                || !blank(r.authToken) && !token.equals(r.authToken) || notGiven(r, boundDir());
        if (has) {
            // a credential somebody typed is not written over, whatever Type says now: it may be the only copy
            status(Bundle.ApiClientTopComponent_signInHasAuth());
            return;
        }
        authCombo.setSelectedItem(AuthType.BEARER);
        authField.setText(token); // as if typed: the same road to the keychain
        if (fresh) {
            c.requests.add(0, signIn);
            rebuildTree();
            current = signIn;
            restoreSelection();
            if (formPanel.getParent() instanceof JTabbedPane tabs) {
                tabs.setSelectedComponent(formPanel); // its fields are what is needed next
            }
            touch();
        }
        status(fresh ? Bundle.ApiClientTopComponent_signInAdded(r.name)
                : Bundle.ApiClientTopComponent_signInUsed(r.name, signIn.name));
    }

    /** A name for a token that no request here keeps yet. */
    private String freeToken() {
        java.util.Set<String> taken = KeptValues.keepers(workspace).keySet();
        String name = FormPanel.TOKEN;
        for (int n = 2; taken.contains(name); n++) {
            name = FormPanel.TOKEN + "_" + n;
        }
        return name;
    }

    private void addRequest() {
        Collection c = selectedCollection();
        if (c == null) {
            addCollection();
            c = workspace.collections.get(workspace.collections.size() - 1);
        }
        Request r = new Request();
        c.requests.add(r);
        rebuildTree();
        current = r;
        restoreSelection();
        touch();
    }

    private void duplicateSelected() {
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
        if (node == null || !(node.getUserObject() instanceof Request r)) {
            status(Bundle.ApiClientTopComponent_selectRequestToDuplicate());
            return;
        }
        Request copy = Request.duplicate(r);
        for (Collection c : workspace.collections) {
            int at = c.requests.indexOf(r);
            if (at >= 0) {
                c.requests.add(at + 1, copy);
                break;
            }
        }
        // the copy's auth secret goes to the keychain under ITS fresh id
        // — deliberately: duplicate-and-tweak expects working auth, and
        // the secrets law is about the FILE, not the keychain. Off the
        // EDT, keyring calls may block on OS prompts. v1.201.0: the
        // SOURCE may not be hydrated yet — load it here, in the same
        // task, so the copy carries the real token.
        final Request source = r;
        File dir = boundDir();
        // one typed a moment ago is stored first: the copy takes over what is known of THAT one
        TokenPush push = workspaceReadOnly ? null : tokenPush(source);
        if (push != null) {
            SAVES.save(() -> push(dir, push));
        }
        RP.post(() -> {
            hydrateAuthNow(source, dir);
            SwingUtilities.invokeLater(() -> {
                String token = source.authToken == null ? "" : source.authToken;
                if (!token.isEmpty() && blank(copy.authToken)) {
                    copy.authToken = token;
                }
                if (token.isEmpty() || !token.equals(copy.authToken)) {
                    return; // none to copy, or another one was typed into the copy meanwhile
                }
                hydratedAuth.add(copy);
                keptTokens.put(copy, token);
                SAVES.save(() -> org.nmox.studio.apiclient.api.SavedTokens.copy(dir, source.id, copy.id, token));
                if (current == copy) {
                    withLoading(() -> authField.setText(token));
                    refreshTokenNote();
                }
            });
        });
        rebuildTree();
        current = copy;
        restoreSelection();
        touch();
        status(Bundle.ApiClientTopComponent_duplicatedAs(copy.name));
    }

    private void renameSelected() {
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
        if (node == null) {
            return;
        }
        Object obj = node.getUserObject();
        String existing = obj instanceof Collection c ? c.name
                : obj instanceof Request r ? r.name : null;
        if (existing == null) {
            return;
        }
        NotifyDescriptor.InputLine in = new NotifyDescriptor.InputLine(Bundle.ApiClientTopComponent_nameInput(), Bundle.ApiClientTopComponent_renameTitle());
        in.setInputText(existing);
        if (DialogDisplayer.getDefault().notify(in) != NotifyDescriptor.OK_OPTION
                || in.getInputText().isBlank()) {
            return;
        }
        String name = in.getInputText().trim();
        if (obj instanceof Collection c) {
            c.name = name;
        } else {
            ((Request) obj).name = name;
        }
        rebuildTree();
        restoreSelection();
        touch();
    }

    private void deleteSelected() {
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
        if (node == null) {
            return;
        }
        Object obj = node.getUserObject();
        // a deleted request's auth token must leave the OS keychain with
        // it (v1.200.0, the DB Studio remove-connection parity) — the id
        // is gone from the file forever, so a kept entry is an orphaned
        // secret nothing can ever read again. Off the EDT: keyring calls
        // may block on OS prompts.
        //
        // The slot emptied is THIS workspace folder's own for the request.
        // Since tokens moved there this still deleted the bare-id slot an
        // older release used: it left this folder's token behind as the
        // orphan the line above forbids, and it removed a slot that is
        // nobody's provably (the id is the file's; another project that
        // shares it would have lost its token to a Delete made here).
        java.util.List<String> forget = new java.util.ArrayList<>();
        File forgetIn = boundDir();
        if (obj instanceof Request r) {
            workspace.collections.forEach(c -> c.requests.remove(r));
            forget.add(r.id);
        } else if (obj instanceof Collection c) {
            // there is no undo here, and Delete now rides a KEY too — a
            // non-empty collection gets the v1.98.0 safe-default confirm
            // (Enter lands on No); an empty one deletes without ceremony
            if (!c.requests.isEmpty()) {
                Object answer = org.openide.DialogDisplayer.getDefault().notify(
                        new org.openide.NotifyDescriptor(
                                Bundle.ApiClientTopComponent_deleteCollectionConfirm(c.name, c.requests.size()),
                                Bundle.ApiClientTopComponent_deleteCollectionTitle(),
                                org.openide.NotifyDescriptor.YES_NO_OPTION,
                                org.openide.NotifyDescriptor.QUESTION_MESSAGE,
                                null, org.openide.NotifyDescriptor.NO_OPTION));
                if (answer != org.openide.NotifyDescriptor.YES_OPTION) {
                    return;
                }
            }
            c.requests.forEach(r -> forget.add(r.id));
            workspace.collections.remove(c);
        } else {
            return;
        }
        if (!forget.isEmpty()) {
            // on the save lane, behind any store of the same token still on its way
            SAVES.save(() -> org.nmox.studio.apiclient.api.SavedTokens.clear(forgetIn, forget));
        }
        rebuildTree();
        touch();
    }

    private void editEnvironment() {
        Environment env = workspace.active();
        if (env == null) {
            Environment fresh = newEnvironment();
            if (fresh != null) {
                // deferred a dispatch: a dialog opened while the previous one is
                // still disposing can stack behind the main window
                SwingUtilities.invokeLater(() -> editVariables(fresh));
            }
            return;
        }
        editVariables(env);
    }

    /** New / Rename / Delete for environments, on the button beside the selector. */
    private void showEnvironmentsMenu(JButton anchor) {
        javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
        javax.swing.JMenuItem add = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_newEnvironmentItem());
        add.addActionListener(a -> newEnvironment());
        javax.swing.JMenuItem rename = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_renameEnvironmentItem());
        rename.addActionListener(a -> renameEnvironment());
        javax.swing.JMenuItem delete = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_deleteEnvironmentItem());
        delete.addActionListener(a -> deleteEnvironment());
        // Rename and Delete act on the environment the selector shows
        boolean any = workspace.active() != null;
        rename.setEnabled(any);
        delete.setEnabled(any);
        menu.add(add);
        menu.add(rename);
        menu.addSeparator();
        menu.add(delete);
        menu.show(anchor, 0, anchor.getHeight());
    }

    /** Asks a name; null when cancelled. A blank or taken name is refused out loud. */
    private String askEnvironmentName(String title, String initial, Environment renaming) {
        NotifyDescriptor.InputLine in = new NotifyDescriptor.InputLine(
                Bundle.ApiClientTopComponent_environmentNameInput(), title);
        in.setInputText(initial);
        if (DialogDisplayer.getDefault().notify(in) != NotifyDescriptor.OK_OPTION) {
            return null;
        }
        String name = org.nmox.studio.apiclient.api.EnvironmentEdits.clean(in.getInputText());
        if (name == null) {
            status(Bundle.ApiClientTopComponent_environmentNameBlank());
            return null;
        }
        if (org.nmox.studio.apiclient.api.EnvironmentEdits.taken(workspace, name, renaming)) {
            // the active environment is found by name: two of one name would
            // make one of them unreachable
            DialogDisplayer.getDefault().notify(new NotifyDescriptor.Message(
                    org.nmox.studio.core.util.PlainDialogs.plain(
                            Bundle.ApiClientTopComponent_environmentNameTaken(name),
                            Bundle.ApiClientTopComponent_messageA11y()),
                    NotifyDescriptor.WARNING_MESSAGE));
            return null;
        }
        return name;
    }

    /** EDT. A new, empty environment, selected; null when the user backed out. */
    private Environment newEnvironment() {
        String name = askEnvironmentName(Bundle.ApiClientTopComponent_newEnvironmentTitle(), "", null);
        Environment fresh = name == null ? null
                : org.nmox.studio.apiclient.api.EnvironmentEdits.add(workspace, name);
        if (fresh == null) {
            return null;
        }
        rebuildEnvironments();
        touch();
        status(Bundle.ApiClientTopComponent_environmentAdded(fresh.name));
        return fresh;
    }

    private void renameEnvironment() {
        Environment env = workspace.active();
        if (env == null) {
            return;
        }
        String name = askEnvironmentName(Bundle.ApiClientTopComponent_renameEnvironmentTitle(), env.name, env);
        if (name == null || !org.nmox.studio.apiclient.api.EnvironmentEdits.rename(workspace, env, name)) {
            return;
        }
        rebuildEnvironments();
        touch();
    }

    private void deleteEnvironment() {
        Environment env = workspace.active();
        if (env == null) {
            return;
        }
        // no undo here: the collection delete's safe-default confirm (Enter lands on No)
        Object answer = DialogDisplayer.getDefault().notify(new NotifyDescriptor(
                // a secret is a variable of the environment too
                Bundle.ApiClientTopComponent_deleteEnvironmentConfirm(env.name,
                        env.variables.size() + env.secrets.size()),
                Bundle.ApiClientTopComponent_deleteEnvironmentTitle(),
                NotifyDescriptor.YES_NO_OPTION, NotifyDescriptor.QUESTION_MESSAGE,
                null, NotifyDescriptor.NO_OPTION));
        if (answer == NotifyDescriptor.YES_OPTION) {
            removeEnvironment(env);
        }
    }

    /** EDT, after the yes: the environment leaves the model, and its secrets leave the keychain. */
    void removeEnvironment(Environment env) {
        if (secretHold > 0) {
            afterHold.add(() -> removeEnvironment(env));
            return;
        }
        if (workspaceReadOnly && !env.secrets.isEmpty()) {
            refuseSecretsReadOnly(Bundle.ApiClientTopComponent_secretsReadOnly(WorkspaceIO.FILENAME));
            return;
        }
        if (!org.nmox.studio.apiclient.api.EnvironmentEdits.delete(workspace, env)) {
            return;
        }
        rebuildEnvironments();
        status(Bundle.ApiClientTopComponent_environmentDeleted(env.name));
        // its secret variables leave the keychain with it (the request
        // delete's rule, v1.200.0), but only AFTER the file is written
        // without the environment: a write that is refused brings it back,
        // and its secrets must still have their values then (commitSecrets).
        // A RENAME needs no such step: a value is filed under the
        // environment's id, not its name.
        commitSecrets(env, org.nmox.studio.apiclient.api.SecretVariables.forgetAll(env));
    }

    /**
     * The Variables dialog: a row per variable, a Secret checkbox on each.
     * It was a text area of KEY=value lines, which could not say "this one
     * is a secret" without printing it.
     *
     * <p>Opening it reads nothing from the keychain. The two things that do
     * (Show secret values, and making a secret plain) come back through the
     * reader below: off the EDT, behind any keychain write still on the save
     * lane, and answered on the EDT.
     */
    private void editVariables(Environment env) {
        VariablesPanel panel = new VariablesPanel(
                org.nmox.studio.apiclient.api.VariableEdits.rows(env),
                secretReader(env), VariablesPanel::askPlain);
        NotifyDescriptor d = new NotifyDescriptor(panel,
                Bundle.ApiClientTopComponent_variablesTitle(env.name),
                NotifyDescriptor.OK_CANCEL_OPTION, NotifyDescriptor.PLAIN_MESSAGE, null, null);
        Workspace opened = workspace;
        sayWhichHaveNoValue(env, panel);
        if (DialogDisplayer.getDefault().notify(d) == NotifyDescriptor.OK_OPTION) {
            panel.commitEdit();
            // not before the keychain has answered a read the dialog asked
            // for: an untick waits on one (VariablesPanel.whenAnswered)
            panel.whenAnswered(() -> closeVariables(opened, env, panel.model().plan(env)));
        }
    }

    /**
     * Tells the dialog which secrets have no value here. The names come from
     * what this machine recorded as stored, which is what Send goes by, so
     * the keychain is not asked and shows no prompt.
     */
    void sayWhichHaveNoValue(Environment env, VariablesPanel panel) {
        File dir = boundDir();
        String environmentId = env.id;
        java.util.Set<String> names = new java.util.LinkedHashSet<>(env.secrets);
        RP.post(() -> {
            awaitKeychain(); // a value set a moment ago may still be on its way in
            names.removeAll(org.nmox.studio.apiclient.api.SecretLedger.defined(dir, environmentId, names));
            SwingUtilities.invokeLater(() -> panel.model().noValue(names));
        });
    }

    /**
     * The Variables dialog's keychain reader: off the EDT, behind any secret
     * edit still on the keychain lane, answered on the EDT.
     */
    java.util.function.BiConsumer<java.util.List<String>, java.util.function.Consumer<Map<String, String>>>
            secretReader(Environment env) {
        File dir = boundDir();
        String environmentId = env.id;
        return (names, answer) -> RP.post(() -> {
            awaitKeychain();
            Map<String, String> values = org.nmox.studio.apiclient.api.SecretVariables.read(
                    dir, environmentId, names);
            SwingUtilities.invokeLater(() -> answer.accept(values));
        });
    }

    /**
     * EDT, on the dialog's OK. The dialog is modal, but a reload is not
     * stopped by that (the file pulse, a re-aim): the rows were then read
     * from an environment the window no longer holds, and applying them
     * would edit an object nothing saves while its keychain changes still
     * ran. Refused, in words.
     */
    void closeVariables(Workspace opened, Environment env,
            org.nmox.studio.apiclient.api.VariableEdits.Plan plan) {
        if (workspace != opened || !workspace.environments.contains(env)) {
            String text = Bundle.ApiClientTopComponent_variablesStale();
            verdict(text, FAIL_RED);
            secretNotice.accept(Bundle.ApiClientTopComponent_variablesTitle(env.name), text);
            return;
        }
        applyVariableEdits(env, plan);
    }

    /**
     * EDT. What the dialog's OK does: the model takes the new plain map and
     * secret names, and {@link #commitSecrets} carries the keychain's half
     * out around a file write made now. A read-only workspace refuses an
     * edit that touches a secret, whole and before the model changes: the
     * first cut dropped the in-memory value and skipped the keychain
     * without a word, and Send then went out with the old value.
     */
    void applyVariableEdits(Environment env, org.nmox.studio.apiclient.api.VariableEdits.Plan plan) {
        if (secretHold > 0) {
            Workspace edited = workspace;
            afterHold.add(() -> closeVariables(edited, env, plan));
            return;
        }
        if (workspaceReadOnly && plan.touchesSecrets(env)) {
            refuseSecretsReadOnly(Bundle.ApiClientTopComponent_secretsReadOnly(WorkspaceIO.FILENAME));
            return;
        }
        // plain in the file until this edit, secret from now on: the value
        // leaves the file, not the file's past
        java.util.List<String> wasInFile = new java.util.ArrayList<>();
        for (String name : plan.secrets()) {
            if (!env.secrets.contains(name) && !blank(env.variables.get(name))) {
                wasInFile.add(name);
            }
        }
        org.nmox.studio.apiclient.api.VariableEdits.apply(env, plan);
        commitSecrets(env, plan.ops());
        if (!wasInFile.isEmpty()) {
            secretNotice.accept(Bundle.ApiClientTopComponent_secretHistoryTitle(),
                    Bundle.ApiClientTopComponent_secretHistory(String.join(", ", wasInFile)));
        }
    }

    // ---- persistence ----

    private File projectDirOrNull() {
        // soft dependency by lookup (ledger 30): a null provider means the
        // rack is absent (plain tests, stripped platform) — no aim to read
        org.nmox.studio.core.spi.ProjectAim aim =
                org.nmox.studio.core.spi.ProjectAim.find();
        if (aim != null) {
            File dir = aim.projectDir();
            if (dir != null && dir.isDirectory()) {
                return dir;
            }
        }
        return null;
    }

    private File projectDir() {
        File dir = projectDirOrNull();
        return dir != null ? dir : new File(System.getProperty("user.home"));
    }

    /** The dir this workspace is bound to — saves and the pulse aim here. */
    private File boundDir() {
        return rebind.boundDir();
    }

    /**
     * Disk half of a load — safe off the EDT.
     *
     * <p>The outcome travels to {@link #applyWorkspace} whole, because the
     * one fact the EDT half cannot work out for itself is whether the file
     * was READ. This used to return a bare workspace and swallow every
     * failure into {@link #starterWorkspace()}: an unreadable
     * {@code .nmoxapi.json} arrived looking exactly like a fresh project,
     * the studio stamped it as its own, and the next edit wrote the starter
     * over it.
     */
    private Loaded readWorkspace(File dir) {
        // before the read: a pull that lands during it stays somebody else's
        org.nmox.studio.core.util.SelfWriteTracker.Stamp seen =
                org.nmox.studio.core.util.SelfWriteTracker.Stamp.of(new File(dir, WorkspaceIO.FILENAME));
        WorkspaceIO.LoadOutcome outcome = WorkspaceIO.loadGuarded(dir);
        // one person's history and active environment (3.4), read on the
        // same thread as the shared file and applied on the EDT with it
        String personal = org.nmox.studio.core.util.PersonalState.read(
                dir, WorkspaceIO.PERSONAL_STUDIO);
        if (outcome.conflicted()) {
            SwingUtilities.invokeLater(() -> balloon(
                    Bundle.ApiClientTopComponent_workspaceConflicted(WorkspaceIO.FILENAME),
                    null, false, null));
        } else if (outcome.newerFormat()) {
            SwingUtilities.invokeLater(() -> balloon(
                    Bundle.ApiClientTopComponent_workspaceNewer(WorkspaceIO.FILENAME),
                    null, false, null));
        } else if (outcome.backup() != null) {
            // corrupt file: the IO layer copied it aside BEFORE handing us
            // the empty fallback (the next autosave can't clobber it) — say so
            File backup = outcome.backup();
            SwingUtilities.invokeLater(() -> balloon(
                    Bundle.ApiClientTopComponent_couldNotRead(WorkspaceIO.FILENAME),
                    Bundle.ApiClientTopComponent_backupKept(backup.getName()),
                    false, null));
        } else if (outcome.unreadable()) {
            // a different failure and a different promise: nothing was read,
            // so nothing is copied aside and nothing will be written over
            SwingUtilities.invokeLater(() -> balloon(
                    Bundle.ApiClientTopComponent_couldNotRead(WorkspaceIO.FILENAME),
                    Bundle.ApiClientTopComponent_workspaceReadOnly(WorkspaceIO.FILENAME),
                    false, null));
        }
        return new Loaded(outcome, personal, seen);
    }

    /** One disk read's result: the shared file's outcome and this person's document. */
    private record Loaded(WorkspaceIO.LoadOutcome outcome, String personal, org.nmox.studio.core.util.SelfWriteTracker.Stamp seen) {
    }

    /** The sentence the strip keeps while the bound file must not be written. */
    private static String readOnlyText(WorkspaceIO.LoadOutcome outcome) {
        if (outcome.conflicted()) {
            return Bundle.ApiClientTopComponent_workspaceConflicted(WorkspaceIO.FILENAME);
        }
        if (outcome.newerFormat()) {
            return Bundle.ApiClientTopComponent_workspaceNewer(WorkspaceIO.FILENAME);
        }
        return Bundle.ApiClientTopComponent_workspaceReadOnly(WorkspaceIO.FILENAME);
    }

    /**
     * The first-run workspace in the reader's own language.
     *
     * <p>The consumer half of the v2.101.0 rule: {@code ApiModel} returns
     * data and knows nothing about words, and the one place a workspace is
     * CREATED reads the bundle. A German walk found this one reading My API
     * / Health check / Local in a fully translated build — English that no
     * l10n gate could see, because it never passed through a bundle at all.
     *
     * <p>Only a NEW workspace is named this way. One already on disk keeps
     * the names it has, because by then they are the user's.
     */
    static Workspace starterWorkspace() {
        return Workspace.starter(Bundle.ApiClientTopComponent_starterCollection(),
                Bundle.ApiClientTopComponent_starterRequest(),
                Bundle.ApiClientTopComponent_starterEnvironment());
    }

    /** (Re)loads the bound project's workspace in place — EDT. */
    private void loadWorkspace() {
        if (secretHold > 0) {
            // a secret edit is between the keychain and the file: a reload
            // now would replace the workspace it was made in before its
            // write was even queued. It runs when the edit has saved.
            afterHold.add(this::loadWorkspace);
            return;
        }
        // the read must see every queued write — a reload racing a save
        // still in flight on the lane must not resurrect the older file
        // (bounded ms drain; see SaveLane.flush)
        SAVES.flush(5, java.util.concurrent.TimeUnit.SECONDS);
        applyWorkspace(readWorkspace(boundDir()), boundDir());
    }

    /**
     * EDT half of a load: binds a read workspace to the UI.
     *
     * <p>A file we never read is never ours. The stamp below belongs to a
     * read that HAPPENED: taking it unconditionally was half of the loss
     * (the never-clobber guard then saw nothing foreign), and the other
     * half is that {@link #save} writes without consulting the stamp at
     * all — so the studio binds READ-ONLY rather than trusting a
     * comparison against bytes it does not hold.
     */
    private void applyWorkspace(Loaded loaded, File dir) {
        WorkspaceIO.LoadOutcome outcome = loaded.outcome();
        if (session.aim(dir)) {
            leaveSignIn();
        }
        workspaceReadOnly = outcome.readOnly();
        readOnlyText = workspaceReadOnly ? readOnlyText(outcome) : "";
        // the stand-in for a conflicted file, or a newer version's that this
        // one cannot read, is EMPTY, never the starter: the starter would
        // claim a collection this project does not have
        workspace = outcome.workspace() != null ? outcome.workspace()
                : outcome.conflicted() || outcome.newerFormat() ? new Workspace() : starterWorkspace();
        WorkspaceIO.applyPersonal(workspace, loaded.personal());
        adoptDefaultEnvironment(workspace);
        // before anything below can show, select or send a request: a token
        // that came in the file is not the request's token (reconcileSecrets)
        Map<Request, String> carried = takeFileTokens(workspace);
        current = null;
        loading = true;
        try {
            // A response belongs to the project it came from. Before
            // v1.171.0 keeping it across a re-aim was merely stale display;
            // with Explain… it became a disclosure path — the button would
            // still be armed with the PREVIOUS project's response body while
            // the user works in a new one. Clear it with the workspace.
            clearResponse();
            // hydration state belongs to the workspace whose ids it names
            hydratedAuth.clear();
            keptTokens.clear();
            homes.clear();
            emptied.clear();
            if (!workspaceReadOnly) {
                selfWrites.noteSync(loaded.seen());
            }
            refreshHistory();
            DefaultComboBoxModel<String> envs = new DefaultComboBoxModel<>();
            workspace.environments.forEach(e -> envs.addElement(e.name));
            envCombo.setModel(envs);
            if (!workspace.activeEnvironment.isEmpty()) {
                envCombo.setSelectedItem(workspace.activeEnvironment);
            }
            rebuildTree();
        } finally {
            loading = false;
        }
        if (workspaceReadOnly) {
            // the strip keeps it: this is the state the window is IN, not a
            // passing notice, and every refused save says it again
            verdict(readOnlyText, Color.GRAY);
        }
        // select the first request so the editor isn't blank
        if (!workspace.collections.isEmpty() && !workspace.collections.get(0).requests.isEmpty()) {
            current = workspace.collections.get(0).requests.get(0);
            restoreSelection();
        }
        reconcileSecrets(workspace, carried);
        if (outcome.workspace() != null) {
            noteFileIds(dir);
        }
        if (workspace.rewriteSecrets && !workspaceReadOnly) {
            // the file has secret variables but says version 1 (a merge), or
            // an environment's id was minted by this load: written back once,
            // so an older release binds it read-only instead of dropping the
            // names, and the next load reads the same id
            workspace.rewriteSecrets = false;
            save();
        }
        sayPlainCredentials();
    }

    /**
     * EDT, after a load of a file that was READ (a starter's ids are minted
     * per load): off the EDT, its request ids are kept, so that a folder
     * another project has taken over can be told from one that merely
     * changed. A load touches nothing else this machine holds: a secret the
     * file no longer lists keeps its value.
     */
    private void noteFileIds(File dir) {
        if (workspaceReadOnly) {
            return;
        }
        java.util.List<String> fileIds = requestIds(workspace);
        KEYCHAIN.post(() -> org.nmox.studio.apiclient.api.SecretLedger.sameProject(dir, fileIds));
    }

    /**
     * EDT, after a load. A workspace an older release wrote, or an import
     * made, keeps its {@code api_key} as a plain variable: plain text in a
     * file the guide says to commit. A load does not move it (a load must
     * never write to a keychain on its own, and the value would vanish from
     * a teammate's file without their doing anything); it SAYS so, names
     * the variables, and the notice opens the Variables dialog, where one
     * tick moves a value.
     *
     * <p>Said once per name per person ({@code Workspace.credentialsSaid},
     * kept with the history outside the project), not once per launch: a
     * variable left plain on purpose is not raised again.
     */
    private void sayPlainCredentials() {
        if (workspaceReadOnly) {
            return; // nothing here can be changed until the file can be written
        }
        java.util.List<String> fresh = new java.util.ArrayList<>(
                org.nmox.studio.apiclient.api.SecretVariables.plainCredentials(workspace));
        fresh.removeAll(workspace.credentialsSaid);
        if (fresh.isEmpty()) {
            return;
        }
        workspace.credentialsSaid.addAll(fresh);
        savePersonal();
        credentialsNotice.accept(Bundle.ApiClientTopComponent_plainCredentialsTitle(),
                Bundle.ApiClientTopComponent_plainCredentialsDetail(String.join(", ", fresh)));
    }

    /** Shows the plain-credentials notice; a field so a headless test can read what was said. */
    java.util.function.BiConsumer<String, String> credentialsNotice =
            (title, detail) -> balloon(title, detail, false, e -> editPlainCredentials());

    /**
     * EDT, on the notice's click: the Variables dialog of an environment
     * that HAS such a variable, the active one first. The dialog's title
     * names the environment, so opening another than the selector shows is
     * said, not sprung.
     */
    private void editPlainCredentials() {
        Environment active = workspace.active();
        java.util.List<Environment> order = new java.util.ArrayList<>();
        if (active != null) {
            order.add(active);
        }
        order.addAll(workspace.environments);
        for (Environment env : order) {
            for (String name : env.variables.keySet()) {
                if (!env.secrets.contains(name)
                        && org.nmox.studio.apiclient.api.CredentialNames.looksLikeCredential(name)) {
                    editVariables(env);
                    return;
                }
            }
        }
        editEnvironment(); // they were dealt with meanwhile: the door still opens
    }

    /**
     * EDT, first thing after a read: every token that ARRIVED IN THE FILE is
     * taken off the model, before the first request is selected. Whether it
     * may be used is decided off the EDT ({@link #reconcileSecrets}); until
     * then the request has the token this machine saved for it, or none.
     * Taken after the selection, the selection's own keychain look-up could
     * see the file's token on the model, skip the read, and leave the
     * request marked as looked up with nothing: the next save would then
     * have cleared the person's own token.
     */
    private static Map<Request, String> takeFileTokens(Workspace ws) {
        Map<Request, String> carried = new java.util.LinkedHashMap<>();
        for (var c : ws.collections) {
            for (Request r : c.requests) {
                if (r.authToken != null && !r.authToken.isEmpty()) {
                    carried.put(r, r.authToken);
                    r.authToken = "";
                }
            }
        }
        return carried;
    }

    /**
     * Off-EDT keychain reconciliation for a freshly loaded workspace
     * (v1.97.0): each request's real auth token lives in the OS keychain
     * keyed by its id. A pre-v1.97.0 file carries a plaintext {@code
     * authToken} that {@link WorkspaceIO} left on the model as a
     * migration carrier — move it into the keychain and rewrite the file
     * without it. Every keyring call is off the EDT (it may block on OS
     * calls); the shown request's field is refreshed back on the EDT.
     */
    private void reconcileSecrets(Workspace ws, Map<Request, String> carried) {
        // v1.201.0: every other request hydrates LAZILY on first display or
        // use: the old bulk read here consulted every keychain entry at tab
        // open, firing a macOS password prompt at startup after any binary
        // change (upgrades)
        if (carried.isEmpty()) {
            return;
        }
        File dir = boundDir();
        boolean writable = !workspaceReadOnly;
        Map<Request, String> arrivedFor = new java.util.HashMap<>();
        carried.keySet().forEach(r -> arrivedFor.put(r, originNow(r)));
        RP.post(() -> {
            // It never REPLACES a token this machine holds. A review wrote
            // "authToken" into a shared file under an existing request id:
            // the load stored it over the person's own token, the file was
            // rewritten without it, and the next Send used the attacker's
            // token under the approval the person's own had earned. So:
            // into an EMPTY slot it is adopted, as a pre-v1.97.0 file's
            // always was, with no history of its own (it is asked about, or
            // not, like any token that has been nowhere); where a token is
            // already saved, here or by an older release, it is dropped.
            // A keychain that gives nothing (locked, denied) is not an empty
            // slot: the ledger remembers that there was one.
            // Either way the person is told, and the file is rewritten
            // without it.
            Map<Request, String> adopted = new java.util.LinkedHashMap<>();
            java.util.List<String> notUsed = new java.util.ArrayList<>();
            java.util.Set<Request> stored = new java.util.HashSet<>();
            carried.forEach((r, token) -> {
                if (org.nmox.studio.apiclient.api.ApiSecrets.holdsToken(dir, r.id)
                        || org.nmox.studio.apiclient.api.SecretLedger.tokens(dir, r.id).saved()
                        || olderTokenWaits(dir, r.id)) {
                    notUsed.add(r.name);
                } else {
                    if (org.nmox.studio.apiclient.api.SavedTokens.store(dir, r.id, token, arrivedFor.get(r))
                            == org.nmox.studio.apiclient.api.SavedTokens.Result.SAVED) {
                        stored.add(r);
                    }
                    adopted.put(r, token);
                }
            });
            SwingUtilities.invokeLater(() -> {
                if (workspace != ws) {
                    return;
                }
                java.util.List<String> used = new java.util.ArrayList<>();
                adopted.forEach((r, token) -> {
                    if (r.authToken == null || r.authToken.isEmpty()) {
                        r.authToken = token;
                        homes.put(r, new Home(token, arrivedFor.get(r)));
                        if (stored.contains(r)) {
                            keptTokens.put(r, token);
                        }
                    }
                    // the in-memory value IS the truth now: no read needed
                    hydratedAuth.add(r);
                    used.add(r.name);
                });
                save(); // rewrites .nmoxapi.json without any authToken
                if (current != null && authField != null) {
                    withLoading(() -> authField.setText(current.authToken));
                    refreshTokenNote();
                }
                String leaving = writable ? " " + Bundle.ApiClientTopComponent_fileTokenLeaving(WorkspaceIO.FILENAME) : "";
                if (!notUsed.isEmpty()) {
                    secretNotice.accept(Bundle.ApiClientTopComponent_fileTokenTitle(WorkspaceIO.FILENAME),
                            Bundle.ApiClientTopComponent_fileTokenNotUsed(String.join(", ", notUsed)) + leaving);
                }
                if (!used.isEmpty()) {
                    secretNotice.accept(Bundle.ApiClientTopComponent_fileTokenTitle(WorkspaceIO.FILENAME),
                            Bundle.ApiClientTopComponent_fileTokenAdopted(String.join(", ", used)) + leaving);
                }
            });
        });
    }

    private void touch() {
        if (!loading) {
            saveDebounce.restart();
        }
    }

    /**
     * EDT: writes this person's history and active environment (3.4) — the
     * state a Send or an environment pick changes. Those gestures used to
     * rewrite the committed {@code .nmoxapi.json} every time, so two people
     * sharing a project conflicted on every merge over state neither meant
     * to share; now they touch only {@code core.util.PersonalState}. The
     * snapshot is taken here (the model is EDT-confined) and the write
     * rides the save lane. It is written even while the shared file is
     * read-only: it is not that file.
     */
    private void savePersonal() {
        File dir = boundDir();
        String json = WorkspaceIO.personalJson(workspace);
        SAVES.save(() -> {
            try {
                org.nmox.studio.core.util.PersonalState.write(dir, WorkspaceIO.PERSONAL_STUDIO, json);
            } catch (java.io.IOException ex) {
                java.util.logging.Logger.getLogger(ApiClientTopComponent.class.getName())
                        .log(java.util.logging.Level.WARNING,
                                "API Studio could not keep its history for " + dir, ex);
            }
        });
    }

    /**
     * The active environment is one person's choice, so a teammate's clone
     * arrives with none (3.4). The combo shows the first environment in
     * that case, so the workspace resolves {@code {{vars}}} against the
     * one on screen instead of against nothing.
     */
    static void adoptDefaultEnvironment(Workspace w) {
        if (w.active() == null && !w.environments.isEmpty()) {
            w.activeEnvironment = w.environments.get(0).name;
        }
    }

    /** Save-lane-thread confined — only {@link #writeSnapshot} touches it. */
    private boolean saveFailureNotified;

    /**
     * EDT: snapshots the workspace to JSON here (the model is
     * EDT-confined) and hands the write to the save lane — the EDT never
     * touches the disk (debt #16). The target binds NOW to the bound
     * dir, not the live rack aim: during a re-aim the debounced edits
     * still belong to the project they were made in.
     */
    private void save() {
        save(null);
    }

    /** EDT: the write a secret edit is waiting on. It goes out now, and reports how it went. */
    private void saveNow(java.util.concurrent.CompletableFuture<Written> written) {
        saveDebounce.stop();
        saveHeld = false;
        save(written);
    }

    /**
     * @param written completed, on the save lane, with what became of the
     *        write; null for an ordinary save, which nobody waits on
     */
    private void save(java.util.concurrent.CompletableFuture<Written> written) {
        if (workspaceReadOnly) {
            // the bound .nmoxapi.json exists and could not be read, so the
            // workspace above is a stand-in: writing it would replace every
            // collection, environment and history row with a starter.
            // Measured through this exact path on an over-cap file:
            // 9,437,184 bytes became 550. The refusal speaks rather than
            // failing silently. (3.4: the same holds for a file holding git's
            // merge conflict and one a newer version wrote — each says which.)
            verdict(readOnlyText, Color.GRAY);
            if (written != null) {
                written.complete(Written.REFUSED);
            }
            return;
        }
        if (written == null && secretHold > 0) {
            // a secret edit's values are still on their way into the
            // keychain: a write now could drop one from the file first
            saveHeld = true;
            return;
        }
        File target = new File(boundDir(), WorkspaceIO.FILENAME);
        String json = WorkspaceIO.toJson(workspace);
        // the shared file no longer carries the history or the active
        // environment (3.4); writing this person's copy with every shared
        // save is what lets a pre-3.4 file's legacy rows move over before
        // the shared write drops them
        savePersonal();
        // What the keychain owes this save is worked out on the EDT (the
        // model is EDT-confined) and pushed off it, on the same lane BEFORE
        // the file write, so the secret is durable before the tokenless JSON
        // lands. Only a token that is another one than the slot holds, and
        // an EMPTY one only where the person emptied the field (tokenPush).
        java.util.List<TokenPush> pushes = new java.util.ArrayList<>();
        java.util.List<String> held = new java.util.ArrayList<>();
        for (var c : workspace.collections) {
            for (Request r : c.requests) {
                TokenPush push = tokenPush(r);
                if (push != null) {
                    pushes.add(push);
                } else if (keptTokens.containsKey(r)) {
                    held.add(r.id);
                }
            }
        }
        java.util.List<String> fileIds = requestIds(workspace);
        SAVES.save(() -> {
            Written how = Written.FAILED;
            try {
                pushes.forEach(push -> push(target.getParentFile(), push));
                // a request with a token of its own here no longer looks at
                // what an older release kept for its id: cleared later, it
                // stays cleared. For one that was read and not typed that is
                // written down here, once, and only if it is really in this
                // folder's slot
                java.util.List<String> kept = new java.util.ArrayList<>();
                for (String id : org.nmox.studio.apiclient.api.SecretLedger.unsettled(target.getParentFile(), held)) {
                    if (org.nmox.studio.apiclient.api.ApiSecrets.holdsToken(target.getParentFile(), id)) {
                        kept.add(id);
                    }
                }
                org.nmox.studio.apiclient.api.SecretLedger.settle(target.getParentFile(), kept);
                how = writeSnapshot(target, json);
                if (how == Written.WRITTEN) {
                    // what this window wrote is this folder's project, unless
                    // the folder was found to hold another one (a yes says so)
                    org.nmox.studio.apiclient.api.SecretLedger.sameProject(target.getParentFile(), fileIds);
                }
            } finally {
                if (written != null) {
                    written.complete(how);
                }
            }
        });
    }

    /** How the workspace file is written. */
    interface FileWrite {
        void write(java.nio.file.Path target, String content) throws java.io.IOException;
    }

    /** {@code AtomicFiles.writeString}; a field so a test can make the write fail. */
    volatile FileWrite fileWriter = org.nmox.studio.core.util.AtomicFiles::writeString;

    /**
     * Save lane only: the write and its self-stamp are ONE task, so a
     * pulse verdict (also lane-ordered — see SaveLane.classify) can
     * never observe the write without the stamp.
     */
    private Written writeSnapshot(File target, String json) {
        // 3.4: the load checked the file; nothing checked it again before a
        // write, so a `git pull` landing a conflict after the bind was
        // replaced by this window's pre-merge copy on the next edit or
        // Send. Asked here, on the lane, immediately before the write.
        org.nmox.studio.core.util.SelfWriteTracker.OnDisk onDisk = selfWrites.beforeWrite(
                target, org.nmox.studio.core.util.BoundedReads.DEFAULT_MAX_BYTES);
        if (onDisk != org.nmox.studio.core.util.SelfWriteTracker.OnDisk.OURS) {
            SwingUtilities.invokeLater(() -> writeRefused(onDisk));
            return Written.REFUSED;
        }
        try {
            fileWriter.write(target.toPath(), json);
            selfWrites.noteSync(target);
            saveFailureNotified = false;
            return Written.WRITTEN;
        } catch (Exception ex) {
            // a failed autosave never interrupts editing — but a chronically
            // failing one must not lose work silently: warn once per streak
            java.util.logging.Logger.getLogger(ApiClientTopComponent.class.getName())
                    .log(java.util.logging.Level.WARNING, "API workspace autosave failed", ex);
            if (!saveFailureNotified) {
                saveFailureNotified = true;
                org.openide.awt.NotificationDisplayer.getDefault().notify(
                        Bundle.ApiClientTopComponent_cannotSave(),
                        javax.swing.UIManager.getIcon("OptionPane.warningIcon"),
                        Bundle.ApiClientTopComponent_notPersisted(ex.getMessage()),
                        null);
            }
            return Written.FAILED;
        }
    }

    /**
     * EDT: a save found somebody else's bytes on disk and wrote nothing. The
     * Task Board's rule: say so and read the file as it is now — a
     * conflicted one binds read-only (its own balloon and strip say why),
     * a merely changed one comes back writable, and the edit that could
     * not be written is named as lost rather than left to look saved.
     */
    private void writeRefused(org.nmox.studio.core.util.SelfWriteTracker.OnDisk onDisk) {
        saveDebounce.stop();
        loadWorkspace();
        if (onDisk == org.nmox.studio.core.util.SelfWriteTracker.OnDisk.CHANGED) {
            String detail = Bundle.ApiClientTopComponent_notWrittenReloaded();
            verdict(detail, Color.GRAY);
            balloon(Bundle.ApiClientTopComponent_changedOnDisk(WorkspaceIO.FILENAME),
                    detail, false, null);
        }
    }

    private void attachRackListener() {
        org.nmox.studio.core.spi.ProjectAim aim =
                org.nmox.studio.core.spi.ProjectAim.find();
        if (aim == null) {
            return; // rack absent (plain tests): no project switches to follow
        }
        aim.addListener(rackListener);
        rackListenerAttached = true;
    }

    /**
     * The ambient aim selection (tech-debt ledger 72, closed v2.186.0).
     * Until this window published one, pressing ^F6 or opening the Team
     * menu while API Studio was focused greyed for every project kind:
     * those actions read the global selection and this tab offered none.
     * {@code core.util.AimFollower} owns the whole v1.45.0 discipline —
     * publish only while SHOWING (so a hidden default-open tab resolves
     * nothing at boot), attach and detach with the hooks, equality-
     * guarded off-EDT resolution — and finds the rack through
     * {@code core.spi.ProjectAim}, so this module gains no rack
     * dependency (v1.46.0's law, pinned by RackSoftDependencyTest).
     */
    private org.nmox.studio.core.util.AimFollower aimFollower =
            newAimFollower(org.nmox.studio.core.spi.ProjectAim::find);

    /** One home for the sink, so the test seam cannot drift from production. */
    private org.nmox.studio.core.util.AimFollower newAimFollower(
            java.util.function.Supplier<org.nmox.studio.core.spi.ProjectAim> aim) {
        return new org.nmox.studio.core.util.AimFollower(
                n -> setActivatedNodes(new org.openide.nodes.Node[]{n}), aim);
    }

    /**
     * Test seam: follow a stand-in provider. This module keeps no rack on
     * its classpath by design, so its tests cannot register a real one —
     * and registering a fake one in the default Lookup would contradict
     * RackSoftDependencyTest, which pins that absence.
     */
    void followAimForTest(
            java.util.function.Supplier<org.nmox.studio.core.spi.ProjectAim> aim) {
        aimFollower = newAimFollower(aim);
    }

    @Override
    protected void componentShowing() {
        aimFollower.showing();
    }

    @Override
    protected void componentHidden() {
        aimFollower.hidden();
    }

    /** The initial load happened; re-opens rely on onProjectReaimed instead. */
    private boolean loadedOnce;

    @Override
    public void componentOpened() {
        if (!loadedOnce) {
            // first open after construction: load the bound project's file
            // exactly once. onProjectReaimed can't do it — its equality
            // guard sees the ctor-time aim as "already bound" and skips.
            // Must run before the serving bridge attaches: its offers read
            // the workspace.
            loadedOnce = true;
            loadWorkspace();
        }
        if (!rackListenerAttached) {
            attachRackListener();
        }
        if (servingBridge == null) {
            org.nmox.studio.core.spi.LiveServings servings =
                    org.nmox.studio.core.spi.LiveServings.find();
            if (servings != null) {
                servingBridge = new org.nmox.studio.apiclient.api.ServingBridge(
                        servings, this::onServings);
            }
            // null: rack absent (plain tests, stripped platform) — no
            // offers, no loss
        }
        if (servingBridge != null) {
            servingBridge.attach();
        }
        // a server already running when the tab opens is seen too
        pokeServingBridge();
        restartFilePulse();
        onProjectReaimed(); // the aim may have moved while the tab was closed
    }

    @Override
    public void componentClosed() {
        if (run != null) {
            // Cancel goes with the tab, so nothing may go on being sent
            org.nmox.studio.apiclient.api.CollectionRun over = run;
            abandonRun();
            runPanel.show(over.rows());
            sendButton.setText(Bundle.ApiClientTopComponent_send());
            String stopped = Bundle.ApiClientTopComponent_runStopped(over.name(), over.sent(), over.total(), over.passed());
            verdict(stopped, FAIL_RED);
            org.openide.awt.StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(stopped));
        }
        // detaches too, and resets the equality guard so a reopen
        // re-publishes even the same aim
        aimFollower.closed();
        leaveSignIn();
        if (servingBridge != null) {
            servingBridge.detach();
        }
        if (rackListenerAttached) {
            org.nmox.studio.core.spi.ProjectAim aim =
                    org.nmox.studio.core.spi.ProjectAim.find();
            if (aim != null) {
                aim.removeListener(rackListener);
            }
            rackListenerAttached = false;
        }
        if (filePulse != null) {
            filePulse.stop();
            filePulse = null;
        }
        // Save ONLY when edits are pending (debounce armed = dirty; the
        // onProjectReaimed idiom). The old unconditional save round-
        // tripped the file through the unknown-key-dropping parser, so
        // a no-op open/close of the tab silently erased any fields a
        // NEWER NMOX version had written into .nmoxapi.json.
        boolean dirty = saveDebounce.isRunning();
        saveDebounce.stop();
        if (dirty) {
            save();
            // the queued write must land before the window system forgets
            // us — a bounded synchronous drain is the simplest correct
            // close flush (the lane only carries ms-scale local writes)
            SAVES.flush(5, java.util.concurrent.TimeUnit.SECONDS);
        }
    }

    // ---- following the rack's aim ----

    /**
     * EDT, from every rack projectChanged (and from componentOpened, to
     * catch aims that moved while the tab was closed). Until v1.35.0 the
     * workspace and pulse bound at componentOpened only, so a mid-session
     * re-aim left API Studio on the old project — this closes that gap.
     * The storm laws live in the tested {@link
     * org.nmox.studio.apiclient.api.ProjectRebind} core: re-aiming to the
     * same dir is a no-op, an event storm for one aim is one load, the
     * newest aim always wins. Edits pending in the debounce belong to the
     * OLD project, so they force-save there first (the componentClosed
     * semantics — save() targets the bound dir); the new workspace reads
     * off the EDT and binds back on it; the pulse restarts on the new
     * file with fresh self-write stamps; and the serving bridge refreshes
     * so the {{baseUrl}} offer re-evaluates for the new project (its
     * guard keys include the project dir).
     */
    private void onProjectReaimed() {
        if (secretHold > 0) {
            // as in loadWorkspace: the edit in flight belongs to the project
            // still bound, and saves there before the aim moves
            afterHold.add(this::onProjectReaimed);
            return;
        }
        File aimed = projectDir();
        if (!rebind.shouldLoad(aimed)) {
            return; // same aim, or this load is already in flight
        }
        if (saveDebounce.isRunning()) {
            saveDebounce.stop();
            save(); // boundDir() is still the old project's — see save()
            // an A→B→A bounce reads A's file below: the read must see the
            // write we just queued, so drain the lane before dispatching it
            SAVES.flush(5, java.util.concurrent.TimeUnit.SECONDS);
        }
        RP.post(() -> {
            Loaded loaded = readWorkspace(aimed);
            SwingUtilities.invokeLater(() -> whenSecretsSettle(() -> {
                if (!rebind.shouldApply(aimed, projectDir())) {
                    return; // re-aimed again while reading — the newer aim wins
                }
                applyWorkspace(loaded, aimed);
                restartFilePulse();
                pokeServingBridge();
            }));
        });
    }

    /** (Re)aims the pulse at the bound project's file; closed tab, no pulse. */
    private void restartFilePulse() {
        if (filePulse != null) {
            filePulse.stop();
            filePulse = null;
        }
        if (!isOpened()) {
            return;
        }
        filePulse = new org.nmox.studio.core.util.FilePulse(
                new File(boundDir(), WorkspaceIO.FILENAME),
                this::onWorkspaceFileChanged);
        filePulse.start(
                org.nmox.studio.core.util.FilePulse.DEFAULT_INTERVAL_MS);
    }

    /** A fresh registry snapshot, taken off the EDT — offers re-evaluate. */
    private void pokeServingBridge() {
        org.nmox.studio.apiclient.api.ServingBridge bridge = servingBridge;
        if (bridge == null) {
            return;
        }
        RP.post(bridge::refresh);
    }

    // ---- the {{baseUrl}} offer ----

    /** EDT, with a fresh registry snapshot: at most one balloon per (url+project). */
    private void onServings(java.util.List<org.nmox.studio.core.spi.LiveServings.Serving> servings) {
        org.nmox.studio.apiclient.api.BaseUrlOffer.Offer offer =
                org.nmox.studio.apiclient.api.BaseUrlOffer.shouldOffer(
                        servings, projectDirOrNull(), workspace, offeredBaseUrls);
        if (offer == null) {
            return;
        }
        offeredBaseUrls.add(offer.guardKey()); // offered is offered, accepted or not
        String detail = offer.createEnvironment()
                ? Bundle.ApiClientTopComponent_offerCreateEnvironment(offer.envName(), offer.key())
                : Bundle.ApiClientTopComponent_offerSetVariable(offer.key(), offer.envName());
        balloon(Bundle.ApiClientTopComponent_serverRunning(offer.url()), detail, true,
                e -> applyOffer(offer));
    }

    /** EDT, on balloon click: writes through the model and the normal save path. */
    private void applyOffer(org.nmox.studio.apiclient.api.BaseUrlOffer.Offer offer) {
        if (offer.createEnvironment()) {
            if (!workspace.environments.isEmpty()) {
                return; // environments appeared since the offer — don't second-guess them
            }
            Environment fresh = new Environment();
            fresh.name = offer.envName();
            fresh.variables.put(offer.key(), offer.url());
            workspace.environments.add(fresh);
            workspace.activeEnvironment = fresh.name;
            rebuildEnvironments();
        } else {
            Environment env = null;
            for (Environment candidate : workspace.environments) {
                if (candidate.name.equals(offer.envName())) {
                    env = candidate;
                }
            }
            if (env == null || org.nmox.studio.apiclient.api.BaseUrlOffer.hasBaseUrl(env)) {
                return; // renamed or set by hand since the offer — never clobber
            }
            env.variables.put(offer.key(), offer.url());
        }
        touch();
    }

    // ---- foreign .nmoxapi.json edits ----

    /**
     * Pulse thread: the workspace file's stamp moved. Our own saves are
     * filtered by the tracker, and the authoritative re-check rides the
     * save lane — it queues BEHIND any write+stamp pair the tick may
     * have raced, so a save mid-landing never counts as foreign (writes
     * used to run on the EDT, where the EDT re-check alone sufficed;
     * off-EDT writes need the lane ordering — debt #16). Edits pending
     * in the save debounce are never clobbered silently — those get the
     * Reload? balloon instead.
     */
    private void onWorkspaceFileChanged(long mtime, long size) {
        if (!selfWrites.isForeign(mtime, size)) {
            return;
        }
        SAVES.classify(() -> {
            if (!selfWrites.isForeign(mtime, size)) {
                return; // our own save, caught mid-landing by the tick
            }
            SwingUtilities.invokeLater(() -> onForeignWorkspaceEdit(mtime, size));
        });
    }

    /** EDT, after the lane-ordered verdict said "foreign": react once. */
    private void onForeignWorkspaceEdit(long mtime, long size) {
        if (!selfWrites.isForeign(mtime, size)) {
            return; // our save landed between the verdict and this dispatch
        }
        if (workspaceReadOnly) {
            // a read-only bind has nothing it may save, so edits pending in
            // the debounce are not the user's to lose: the file changed —
            // a merge conflict resolved in git, a newer file replaced, a
            // permission fixed — so read it again and let it say what it is
            saveDebounce.stop();
            loadWorkspace();
            if (!workspaceReadOnly) {
                balloon(Bundle.ApiClientTopComponent_reloaded(WorkspaceIO.FILENAME),
                        Bundle.ApiClientTopComponent_pickedUpChanges(), true, null);
            }
        } else if (saveDebounce.isRunning()) {
            // the pending save must not land on the file that just changed
            // (3.4: it did, on a conflicted one): stop it; the edits stay on
            // screen until the user reloads, and a further edit's save is
            // refused by writeSnapshot's check rather than written over it
            saveDebounce.stop();
            balloon(Bundle.ApiClientTopComponent_changedOnDisk(WorkspaceIO.FILENAME),
                    Bundle.ApiClientTopComponent_unsavedEditsReload(),
                    false, e -> {
                        saveDebounce.stop();
                        loadWorkspace();
                    });
        } else {
            loadWorkspace();
            if (!workspaceReadOnly) {
                balloon(Bundle.ApiClientTopComponent_reloaded(WorkspaceIO.FILENAME),
                        Bundle.ApiClientTopComponent_pickedUpChanges(), true, null);
            }
            // The file really did change — but if it STILL cannot be read we
            // have picked up nothing, and saying so would be the window
            // claiming a workspace it does not hold. applyWorkspace has
            // already put the read-only verdict back on the strip, and this
            // path is how the workspace returns by itself the moment the
            // file becomes readable again (the InfraDesigner shape).
        }
    }

    /** Balloons, the Contract Studio shape — plus an optional click action. */
    private static void balloon(String title, String detail, boolean ok,
            java.awt.event.ActionListener action) {
        javax.swing.Icon icon = javax.swing.UIManager.getIcon(
                ok ? "OptionPane.informationIcon" : "OptionPane.warningIcon");
        org.openide.awt.NotificationDisplayer.getDefault().notify(
                title, icon, detail == null ? "" : detail, action,
                ok ? org.openide.awt.NotificationDisplayer.Priority.LOW
                        : org.openide.awt.NotificationDisplayer.Priority.NORMAL);
    }

    private static String humanBytes(long b) {
        return b >= 1_000_000 ? org.nmox.studio.core.util.Numbers.display(b / 1_000_000.0, 1) + " MB"
                : b >= 1_000 ? (b / 1_000) + " KB" : b + " B";
    }

    /** A one-liner document listener that runs a callback on any edit. */
    static final class SimpleDoc implements javax.swing.event.DocumentListener {
        private final Runnable onChange;

        SimpleDoc(Runnable onChange) {
            this.onChange = onChange;
        }

        @Override
        public void insertUpdate(javax.swing.event.DocumentEvent e) {
            onChange.run();
        }

        @Override
        public void removeUpdate(javax.swing.event.DocumentEvent e) {
            onChange.run();
        }

        @Override
        public void changedUpdate(javax.swing.event.DocumentEvent e) {
            onChange.run();
        }
    }
}
