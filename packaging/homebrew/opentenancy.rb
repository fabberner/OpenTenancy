# Homebrew cask of the desktop app (requirement 101). The release workflow fills in version and checksums and
# writes it to the tap fabberner/homebrew-tap: brew install --cask fabberner/tap/opentenancy
# Offered already in the test phase (decision 580); the caveats explain the first start of the unsigned app.
cask "opentenancy" do
  arch arm: "arm64", intel: "x64"

  version "@VERSION@"
  sha256 arm:   "@SHA256_ARM@",
         intel: "@SHA256_INTEL@"

  url "https://github.com/fabberner/OpenTenancy/releases/download/v#{version}/opentenancy-#{version}-mac-#{arch}.dmg"
  name "OpenTenancy"
  desc "Property management for landlords and management companies"
  homepage "https://opentenancy.org"

  depends_on macos: ">= :monterey"

  app "OpenTenancy.app"

  caveats <<~EOS
    The test versions of OpenTenancy are not signed yet. If macOS refuses the app on the first start,
    open System Settings > Privacy & Security and click "Open Anyway" next to the message about OpenTenancy.
  EOS

  zap trash: [
    "~/Library/Application Support/OpenTenancy",
    "~/Library/Preferences/org.opentenancy.desktop.plist",
  ]
end
