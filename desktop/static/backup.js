'use strict';
/* Backups of the local app (requirement 100, decision 294): folder and password, back up now, restore. */
void (async () => {
  const texts = await window.ot.texts();
  const lang = new URLSearchParams(location.search).get('lang') ?? 'en';
  const byId = (id) => document.getElementById(id);
  const format = (iso) => new Date(iso).toLocaleString(lang === 'de' ? 'de-DE' : 'en-GB');
  document.documentElement.lang = lang;
  document.title = texts.backupTitle;
  for (const [id, key] of [
    ['title', 'backupTitle'],
    ['intro', 'backupIntro'],
    ['folder-label', 'backupFolder'],
    ['choose', 'chooseFolder'],
    ['password-label', 'backupPassword'],
    ['repeat-label', 'passwordRepeat'],
    ['password-hint', 'backupPasswordHint'],
    ['save', 'backupSave'],
    ['now', 'backupNow'],
    ['list-title', 'backupList'],
  ]) {
    byId(id).textContent = texts[key];
  }
  const message = byId('message');
  const show = (text, error = false) => {
    message.textContent = text;
    message.className = error ? 'error' : '';
  };

  async function render() {
    const state = await window.ot.backupState();
    byId('folder').value = state.folder;
    byId('last').textContent = state.lastAt
      ? texts.backupLast.replace('{date}', format(state.lastAt))
      : texts.backupNever;
    byId('failure').hidden = !state.failure;
    byId('failure').textContent = state.failure
      ? texts.backupFailedMessage
          .replace('{date}', format(state.failure.at))
          .replace('{reason}', state.failure.reason)
      : '';
    byId('existing').hidden = !state.configured;
    // After a start that failed, the installation is only restored, not backed up (requirement 223).
    byId('now').hidden = !state.running;
    byId('list').replaceChildren(
      ...state.backups.map((backup) => {
        const item = document.createElement('li');
        item.dataset.testid = 'backup-item';
        const text = document.createElement('span');
        text.className = 'text';
        text.textContent = `${format(backup.at)} · ${(backup.size / 1024 / 1024).toFixed(1)} MB`;
        const password = document.createElement('input');
        password.type = 'password';
        password.placeholder = texts.backupRestorePassword;
        password.setAttribute('aria-label', texts.backupRestorePassword);
        password.dataset.testid = 'restore-password';
        const restore = document.createElement('button');
        restore.type = 'button';
        restore.className = 'secondary';
        restore.textContent = texts.backupRestore;
        restore.dataset.testid = 'restore';
        restore.addEventListener('click', async () => {
          show(texts.working);
          const result = await window.ot.restore(backup.name, password.value);
          if (result?.error) {
            show(texts[result.error], true);
          } else if (result?.cancelled) {
            show('');
          }
        });
        item.append(text, password, restore);
        return item;
      }),
    );
  }

  byId('choose').addEventListener('click', async () => {
    const folder = await window.ot.chooseFolder();
    if (folder) {
      byId('folder').value = folder;
    }
  });
  byId('form').addEventListener('submit', async (event) => {
    event.preventDefault();
    const password = byId('password').value;
    if (password.length < 10) {
      show(texts.tooShort, true);
      return;
    }
    if (password !== byId('repeat').value) {
      show(texts.mismatch, true);
      return;
    }
    const result = await window.ot.configureBackup(byId('folder').value.trim(), password);
    if (result?.error) {
      show(texts[result.error], true);
      return;
    }
    byId('password').value = '';
    byId('repeat').value = '';
    show(texts.saved);
    await render();
  });
  byId('now').addEventListener('click', async () => {
    show(texts.working);
    await window.ot.backupNow();
  });
  await render();
})();
