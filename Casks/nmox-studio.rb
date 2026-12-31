cask "nmox-studio" do
  version "3.24.15"
  sha256 "61e9b72912157755f6ad931da023d1aacf2a9af804676bfde900e76714b0f125"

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
