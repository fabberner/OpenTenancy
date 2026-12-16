import { accessSync, constants, existsSync, mkdirSync, readFileSync } from 'node:fs';
import { basename, join } from 'node:path';

import {
  BrowserWindow,
  Menu,
  type IpcMainInvokeEvent,
  type MenuItemConstructorOptions,
  app,
  dialog,
  ipcMain,
  net,
  safeStorage,
  session,
  shell,
} from 'electron';

import {
  BackupFolderError,
  BackupKeyError,
  type BackupFailureReason,
  type BackupSettings,
  type BackupWarning,
  REASON_TEXTS,
  backupDue,
  backupWarning,
  failureReason,
} from './backup-status';
import {
  type Installation,
  SettingsStore,
  normalizeUrl,
  startInstallation,
  startList,
} from './installations';
import { sceneAt } from './daytime';
import { type Language, type TextKey, languageOf, text, texts } from './i18n';
import { classify, isOwnPage } from './navigation';
import { decide, formatFingerprint, hostOf } from './trust';
import { sourceUrl, updatesEnabled } from './updates';
import {
  LocalInstallation,
  type LocalSetup,
  type MailSettings,
  BackendStartError,
  DatabaseStartError,
  DatabaseVersionError,
  UpdateFailedError,
  hasLocalResources,
  localResources,
} from './local/local';
import { checkDataFolder } from './local/folders';
import { backupKey, checkPassword, listBackups } from './local/backup';
import type { Protector } from './local/secrets';

/**
 * Desktop app as client of an installation (requirement 099, ADR-040): one window shows the start page to choose an
 * installation, then the installation itself. The pages of the installation run sandboxed without Node and without
 * preload; only the installation and its login are shown in the window, everything else opens in the system browser.
 */
/** The app's own folder: settings and unpacked runtimes (OT_DESKTOP_DATA for tests). */
/** The app's own pages (start page, settings); see `isOwnPage`. */
const STATIC_DIR = join(__dirname, '..', 'static');
const dataRoot = () => process.env.OT_DESKTOP_DATA ?? app.getPath('userData');
const store = new SettingsStore(join(dataRoot(), 'settings.json'));
let language: Language = 'en';
let window: BrowserWindow | null = null;
let current: Installation | undefined;
/** The installation on this computer whose database and backend run (requirement 100). */
let running: LocalInstallation | undefined;
let runningInstallation: Installation | undefined;
/** The window of the backup or email settings of a local installation. */
let settingsWindow: BrowserWindow | null = null;
/**
 * The installation the settings window is for: the open one, or one whose database did not start, to restore a backup
 * (requirement 223, gap L14).
 */
let settingsTarget: string | undefined;
/** Hosts whose certificate changed in this run; their errors are explained by the warning already shown. */
const changedHosts = new Set<string>();

const t = (key: TextKey, params?: Record<string, string>) => text(language, key, params);

if (!app.requestSingleInstanceLock()) {
  app.quit();
} else {
  app.on('second-instance', () => {
    if (window) {
      if (window.isMinimized()) {
        window.restore();
      }
      window.focus();
    }
  });
  app.whenReady().then(start, (error: unknown) => {
    console.error('The app could not start', error);
    app.exit(1);
  });
  app.on('window-all-closed', () => app.quit());
}

function start(): void {
  language = languageOf(process.env.OT_DESKTOP_LANGUAGE ?? app.getLocale());
  app.setName(t('appName'));
  registerHandlers();
  registerLocalSetup();
  registerLocalSettings();
  app.on('before-quit', (event) => {
    if (running) {
      event.preventDefault();
      const installation = runningInstallation;
      void stopAndBackUp(installation)
        .catch(() => undefined)
        .finally(() => app.exit(0));
    }
  });
  trustCertificates();
  handleDownloads();
  createWindow();
  buildMenu();
  checkForUpdates();
  const direct = startInstallation(store.read());
  if (direct && !process.env.OT_DESKTOP_START_PAGE) {
    void open(direct);
  } else {
    showStartPage();
  }
}

function createWindow(): void {
  const saved = store.read().window;
  window = new BrowserWindow({
    width: saved?.width ?? 1280,
    height: saved?.height ?? 860,
    ...(saved?.x !== undefined && saved?.y !== undefined ? { x: saved.x, y: saved.y } : {}),
    minWidth: 400,
    minHeight: 500,
    title: t('appName'),
    webPreferences: {
      contextIsolation: true,
      sandbox: true,
      nodeIntegration: false,
      webSecurity: true,
      spellcheck: true,
      // Exposes its API only to the app's own pages, see preload.ts, fromStartPage and isOwnPage.
      preload: join(__dirname, 'preload.js'),
    },
  });
  if (saved?.maximized) {
    window.maximize();
  }
  window.on('close', () => {
    if (window) {
      store.setWindow({ ...window.getNormalBounds(), maximized: window.isMaximized() });
    }
  });
  // The page title of the installation, followed by its name, so that several installations are told apart.
  window.on('page-title-updated', (event, title) => {
    event.preventDefault();
    window?.setTitle(current ? `${title} – ${current.name}` : t('appName'));
  });
  guard(window);
}

/** Navigation and new windows follow the rules of `classify`. */
function guard(target: BrowserWindow): void {
  target.webContents.on('will-navigate', (event, url) => {
    if (isOwnPage(url, STATIC_DIR)) {
      return;
    }
    const where = classify(url, current);
    if (where !== 'app') {
      event.preventDefault();
      if (where === 'external') {
        void shell.openExternal(url);
      }
    }
  });
  target.webContents.setWindowOpenHandler(({ url }) => {
    const where = classify(url, current);
    if (where === 'window' || where === 'app') {
      return {
        action: 'allow',
        overrideBrowserWindowOptions: {
          webPreferences: { contextIsolation: true, sandbox: true, nodeIntegration: false },
        },
      };
    }
    if (where === 'external') {
      void shell.openExternal(url);
    }
    return { action: 'deny' };
  });
  target.webContents.on('did-create-window', (child) => guard(child));
}

/** The start page with its own preload; no installation is current. */
function showStartPage(): void {
  current = undefined;
  buildMenu();
  void stopLocal();
  if (!window) {
    return;
  }
  void window.loadFile(join(STATIC_DIR, 'start.html'), {
    query: { lang: language },
  });
  window.webContents.once('did-finish-load', () => window?.setTitle(t('appName')));
}

async function open(installation: Installation, setup?: LocalSetup): Promise<void> {
  if (!window) {
    return;
  }
  if (installation.local) {
    await openLocal(installation, setup);
    return;
  }
  await stopLocal();
  current = installation;
  store.setLast(installation.id);
  window.setTitle(`${installation.name} – ${t('appName')}`);
  try {
    await window.loadURL(installation.url);
  } catch {
    if (current?.id !== installation.id) {
      return;
    }
    if (changedHosts.has(hostOf(installation.url) ?? '')) {
      showStartPage();
      return;
    }
    const choice = await dialog.showMessageBox(window, {
      type: 'warning',
      title: t('offlineTitle'),
      message: t('offlineMessage', { url: installation.url }),
      buttons: [t('retry'), t('choose')],
      defaultId: 0,
    });
    if (choice.response === 0) {
      await open(installation);
    } else {
      showStartPage();
    }
  }
}

/** Reads the version and the login address of an installation; null if no installation answers there. */
async function probe(url: string): Promise<{ version: string; authority?: string } | null> {
  try {
    const version = await net.fetch(`${url}/api/v1/system/version`, { cache: 'no-store' });
    if (!version.ok) {
      return null;
    }
    const body = (await version.json()) as { version?: string };
    let authority: string | undefined;
    const config = await net.fetch(`${url}/config.json`, { cache: 'no-store' });
    if (config.ok) {
      const value = (await config.json()) as { oidcAuthority?: string };
      authority =
        typeof value.oidcAuthority === 'string' ? new URL(value.oidcAuthority).origin : undefined;
    }
    return { version: body.version ?? '?', ...(authority ? { authority } : {}) };
  } catch {
    return null;
  }
}

/** Only the start page may use the API; pages of an installation never reach it. */
function fromStartPage(event: IpcMainInvokeEvent): boolean {
  return isOwnPage(event.senderFrame?.url, STATIC_DIR);
}

function handle(channel: string, listener: (...args: string[]) => unknown): void {
  ipcMain.handle(channel, (event, ...args: unknown[]) => {
    if (!fromStartPage(event)) {
      throw new Error('Not allowed');
    }
    return listener(...args.map((a) => (typeof a === 'string' ? a : '')));
  });
}

/** The first start on this computer: the form of the start page (requirement 100). */
function registerLocalSetup(): void {
  ipcMain.handle('ot:set-up-local', async (event, value: unknown) => {
    if (!fromStartPage(event) || typeof value !== 'object' || value === null) {
      throw new Error('Not allowed');
    }
    const input = value as Record<string, unknown>;
    const text = (key: string) => (typeof input[key] === 'string' ? (input[key] as string) : '');
    const folder = text('folder');
    if (!folder || (await checkDataFolder(folder)) === 'network') {
      return { error: 'networkFolder' };
    }
    if (text('password').length < 10) {
      return { error: 'tooShort' };
    }
    const installation = store.addLocal(folder, text('organization'));
    const existing = localInstallation(folder).isSetUp();
    await open(
      installation,
      existing
        ? undefined
        : {
            organization: text('organization'),
            name: text('name'),
            email: text('email'),
            password: text('password'),
            language: text('language') === 'de' ? 'de' : 'en',
          },
    );
    return {};
  });
}

function registerHandlers(): void {
  handle('ot:texts', () => texts(language));
  handle('ot:list', () => {
    const settings = store.read();
    return startList(settings).map(({ id, url, name, local }) => ({
      id,
      url,
      name,
      local: !!local,
      last: id === settings.lastId,
    }));
  });
  handle('ot:open-directly', () => !!store.read().openDirectly);
  handle('ot:set-open-directly', (value) => store.setOpenDirectly(value === 'true'));
  handle('ot:add', async (url, name) => {
    let origin: string;
    try {
      origin = normalizeUrl(url);
    } catch {
      return { error: 'invalid' };
    }
    const known = store.read().installations.some((i) => i.url === origin);
    // Added before the check, so that its certificate can be trusted during the check.
    const added = store.add(origin, name);
    const found = await probe(origin);
    if (!found) {
      if (!known) {
        store.remove(added.id);
      }
      return { error: 'unreachable' };
    }
    store.update(added.id, (i) => ({
      ...i,
      ...(found.authority ? { authority: found.authority } : {}),
    }));
    return { id: added.id, version: found.version };
  });
  handle('ot:remove', (id) => store.remove(id));
  handle('ot:local', () => ({
    available: hasLocalResources(resources()),
    defaultFolder: join(app.getPath('documents'), t('appName')),
  }));
  handle('ot:choose-folder', async () => {
    const choice = window
      ? await dialog.showOpenDialog(window, { properties: ['openDirectory', 'createDirectory'] })
      : undefined;
    return choice && !choice.canceled ? choice.filePaths[0] : undefined;
  });
  handle('ot:open', async (id) => {
    const installation = store.read().installations.find((i) => i.id === id);
    if (installation) {
      await open(installation);
    }
  });
}

/**
 * Certificates the operating system rejects are checked against the pinned fingerprints (decision 288); the user is
 * asked once per host. Requests of the app itself (the check of an address) use the same rule.
 */
/**
 * Downloads (PDFs, exports) ask where to save them, starting in the downloads folder. OT_DESKTOP_DOWNLOADS saves them
 * there without asking (E2E tests).
 */
function handleDownloads(): void {
  session.defaultSession.on('will-download', (_event, item) => {
    const folder = process.env.OT_DESKTOP_DOWNLOADS;
    if (folder) {
      item.setSavePath(join(folder, basename(item.getFilename())));
    } else {
      item.setSaveDialogOptions({
        defaultPath: join(app.getPath('downloads'), item.getFilename()),
      });
    }
  });
}

function trustCertificates(): void {
  const pending = new Map<string, Promise<boolean>>();
  session.defaultSession.setCertificateVerifyProc((request, callback) => {
    if (request.verificationResult === 'net::OK') {
      callback(-3);
      return;
    }
    const fingerprint = request.certificate.fingerprint;
    const installations = store.read().installations;
    const host = installations
      .flatMap((i) => [hostOf(i.url), hostOf(i.authority)])
      .find((h) => h?.split(':')[0] === request.hostname);
    if (!host) {
      callback(-2);
      return;
    }
    const decision = decide(host, fingerprint, installations);
    if (decision === 'trusted') {
      callback(0);
      return;
    }
    if (decision === 'changed') {
      callback(-2);
      if (changedHosts.has(host)) {
        return;
      }
      changedHosts.add(host);
      void dialog.showMessageBox({
        type: 'error',
        title: t('changedTitle'),
        message: t('changedMessage', { host }),
      });
      return;
    }
    let question = pending.get(host + fingerprint);
    if (!question) {
      question = dialog
        .showMessageBox({
          type: 'warning',
          title: t('trustTitle'),
          message: t('trustMessage', { host, fingerprint: formatFingerprint(fingerprint) }),
          buttons: [t('trust'), t('cancel')],
          defaultId: 1,
          cancelId: 1,
        })
        .then((choice) => {
          if (choice.response !== 0) {
            return false;
          }
          const installation = store
            .read()
            .installations.find((i) => hostOf(i.url) === host || hostOf(i.authority) === host);
          if (installation) {
            store.update(installation.id, (i) => ({
              ...i,
              trusted: { ...i.trusted, [host]: fingerprint },
            }));
          }
          return true;
        })
        .finally(() => pending.delete(host + fingerprint));
      pending.set(host + fingerprint, question);
    }
    void question.then((trusted) => callback(trusted ? 0 : -2));
  });
}

/** The menu, labelled in the language of the app (Electron's own role labels are English only). */
function buildMenu(): void {
  const isMac = process.platform === 'darwin';
  const separator: MenuItemConstructorOptions = { type: 'separator' };
  const appItems: MenuItemConstructorOptions[] = [
    { label: t('menuSwitch'), accelerator: 'CmdOrCtrl+Shift+O', click: () => showStartPage() },
    ...(current?.local
      ? ([
          { label: t('menuBackup'), click: () => openSettingsWindow('backup') },
          { label: t('menuMail'), click: () => openSettingsWindow('mail') },
          { label: t('menuExportFolder'), click: () => void chooseExportFolder() },
        ] satisfies MenuItemConstructorOptions[])
      : []),
    { label: t('menuAbout'), click: () => void about() },
    separator,
    ...(isMac
      ? ([
          { role: 'hide', label: t('menuHide') },
          { role: 'hideOthers', label: t('menuHideOthers') },
          { role: 'unhide', label: t('menuShowAll') },
          separator,
        ] satisfies MenuItemConstructorOptions[])
      : []),
    { role: 'quit', label: t('menuQuit') },
  ];
  const template: MenuItemConstructorOptions[] = [
    { label: t('menuApp'), submenu: appItems },
    {
      label: t('menuEdit'),
      submenu: [
        { role: 'undo', label: t('menuUndo') },
        { role: 'redo', label: t('menuRedo') },
        separator,
        { role: 'cut', label: t('menuCut') },
        { role: 'copy', label: t('menuCopy') },
        { role: 'paste', label: t('menuPaste') },
        { role: 'selectAll', label: t('menuSelectAll') },
      ],
    },
    {
      label: t('menuNavigate'),
      submenu: [
        {
          label: t('menuBack'),
          accelerator: 'CmdOrCtrl+[',
          click: () => window?.webContents.navigationHistory.goBack(),
        },
        {
          label: t('menuForward'),
          accelerator: 'CmdOrCtrl+]',
          click: () => window?.webContents.navigationHistory.goForward(),
        },
        { role: 'reload', label: t('menuReload') },
      ],
    },
    {
      label: t('menuView'),
      submenu: [
        { role: 'resetZoom', label: t('menuResetZoom') },
        { role: 'zoomIn', label: t('menuZoomIn') },
        { role: 'zoomOut', label: t('menuZoomOut') },
        separator,
        { role: 'togglefullscreen', label: t('menuFullscreen') },
      ],
    },
    {
      label: t('menuWindow'),
      submenu: [{ role: 'minimize', label: t('menuMinimize') }],
    },
  ];
  Menu.setApplicationMenu(Menu.buildFromTemplate(template));
}

/** The bundled parts of the local app (requirement 100). */
function resources(): string {
  return localResources(process.resourcesPath);
}

/** Encryption of the operating system for the generated secrets of a local installation. */
const protector: Protector = {
  get available() {
    return safeStorage.isEncryptionAvailable();
  },
  encrypt: (text) => safeStorage.encryptString(text),
  decrypt: (data) => safeStorage.decryptString(data),
};

function localInstallation(folder: string): LocalInstallation {
  return new LocalInstallation(
    folder,
    resources(),
    join(dataRoot(), 'runtimes'),
    protector,
    app.getVersion(),
  );
}

/** Secrets in the settings: encrypted by the operating system where it can ("enc:"), else as they are. */
function protect(text: string): string {
  return protector.available ? 'enc:' + protector.encrypt(text).toString('base64') : text;
}

function unprotect(text: string): string {
  return text.startsWith('enc:') ? protector.decrypt(Buffer.from(text.slice(4), 'base64')) : text;
}

function keyOf(installation: Installation): { key: Buffer; salt: Buffer } {
  try {
    const value = JSON.parse(unprotect(installation.backup?.key ?? '')) as {
      key: string;
      salt: string;
    };
    return { key: Buffer.from(value.key, 'base64'), salt: Buffer.from(value.salt, 'base64') };
  } catch {
    throw new BackupKeyError();
  }
}

function mailOf(installation: Installation): MailSettings | undefined {
  const mail = installation.mail;
  return mail
    ? { ...mail, password: mail.password ? unprotect(mail.password) : undefined }
    : undefined;
}

function fresh(id: string | undefined): Installation | undefined {
  return store.read().installations.find((i) => i.id === id);
}

/** On quit, at most once a day: a backup of the stopped installation (decision 294). */
async function stopAndBackUp(installation: Installation | undefined): Promise<void> {
  const latest = fresh(installation?.id);
  const due = !!latest?.backup && backupDue(latest.backup, Date.now());
  try {
    await stopLocal();
  } catch (error) {
    if (latest && due) {
      backupFailed(latest.id, failureReason(error));
    }
    return;
  }
  if (latest && due) {
    await backUp(latest);
  }
}

/**
 * A backup of a stopped installation. It never throws: the result is stored, and the next start tells about a
 * failure (decision 587), also when the app is ended in the middle of it.
 */
async function backUp(installation: Installation): Promise<void> {
  const backup = installation.backup;
  if (!installation.local || !backup) {
    return;
  }
  backupFailed(installation.id, 'interrupted');
  try {
    const key = keyOf(installation);
    // Not created here: the folder of a missing drive would end up on the disk of this computer.
    if (!existsSync(backup.folder)) {
      throw new BackupFolderError();
    }
    await localInstallation(installation.local).backup(backup.folder, key);
    updateBackup(installation.id, { lastAt: new Date().toISOString(), failure: undefined });
  } catch (error) {
    console.error('The backup failed', error);
    backupFailed(installation.id, failureReason(error));
  }
}

function backupFailed(id: string, reason: BackupFailureReason): void {
  updateBackup(id, { failure: { at: new Date().toISOString(), reason } });
}

function updateBackup(id: string, change: Partial<BackupSettings>): void {
  store.update(id, (i) => (i.backup ? { ...i, backup: { ...i.backup, ...change } } : i));
}

/** Backs up the open installation now; it starts again afterwards, and a failure is shown then. */
async function backUpNow(): Promise<void> {
  const id = current?.id;
  try {
    await whileStopped((_local, installation) => backUp(installation));
  } catch (error) {
    // The installation could not be stopped, so there was no backup.
    const installation = fresh(id);
    if (installation) {
      backupFailed(installation.id, failureReason(error));
      await warnAboutBackup(installation);
    }
  }
}

/**
 * Warns at start when there is no backup, the last one failed or is older than 7 days, or its folder is missing
 * (decisions 294, 587).
 */
async function warnAboutBackup(installation: Installation): Promise<void> {
  const latest = fresh(installation.id);
  if (!latest || !window || process.env.OT_DESKTOP_NO_BACKUP_WARNING) {
    return;
  }
  const backup = latest.backup;
  const warning = backupWarning(backup, !!backup && existsSync(backup.folder), Date.now());
  if (!warning) {
    return;
  }
  const buttons: { label: string; action?: () => unknown }[] = [
    // A backup can only work now if its folder is there.
    ...(warning.kind === 'none' || warning.kind === 'missing'
      ? []
      : [{ label: t('backupNow'), action: () => backUpNow() }]),
    {
      label: t(warning.kind === 'none' ? 'backupSetUp' : 'backupSettings'),
      action: () => openSettingsWindow('backup'),
    },
    { label: t('later') },
  ];
  const choice = await dialog.showMessageBox(window, {
    type: 'warning',
    title: t(warning.kind === 'failed' ? 'backupFailedTitle' : 'backupWarningTitle'),
    message: backupMessage(warning, backup),
    buttons: buttons.map((b) => b.label),
    defaultId: 0,
    cancelId: buttons.length - 1,
  });
  await buttons[choice.response]?.action?.();
}

function backupMessage(warning: BackupWarning, backup: BackupSettings | undefined): string {
  switch (warning.kind) {
    case 'none':
      return t('backupWarningNone');
    case 'missing':
      return t('backupWarningMissing', { folder: backup?.folder ?? '' });
    case 'never':
      return t('backupWarningNever');
    case 'old':
      return t('backupWarningOld');
    case 'failed':
      return [
        t('backupFailedMessage', {
          date: new Date(warning.failure.at).toLocaleString(language),
          reason: t(REASON_TEXTS[warning.failure.reason]),
        }),
        backup?.lastAt
          ? t('backupLastGood', { date: new Date(backup.lastAt).toLocaleString(language) })
          : t('backupNoneGood'),
      ].join('\n\n');
  }
}

/**
 * The backup or email settings of a local installation, in a window of the app's own pages: by default of the open
 * one; after a database that did not start, of that installation (requirement 223).
 */
function openSettingsWindow(page: 'backup' | 'mail', installationId = current?.id): void {
  if (!window || !fresh(installationId)?.local) {
    return;
  }
  settingsWindow?.close();
  settingsTarget = installationId;
  const opened = new BrowserWindow({
    parent: window,
    modal: process.platform !== 'darwin',
    width: 640,
    height: 720,
    title: page === 'backup' ? t('backupTitle') : t('mailTitle'),
    webPreferences: {
      contextIsolation: true,
      sandbox: true,
      nodeIntegration: false,
      preload: join(__dirname, 'preload.js'),
    },
  });
  settingsWindow = opened;
  guard(opened);
  void opened.loadFile(join(STATIC_DIR, `${page}.html`), {
    query: { lang: language },
  });
  opened.on('closed', () => {
    // A window closed while another one opened does not reset the new one.
    if (settingsWindow === opened) {
      settingsWindow = null;
      settingsTarget = undefined;
    }
  });
}

/**
 * The folder of the automatic export (requirement 206, decision 585): chosen here, because pages of the installation
 * have no access to the computer; everything else is set in the application. The backend reads it at its start.
 */
async function chooseExportFolder(): Promise<void> {
  const installation = fresh(current?.id);
  if (!window || !installation?.local) {
    return;
  }
  const choice = await dialog.showOpenDialog(window, {
    title: t('exportFolderTitle'),
    message: t('exportFolderTitle'),
    defaultPath: installation.exportFolder ?? app.getPath('documents'),
    properties: ['openDirectory', 'createDirectory'],
  });
  const chosen = choice.filePaths[0];
  if (choice.canceled || !chosen || chosen === installation.exportFolder) {
    return;
  }
  store.update(installation.id, (i) => ({ ...i, exportFolder: chosen }));
  await whileStopped(async () => undefined);
  if (window) {
    await dialog.showMessageBox(window, {
      type: 'info',
      title: t('exportFolderTitle'),
      message: t('exportFolderSet', { folder: chosen }),
    });
  }
}

/**
 * Stops the local installation (of the settings window, else the open one), does something with it, and starts it
 * again. One whose database did not start is not running, so stopping does nothing.
 */
async function whileStopped(
  action: (local: LocalInstallation, installation: Installation) => Promise<void>,
) {
  const installation = fresh(settingsTarget ?? current?.id);
  if (!installation?.local) {
    return;
  }
  settingsWindow?.close();
  try {
    await stopLocal();
    await action(localInstallation(installation.local), installation);
  } finally {
    await openLocal(fresh(installation.id) ?? installation);
  }
}

function registerLocalSettings(): void {
  handle('ot:backup-state', () => {
    const installation = fresh(settingsTarget ?? current?.id);
    const backup = installation?.backup;
    return {
      configured: !!backup,
      folder: backup?.folder ?? join(app.getPath('documents'), `${t('appName')} – Backup`),
      lastAt: backup?.lastAt,
      failure: backup?.failure && {
        at: backup.failure.at,
        reason: t(REASON_TEXTS[backup.failure.reason]),
      },
      backups: backup
        ? listBackups(backup.folder).map((b) => ({ ...b, at: b.at.toISOString() }))
        : [],
      // An installation that did not start is only restored, never backed up: the backup would hold the damage.
      running: !!installation && installation.id === current?.id,
    };
  });
  handle('ot:backup-configure', (folder, password) => {
    const installation = fresh(settingsTarget ?? current?.id);
    if (!installation?.local || password.length < 10 || !folder) {
      return { error: 'tooShort' };
    }
    // Unlike the database, backups may go to a network share or another device. A folder that cannot be used is
    // refused here and not on the next quit (decision 587).
    try {
      mkdirSync(folder, { recursive: true });
      accessSync(folder, constants.W_OK);
    } catch {
      return { error: 'backupFolderUnusable' };
    }
    const { key, salt } = backupKey(password);
    const value = JSON.stringify({ key: key.toString('base64'), salt: salt.toString('base64') });
    store.update(installation.id, (i) => ({
      ...i,
      // Another folder has no backup yet.
      backup: {
        folder,
        key: protect(value),
        lastAt: i.backup?.folder === folder ? i.backup.lastAt : undefined,
      },
    }));
    return {};
  });
  handle('ot:backup-now', async () => {
    if (settingsTarget === undefined || settingsTarget === current?.id) {
      await backUpNow();
    }
    return {};
  });
  handle('ot:backup-restore', async (name, password) => {
    const installation = fresh(settingsTarget ?? current?.id);
    if (!installation?.backup || !window) {
      return { error: 'wrongPassword' };
    }
    const file = join(installation.backup.folder, basename(name));
    try {
      if (!(await checkPassword(file, password))) {
        return { error: 'wrongPassword' };
      }
    } catch {
      return { error: 'backupUnreadable' };
    }
    const date = listBackups(installation.backup.folder).find((b) => b.name === basename(name))?.at;
    const choice = await dialog.showMessageBox(settingsWindow ?? window, {
      type: 'warning',
      title: t('backupRestoreTitle'),
      message: t('backupRestoreMessage', { date: date ? date.toLocaleString(language) : name }),
      buttons: [t('backupRestoreAction'), t('cancel')],
      defaultId: 1,
      cancelId: 1,
    });
    if (choice.response !== 0) {
      return { cancelled: true };
    }
    let failure: unknown;
    await whileStopped(async (local) => {
      await local.restore(file, password).catch((error: unknown) => {
        console.error('The restore failed', error);
        failure = error;
      });
    });
    if (failure && window) {
      await dialog.showMessageBox(window, {
        type: 'error',
        title: t('restoreFailedTitle'),
        message: t('restoreFailedMessage', { reason: t(REASON_TEXTS[failureReason(failure)]) }),
      });
    }
    return {};
  });
  handle('ot:mail-state', () => {
    const mail = fresh(current?.id)?.mail;
    return mail ? { ...mail, password: undefined, hasPassword: !!mail.password } : undefined;
  });
  ipcMain.handle('ot:mail-save', async (event, value: unknown) => {
    if (!fromStartPage(event)) {
      throw new Error('Not allowed');
    }
    const installation = fresh(current?.id);
    if (!installation?.local) {
      return {};
    }
    const input = (value ?? {}) as Record<string, unknown>;
    const text = (key: string) =>
      typeof input[key] === 'string' ? (input[key] as string).trim() : '';
    const security = ['starttls', 'ssl', 'none'].includes(text('security'))
      ? (text('security') as 'starttls' | 'ssl' | 'none')
      : 'starttls';
    const mail = text('host')
      ? {
          host: text('host'),
          port: Number(text('port')) || 587,
          security,
          username: text('username') || undefined,
          from: text('from'),
          password: text('password') ? protect(text('password')) : installation.mail?.password,
        }
      : undefined;
    store.update(installation.id, (i) => ({ ...i, mail }));
    await whileStopped(async () => undefined);
    return {};
  });
}

/** Starts database and backend of an installation on this computer, with the loading screen, then opens it. */
async function openLocal(installation: Installation, setup?: LocalSetup): Promise<void> {
  if (!window || !installation.local) {
    return;
  }
  await stopLocal();
  current = undefined;
  store.setLast(installation.id);
  window.setTitle(`${installation.name} – ${t('appName')}`);
  await window.loadFile(join(STATIC_DIR, 'starting.html'), {
    query: { lang: language, scene: sceneAt(new Date()) },
  });
  const local = localInstallation(installation.local);
  running = local;
  runningInstallation = installation;
  try {
    const url = await local.start(
      (step) => window?.webContents.send('ot:step', step),
      setup,
      mailOf(installation),
      installation.exportFolder,
    );
    current = { ...installation, url, authority: url };
    buildMenu();
    await window.loadURL(url);
    void warnAboutBackup(installation);
  } catch (error) {
    running = undefined;
    runningInstallation = undefined;
    await local.stop().catch(() => undefined);
    await reportStartFailure(installation, error, local.logsDir);
  }
}

/**
 * Tells about a failed start and goes back to the start page (requirement 100, requirement 223). The log file is named
 * and can be shown; when the database did not start, a backup can be restored (decision 644). After a failed update
 * or with a database of another version a backup would not help.
 */
async function reportStartFailure(
  installation: Installation,
  error: unknown,
  logs: string,
): Promise<void> {
  if (!window) {
    return;
  }
  const title = error instanceof UpdateFailedError ? t('updateFailedTitle') : t('startFailedTitle');
  const message = startFailure(error, logs);
  if (error instanceof UpdateFailedError || error instanceof DatabaseVersionError) {
    await dialog.showMessageBox(window, { type: 'error', title, message });
    showStartPage();
    return;
  }
  const logFile =
    error instanceof DatabaseStartError || error instanceof BackendStartError
      ? error.logFile
      : logs;
  const actions: ('restore' | 'log' | 'close')[] = [
    ...(error instanceof DatabaseStartError ? (['restore'] as const) : []),
    'log',
    'close',
  ];
  const labels = { restore: t('restoreFromBackup'), log: t('showLogFile'), close: t('close') };
  for (;;) {
    const choice = await dialog.showMessageBox(window, {
      type: 'error',
      title,
      message,
      buttons: actions.map((action) => labels[action]),
      defaultId: 0,
      cancelId: actions.length - 1,
      noLink: true,
    });
    const action = actions[choice.response] ?? 'close';
    if (action === 'log') {
      // The dialog comes back, so the restore is still offered after a look at the log.
      shell.showItemInFolder(logFile);
      continue;
    }
    showStartPage();
    if (action === 'restore') {
      openSettingsWindow('backup', installation.id);
    }
    return;
  }
}

/** The message after a failed start of the local installation: what failed and the log file with the details. */
function startFailure(error: unknown, logs: string): string {
  if (error instanceof UpdateFailedError) {
    return t('updateFailedMessage', { version: error.previousVersion });
  }
  if (error instanceof DatabaseVersionError) {
    return t('databaseVersionMessage', {
      cluster: String(error.clusterMajor),
      bundled: String(error.bundledMajor),
    });
  }
  if (error instanceof DatabaseStartError) {
    return t('databaseStartFailedMessage', { log: error.logFile });
  }
  return t('startFailedMessage', {
    log: error instanceof BackendStartError ? error.logFile : logs,
  });
}

async function stopLocal(): Promise<void> {
  const local = running;
  running = undefined;
  runningInstallation = undefined;
  await local?.stop();
}

/** The app's package.json, with the flags the release workflow sets (requirement 101). */
function metadata(): { otUpdates?: unknown; repository?: unknown } {
  try {
    return JSON.parse(readFileSync(join(__dirname, '..', 'package.json'), 'utf8')) as {
      otUpdates?: unknown;
      repository?: unknown;
    };
  } catch {
    return {};
  }
}

/** Signed release builds of the public repository look for updates on GitHub and install them on quit. */
function checkForUpdates(): void {
  if (!updatesEnabled(app.isPackaged, metadata(), process.env)) {
    return;
  }
  void import('electron-updater')
    .then(({ autoUpdater }) => autoUpdater.checkForUpdatesAndNotify())
    .catch(() => undefined);
}

async function about(): Promise<void> {
  const version = current ? ((await probe(current.url))?.version ?? '?') : '–';
  await dialog.showMessageBox({
    type: 'info',
    title: t('menuAbout'),
    message: t('appName'),
    detail: t('aboutDetail', {
      app: app.getVersion(),
      url: current?.local ? t('localLabel') : (current?.url ?? '–'),
      version,
      source: sourceUrl(metadata(), app.getVersion()),
    }),
  });
}
