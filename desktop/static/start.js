'use strict';
/* The start page (requirement 099): lists the stored installations and adds new ones through window.ot. */
void (async () => {
  const texts = await window.ot.texts();
  const byId = (id) => document.getElementById(id);
  document.documentElement.lang = new URLSearchParams(location.search).get('lang') ?? 'en';
  document.title = texts.appName;
  byId('title').textContent = texts.title;
  byId('intro').textContent = texts.intro;
  byId('address-label').textContent = texts.address;
  byId('address-hint').textContent = texts.addressHint;
  byId('name-label').textContent = texts.name;
  byId('add').textContent = texts.add;
  byId('empty').textContent = texts.empty;
  byId('server-title').textContent = texts.serverTitle;
  byId('open-directly-label').textContent = texts.openDirectly;
  // Requirement 116: the start page appears at every start, unless the user chose to skip it.
  byId('open-directly').checked = await window.ot.openDirectly();
  byId('open-directly').addEventListener('change', (event) =>
    window.ot.setOpenDirectly(event.target.checked),
  );
  let focused = false;
  for (const [id, key] of [
    ['local-title', 'localTitle'],
    ['local-intro', 'localIntro'],
    ['local-open', 'localSetUp'],
    ['organization-label', 'organization'],
    ['your-name-label', 'yourName'],
    ['email-label', 'email'],
    ['password-label', 'password'],
    ['password-repeat-label', 'passwordRepeat'],
    ['folder-label', 'folder'],
    ['choose-folder', 'chooseFolder'],
    ['encryption-hint', 'encryptionHint'],
    ['local-submit', 'localSetUp'],
  ]) {
    byId(id).textContent = texts[key];
  }

  async function render() {
    const list = byId('list');
    const installations = await window.ot.list();
    list.replaceChildren(
      ...installations.map((installation) => {
        const item = document.createElement('li');
        item.dataset.testid = `installation-${installation.url}`;
        const text = document.createElement('span');
        text.className = 'text';
        const name = document.createElement('strong');
        name.textContent = installation.name;
        const url = document.createElement('span');
        url.className = 'url';
        url.textContent = installation.local
          ? `${texts.localLabel} – ${installation.url}`
          : installation.url;
        text.append(name, url);
        if (installation.last) {
          const last = document.createElement('span');
          last.className = 'badge';
          last.textContent = texts.lastUsed;
          name.append(' ', last);
        }
        const open = document.createElement('button');
        open.type = 'button';
        open.textContent = texts.open;
        open.addEventListener('click', () => window.ot.open(installation.id));
        const remove = document.createElement('button');
        remove.type = 'button';
        remove.className = 'secondary';
        remove.textContent = texts.remove;
        remove.addEventListener('click', async () => {
          await window.ot.remove(installation.id);
          await render();
        });
        item.append(text, open, remove);
        return item;
      }),
    );
    byId('empty').hidden = installations.length > 0;
    byId('open-directly-row').hidden = installations.length === 0;
    // The last installation comes first: Enter opens it.
    if (!focused && installations.length > 0) {
      focused = true;
      list.querySelector('button')?.focus();
    }
  }

  byId('form').addEventListener('submit', async (event) => {
    event.preventDefault();
    const message = byId('message');
    message.className = '';
    message.textContent = texts.checking;
    const result = await window.ot.add(byId('url').value, byId('name').value);
    if (result.error) {
      message.className = 'error';
      message.textContent = result.error === 'invalid' ? texts.invalid : texts.unreachable;
      return;
    }
    message.textContent = `${texts.version} ${result.version}`;
    byId('url').value = '';
    byId('name').value = '';
    await render();
    await window.ot.open(result.id);
  });

  // Working on this computer (requirement 100), only in packages that bring the local parts.
  const local = await window.ot.local();
  if (local.available) {
    byId('local').hidden = false;
    byId('folder').value = local.defaultFolder;
    byId('local-open').addEventListener('click', () => {
      byId('local-form').hidden = false;
      byId('local-open').hidden = true;
      byId('organization').focus();
    });
    byId('choose-folder').addEventListener('click', async () => {
      const folder = await window.ot.chooseFolder();
      if (folder) {
        byId('folder').value = folder;
      }
    });
    byId('local-form').addEventListener('submit', async (event) => {
      event.preventDefault();
      const message = byId('local-message');
      message.className = 'error';
      if (byId('password').value.length < 10) {
        message.textContent = texts.tooShort;
        return;
      }
      if (byId('password').value !== byId('password-repeat').value) {
        message.textContent = texts.mismatch;
        return;
      }
      message.className = '';
      message.textContent = '';
      const result = await window.ot.setUpLocal({
        organization: byId('organization').value.trim(),
        name: byId('your-name').value.trim(),
        email: byId('email').value.trim(),
        password: byId('password').value,
        folder: byId('folder').value.trim(),
        language: document.documentElement.lang === 'de' ? 'de' : 'en',
      });
      if (result?.error) {
        message.className = 'error';
        message.textContent = texts[result.error] ?? result.error;
      }
    });
  }

  await render();
})();
