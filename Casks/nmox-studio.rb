cask "nmox-studio" do
  version "3.24.9"
  sha256 "d7c3ae227539ab90158d5093c9dab84d971eea9cd8013c55b2e187037117d294"

  url "https://github.com/NMOX/NMOX-Studio/releases/download/v#{version}/NMOX-Studio-#{version}-macos.dmg"
  name "NMOX Studio"
  desc "Web developer's IDE with a hardware-style task rack"
  homepage "https://github.com/NMOX/NMOX-Studio"

  depends_on arch: :arm64
  depends_on :macos

  app "NMOX Studio.app"
  binary "#{appdir}/NMOX Studio.app/Contents/MacOS/nmox-studio", target: "nmox"

  zap trash: [
    "~/Library/Application Support/nmoxstudio",
    "~/Library/Caches/nmoxstudio",
    "~/Library/Caches/org.nmox.studio",
    "~/Library/Preferences/org.nmox.studio.plist",
  ]

  caveats <<~EOS
    After first launch, the in-app updater (Tools > Plugins) keeps
    you current with no Gatekeeper involvement at all.
  EOS
end
