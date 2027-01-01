// Loaded into Electron before the app (-r). Playwright starts Electron with --password-store=basic, so on Linux the app
// would have no keyring and keep passwords unencrypted; here it uses the one of the system as on a desktop computer.
if (process.platform === 'linux') {
  require('electron').app.commandLine.appendSwitch('password-store', 'gnome-libsecret');
}
