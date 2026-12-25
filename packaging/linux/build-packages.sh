#!/bin/bash
# Builds the Linux distribution artifacts from the Maven output:
#   - NMOX-Studio-<version>-linux.tar.gz   (universal: extract & run)
#   - nmox-studio_<version>_all.deb        (Debian/Ubuntu, when dpkg-deb exists)
#
#   ./packaging/linux/build-packages.sh [version]
set -euo pipefail

cd "$(dirname "$0")/../.."
VERSION="${1:-$(date +%Y.%m.%d)}"
APP_INPUT="application/target/nmoxstudio"
DIST="application/target/dist"

[ -d "$APP_INPUT" ] || { echo "ERROR: $APP_INPUT missing - run 'mvn package -DskipTests' first"; exit 1; }
mkdir -p "$DIST"

echo "==> tar.gz"
TAR_STAGE="$DIST/linux-tar"
rm -rf "$TAR_STAGE"
mkdir -p "$TAR_STAGE/nmox-studio-$VERSION"
cp -R "$APP_INPUT"/. "$TAR_STAGE/nmox-studio-$VERSION/"
chmod +x "$TAR_STAGE/nmox-studio-$VERSION/bin/nmoxstudio" \
         "$TAR_STAGE/nmox-studio-$VERSION/platform/lib/nbexec" 2>/dev/null || true
# `nmox .` from a terminal, like `code .` - see packaging/linux/nmox. In the
# tarball it is bin/nmox; link it into your PATH (~/.local/bin) to use it.
install -m 755 packaging/linux/nmox "$TAR_STAGE/nmox-studio-$VERSION/bin/nmox"
./packaging/tools/bundle-jre.sh "$TAR_STAGE/nmox-studio-$VERSION"
./packaging/tools/bundle-typescript.sh "$TAR_STAGE/nmox-studio-$VERSION"
tar -czf "$DIST/NMOX-Studio-${VERSION}-linux.tar.gz" -C "$TAR_STAGE" "nmox-studio-$VERSION"
echo "    $DIST/NMOX-Studio-${VERSION}-linux.tar.gz"

if ! command -v dpkg-deb >/dev/null; then
    echo "==> dpkg-deb not available (not on Debian/Ubuntu); skipping .deb"
    exit 0
fi

echo "==> .deb"
DEB_STAGE="$DIST/deb"
rm -rf "$DEB_STAGE"
mkdir -p "$DEB_STAGE/DEBIAN" \
         "$DEB_STAGE/opt/nmox-studio" \
         "$DEB_STAGE/usr/bin" \
         "$DEB_STAGE/usr/share/applications" \
         "$DEB_STAGE/usr/share/icons/hicolor/512x512/apps" \
         "$DEB_STAGE/usr/share/icons/hicolor/128x128/apps"

cp -R "$APP_INPUT"/. "$DEB_STAGE/opt/nmox-studio/"
chmod +x "$DEB_STAGE/opt/nmox-studio/bin/nmoxstudio" \
         "$DEB_STAGE/opt/nmox-studio/platform/lib/nbexec" 2>/dev/null || true
# reuse the runtime already jlinked for the tar.gz; conf line comes with it
cp -R "$TAR_STAGE/nmox-studio-$VERSION/jre" "$DEB_STAGE/opt/nmox-studio/jre"
# and the TypeScript beside it; a build on a system with none has none to copy
if [ -d "$TAR_STAGE/nmox-studio-$VERSION/nmoxstudio/typescript" ]; then
    cp -R "$TAR_STAGE/nmox-studio-$VERSION/nmoxstudio/typescript" "$DEB_STAGE/opt/nmox-studio/nmoxstudio/typescript"
fi
cp "$TAR_STAGE/nmox-studio-$VERSION/etc/nmoxstudio.conf" \
   "$DEB_STAGE/opt/nmox-studio/etc/nmoxstudio.conf"
cp packaging/icons/nmox-studio-512.png "$DEB_STAGE/usr/share/icons/hicolor/512x512/apps/nmox-studio.png"
cp packaging/icons/nmox-studio-128.png "$DEB_STAGE/usr/share/icons/hicolor/128x128/apps/nmox-studio.png"

cat > "$DEB_STAGE/usr/bin/nmox-studio" <<'WRAPPER'
#!/bin/sh
exec /opt/nmox-studio/bin/nmoxstudio "$@"
WRAPPER
chmod 755 "$DEB_STAGE/usr/bin/nmox-studio"

# The terminal command: /usr/bin/nmox -> /opt/nmox-studio/bin/nmox, which
# backgrounds the IDE and returns (nmox-studio above stays in the
# foreground - the menu entry runs it). The script resolves the link.
install -m 755 packaging/linux/nmox "$DEB_STAGE/opt/nmox-studio/bin/nmox"
ln -s /opt/nmox-studio/bin/nmox "$DEB_STAGE/usr/bin/nmox"

# The menu entry speaks every language the IDE speaks: freedesktop reads
# Comment[xx]/GenericName[xx] for the session locale and falls back to the
# bare key. The heredoc is unquoted, so no value here may carry $ or a
# backtick — DesktopEntryLanguagesTest holds that along with the coverage.
#
# Opening a folder from the file manager (3.1.0). Exec runs /usr/bin/nmox,
# not nmox-studio: nmox turns a folder into --aim (File > Open Folder...'s
# verb) and a file into --open, where nmox-studio would hand the platform a
# bare path and a manifest-less folder would open as a raw explorer tab. It
# returns at once and the IDE carries on (with no arguments it just starts
# the IDE, which is what the menu entry wants). %F: local paths, any number.
#
# MimeType=inode/directory puts NMOX Studio in the file manager's "Open With"
# for a folder, and is NOT meant to make it the default folder handler. Per
# the freedesktop MIME-apps spec, the default for a type comes from the
# [Default Applications] of the mimeapps.list files (the user's, then
# $XDG_CURRENT_DESKTOP-mimeapps.list and the system's); a desktop entry's
# MimeType only ADDS an association. The major desktops ship a default for
# inode/directory in those files (GNOME's names Nautilus, KDE's Dolphin), so
# the file manager stays the default there. Only where no mimeapps.list
# names one - a bare window manager - does the spec fall back to the
# associations, in an order it leaves open, and there any app claiming
# folders can come first (VS Code's code.desktop claims inode/directory the
# same way); `xdg-mime default <file-manager>.desktop inode/directory`
# settles it. The spec has no key meaning "never the default" (KDE's old
# InitialPreference ranking was never part of it), so there is no line to
# add that would promise more. OpenFolderFromOsGateTest holds these lines.
cat > "$DEB_STAGE/usr/share/applications/nmox-studio.desktop" <<DESKTOP
[Desktop Entry]
Type=Application
Name=NMOX Studio
GenericName=Web IDE
GenericName[es]=IDE web
GenericName[fr]=EDI web
GenericName[de]=Web-IDE
GenericName[ru]=Веб-IDE
GenericName[uk]=Веб-IDE
GenericName[pl]=Webowe IDE
GenericName[pt]=IDE web
GenericName[id]=IDE web
GenericName[tl]=Web IDE
GenericName[vi]=IDE web
GenericName[zh]=Web 集成开发环境
GenericName[hi]=वेब IDE
GenericName[he]=סביבת פיתוח לווב
GenericName[ar]=بيئة تطوير للويب
Comment=The web development task rack
Comment[es]=El rack de tareas para el desarrollo web
Comment[fr]=Le rack de tâches pour le développement web
Comment[de]=Das Task-Rack für die Webentwicklung
Comment[ru]=Стойка задач для веб-разработки
Comment[uk]=Стійка задач для веброзробки
Comment[pl]=Stojak zadań dla programowania webowego
Comment[pt]=O rack de tarefas para o desenvolvimento web
Comment[id]=Rak tugas untuk pengembangan web
Comment[tl]=Ang rack ng gawain para sa web development
Comment[vi]=Giá tác vụ cho phát triển web
Comment[zh]=面向 Web 开发的任务机架
Comment[hi]=वेब विकास के लिए टास्क रैक
Comment[he]=ראק המשימות לפיתוח ווב
Comment[ar]=راك المهام لتطوير الويب
Exec=/usr/bin/nmox %F
Icon=nmox-studio
Terminal=false
Categories=Development;IDE;WebDevelopment;
MimeType=inode/directory;
StartupWMClass=NMOX Studio
DESKTOP

# Suggests, not Recommends (3.15.0). apt installs a package's Recommends
# unless told otherwise, and Ubuntu's `npm` is four hundred packages and a
# compiler: `apt install ./nmox-studio_3.14.0_amd64.deb` on a clean Ubuntu
# runner reported "402 newly installed", 893 MB, for a package that says it
# needs nothing else (measured, Installed boot run 51485237276). Most people
# who write JavaScript have a Node from nvm, fnm or volta already, which the
# app finds; the distribution's is theirs to choose. apt shows Suggests and
# installs none of them.
INSTALLED_SIZE=$(du -sk "$DEB_STAGE/opt" "$DEB_STAGE/usr" | awk '{s+=$1} END {print s}')
cat > "$DEB_STAGE/DEBIAN/control" <<CONTROL
Package: nmox-studio
Version: ${VERSION}
Section: devel
Priority: optional
Architecture: amd64
Installed-Size: ${INSTALLED_SIZE}
Depends: bash
Suggests: nodejs, npm, git
Maintainer: NMOX <david.liedle@gmail.com>
Homepage: https://github.com/NMOX/NMOX-Studio
Description: Web development IDE with a Reason-style task rack
 NMOX Studio is a NetBeans Platform IDE for modern web development.
 Tasks - build, test, serve, lint, deploy - are hardware-style rack
 devices patched together with cables. Ships with its own Java
 runtime; no Java installation is required.
CONTROL

dpkg-deb --build --root-owner-group "$DEB_STAGE" \
    "$DIST/nmox-studio_${VERSION}_amd64.deb" >/dev/null
echo "    $DIST/nmox-studio_${VERSION}_amd64.deb"
