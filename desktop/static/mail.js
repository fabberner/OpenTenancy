'use strict';
/* The SMTP account of the local app (requirement 100, decision 293); the password is stored encrypted. */
void (async () => {
  const texts = await window.ot.texts();
  const byId = (id) => document.getElementById(id);
  document.documentElement.lang = new URLSearchParams(location.search).get('lang') ?? 'en';
  document.title = texts.mailTitle;
  for (const [id, key] of [
    ['title', 'mailTitle'],
    ['intro', 'mailIntro'],
    ['host-label', 'mailHost'],
    ['port-label', 'mailPort'],
    ['security-label', 'mailSecurity'],
    ['username-label', 'mailUsername'],
    ['password-label', 'mailPassword'],
    ['from-label', 'mailFrom'],
    ['save', 'mailSave'],
    ['remove', 'mailRemove'],
  ]) {
    byId(id).textContent = texts[key];
  }
  const mail = await window.ot.mailState();
  if (mail) {
    byId('host').value = mail.host;
    byId('port').value = String(mail.port);
    byId('security').value = mail.security;
    byId('username').value = mail.username ?? '';
    byId('from').value = mail.from;
  }
  const save = (values) => {
    byId('message').textContent = texts.working;
    return window.ot.saveMail(values);
  };
  byId('form').addEventListener('submit', async (event) => {
    event.preventDefault();
    await save({
      host: byId('host').value,
      port: byId('port').value,
      security: byId('security').value,
      username: byId('username').value,
      password: byId('password').value,
      from: byId('from').value,
    });
  });
  byId('remove').addEventListener('click', () => save({}));
})();
