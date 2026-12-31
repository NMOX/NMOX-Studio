cask "nmox-studio" do
  version "3.24.12"
  sha256 "c36e316d69cefe388a6640731e5c434af2d22d84c515bcaf6a86a874e52f316d"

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
