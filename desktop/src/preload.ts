import { contextBridge, ipcRenderer } from 'electron';

/**
 * The only API the app's own pages get (requirements 099, 100): the list of installations, add, remove, open, the
 * first start on this computer and its progress. Pages of an installation (http/https) get nothing; the main process
 * checks the sender as well.
 */
if (location.protocol === 'file:') {
  contextBridge.exposeInMainWorld('ot', {
    texts: () => ipcRenderer.invoke('ot:texts'),
    list: () => ipcRenderer.invoke('ot:list'),
    openDirectly: () => ipcRenderer.invoke('ot:open-directly'),
    setOpenDirectly: (value: boolean) => ipcRenderer.invoke('ot:set-open-directly', String(value)),
    add: (url: string, name: string) => ipcRenderer.invoke('ot:add', url, name),
    remove: (id: string) => ipcRenderer.invoke('ot:remove', id),
    open: (id: string) => ipcRenderer.invoke('ot:open', id),
    local: () => ipcRenderer.invoke('ot:local'),
    chooseFolder: () => ipcRenderer.invoke('ot:choose-folder'),
    setUpLocal: (setup: Record<string, string>) => ipcRenderer.invoke('ot:set-up-local', setup),
    backupState: () => ipcRenderer.invoke('ot:backup-state'),
    configureBackup: (folder: string, password: string) =>
      ipcRenderer.invoke('ot:backup-configure', folder, password),
    backupNow: () => ipcRenderer.invoke('ot:backup-now'),
    restore: (name: string, password: string) =>
      ipcRenderer.invoke('ot:backup-restore', name, password),
    mailState: () => ipcRenderer.invoke('ot:mail-state'),
    saveMail: (mail: Record<string, string>) => ipcRenderer.invoke('ot:mail-save', mail),
    onStep: (listener: (step: string) => void) =>
      ipcRenderer.on('ot:step', (_event, step: string) => listener(step)),
  });
}
