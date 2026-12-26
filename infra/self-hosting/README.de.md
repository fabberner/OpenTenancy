# OpenTenancy auf dem eigenen Server

Dieses Handbuch richtet sich an die Person, die die Anwendung installiert und betreibt. Das ist zum Beispiel der
Administrator einer Hausverwaltung oder deren IT-Dienstleister. Linux- oder NAS-Grundkenntnisse genügen. Die
Installation dauert etwa 15 Minuten. Englisch: [README.md](README.md).

Inhalt: [Voraussetzungen](#voraussetzungen) · [Paket holen](#paket-holen) ·
[Installation](#installation-schritt-für-schritt) · [Erste Anmeldung](#erste-anmeldung) · [Sicherung](#sicherung) ·
[Wiederherstellung](#wiederherstellung) · [Updates](#updates) · [Überwachung](#überwachung) · [TLS-Modi](#tls-modi) ·
[Sicherheit](#sicherheit) · [Geänderte Versionen](#geänderte-versionen) · [Synology-NAS](#synology-nas) · [Fehlersuche](#fehlersuche) ·
[Deinstallation](#deinstallation) · [Dateien](#dateien-der-installation). Die Checkliste zum Testen einer Installation
steht in [TESTING.md](TESTING.md) (Englisch).

## Voraussetzungen

- **Rechner:** Linux-Server, virtuelle Maschine oder NAS mit Docker. Der Prozessor ist x86_64 (Intel/AMD) oder arm64.
- **Arbeitsspeicher:** mindestens 4 GB, empfohlen 8 GB. Unter 4 GB bricht `setup.sh` die Installation ab.
- **Festplatte:** mindestens 10 GB frei. Dokumente und Sicherungen brauchen mit der Zeit mehr.
- **Größe:** Für bis zu etwa 500 Einheiten und 10 Benutzer genügen 2 CPU-Kerne und 8 GB Arbeitsspeicher. Planen Sie
  1 GB Platte pro 1.000 Dokumente und die doppelte Datenbankgröße für den monatlichen Wiederherstellungstest ein.
- **Software:** Docker Engine mit Docker Compose v2.20 oder neuer (`docker compose version`).
- **Adresse:** ein Hostname, zum Beispiel `verwaltung.example.com`, mit einem DNS-Eintrag auf den Rechner.
- **E-Mail:** ein SMTP-Zugang Ihres E-Mail-Anbieters. Darüber gehen Einladungen, Briefe und Passwort-Links hinaus.
- **Ports**, je nach TLS-Modus:
  - Modus `caddy`: die Ports 80 und 443 sind aus dem Internet erreichbar. Das Zertifikat kommt von Let's Encrypt.
  - Modus `external`: ein freier Port hinter Ihrem eigenen Reverse Proxy, zum Beispiel dem des NAS.

## Paket holen

```bash
mkdir opentenancy && cd opentenancy
docker run --rm -v "$PWD:/out" ghcr.io/fabberner/opentenancy-installer:<Version>
```

Das schreibt `compose.yml`, `setup.sh`, `.env.example`, `caddy/`, `keycloak/` und dieses Handbuch in den Ordner.
Behalten Sie den Ordner: Er ist Ihre Installation.

## Installation Schritt für Schritt

1. Führen Sie im Ordner `./setup.sh` aus. Dafür brauchen Sie root-Rechte oder die Gruppe `docker`.
2. Das Skript prüft den Rechner: Docker und Compose, Prozessor, Arbeitsspeicher, Speicherplatz und Ports.
3. Es fragt nach:
   - dem Hostnamen und dem TLS-Modus (`caddy`, `external` oder `lan`, siehe [TLS-Modi](#tls-modi));
   - dem E-Mail-Anbieter (Voreinstellung für Mailgun, Brevo, Mailjet, Amazon SES oder Postmark, oder `other`) und
     dem SMTP-Server: Host, Port (587 mit STARTTLS oder 465 mit TLS), Benutzer, Passwort und Absenderadresse (siehe
     [E-Mails versenden](#e-mails-versenden));
   - dem Namen Ihrer Organisation und der E-Mail-Adresse ihres ersten Administrators;
   - der Sprache der Organisation (`de` oder `en`) und der Zeitzone;
   - dem Sicherungsziel und seinem Zugang (siehe [Sicherung](#sicherung)).
4. Es erzeugt alle Passwörter und Schlüssel und schreibt sie in `.env`. Nur Sie können die Datei lesen.
   **Bewahren Sie eine Kopie von `.env` sicher auf**: Ohne sie lässt sich eine Sicherung nicht wiederherstellen.
5. Es startet die Anwendung. Beim ersten Start werden die Images geladen; das dauert einige Minuten.
6. Am Ende zeigt es die Adresse und den **Einladungslink** des ersten Administrators, nur dieses eine Mal.
   Der Link wurde auch per E-Mail verschickt.
7. Nach der ersten Vollsicherung zeigt es den **Sicherungsschlüssel** einmal an und lässt ihn bestätigen.

Ohne Rückfragen, etwa für eine automatische Installation: Schreiben Sie die Antworten mit den Variablen aus
`.env.example` in eine Datei und rufen Sie `./setup.sh --answers <Datei>` auf.

Ein späterer Aufruf von `./setup.sh` prüft und startet die Installation nur. Die Geheimnisse ändert er nie.
`./setup.sh --reset` löscht `.env` vor dem ersten Start, wenn Sie neu beginnen möchten.

## Erste Anmeldung

1. Der erste Administrator öffnet den Einladungslink.
2. Er klickt auf „Registrieren“ und gibt Namen, E-Mail-Adresse und ein Passwort mit mindestens 12 Zeichen ein.
3. Er bestätigt seine E-Mail-Adresse über den Link in der E-Mail von Keycloak.
4. Er nimmt die Einladung an und sieht die leere Anwendung mit der Einführungstour.

Danach lädt er seine Kolleginnen und Kollegen unter Einstellungen → Benutzer ein. Wer sich ohne Einladung
registriert, sieht die Seite „Kein Zugriff“.

**Die Einladung ist abgelaufen** (nach 7 Tagen): Führen Sie `./setup.sh invite <E-Mail>` aus. Das geht nur, solange
die Organisation noch keinen Administrator hat.

## Sicherung

Die Installation sichert sich laufend auf ein Ziel **außerhalb des Rechners**. Das Ziel wählen Sie bei der
Einrichtung:

- **`s3`:** ein S3-kompatibler Speicher, zum Beispiel Hetzner Object Storage, IONOS, Wasabi oder AWS. Der Bucket
  muss bereits existieren.
- **`sftp`:** ein Server, den Sie mit einem SSH-Schlüssel ohne Passphrase erreichen, zum Beispiel eine Hetzner
  Storage Box.
- **`share`:** eine eingebundene Netzwerkfreigabe eines **anderen Geräts**, zum Beispiel eines zweiten NAS. Eine
  Freigabe auf der Datenplatte lehnt die Einrichtung ab.
- **`none`:** keine Sicherung. Nur für Tests: Die Anwendung zeigt Administratoren eine rote Warnung, bis ein Ziel
  eingerichtet ist.

**Was gesichert wird:**

- **Datenbank:** alle Daten der Anwendung und die Keycloak-Anmeldungen, mit jeder Änderung (WAL), mindestens einmal
  pro Minute. Sonntags um 02:00 läuft eine Vollsicherung, an den anderen Tagen eine differenzielle Sicherung.
- **Dokumente:** alle 5 Minuten kopiert. Ein gelöschtes Dokument wandert auf dem Ziel in einen Ordner
  `deleted/<Zeit>`.
- **Wiederherstellungstest:** Am ersten Sonntag jedes Monats um 04:00 wird die neueste Sicherung in eine temporäre Datenbank
  zurückgespielt und geprüft (Tabellen, Dokumente, Keycloak). Das Ergebnis steht im Status.

**Wie lange:** 4 Vollsicherungen bleiben erhalten (`BACKUP_RETENTION_FULL`). Sie können also etwa vier bis fünf
Wochen zurückgehen. Gelöschte Daten verschwinden nach höchstens fünf Wochen aus den Sicherungen.

**Der Sicherungsschlüssel:** Datenbanksicherungen und Dokumentkopie sind mit `BACKUP_KEY` verschlüsselt. Die
Einrichtung zeigt den Schlüssel einmal an und lässt ihn bestätigen. **Bewahren Sie ihn getrennt vom Rechner auf**,
zum Beispiel in einem Passwortmanager oder ausgedruckt im Tresor, zusammen mit einer Kopie von `.env`. Ohne den
Schlüssel kann nach einem Verlust des Rechners niemand eine Sicherung zurückspielen, auch wir nicht.

**Status prüfen:**

```bash
docker compose exec backup cat /backup-status/status.json
docker compose logs backup
```

Ab der nächsten Version zeigt die Anwendung den Status unter Einstellungen an.

**Ist das Ziel nicht erreichbar,** behält die Datenbank die Änderungen auf dem Rechner und sendet sie später. Der
Status zeigt, wie alt die letzte archivierte Änderung ist. Der freie Speicherplatz schrumpft dann; beheben Sie das
Problem mit dem Ziel bald.

## Wiederherstellung

**Nach einem Versehen** (Daten versehentlich gelöscht oder geändert) stellen Sie einen Zeitpunkt davor wieder her:

```bash
backup/restore.sh --time "2026-12-03 14:32"   # Zeit in OT_TIMEZONE, z. B. Europe/Berlin
backup/restore.sh --latest                    # bis zur letzten gesicherten Änderung
backup/restore.sh --time "2026-12-03 14:32" --dry-run   # zeigt nur, was passieren würde
```

1. Das Skript prüft die Zeit. Sie darf nicht vor der ältesten Sicherung liegen (es nennt die früheste mögliche Zeit)
   und nicht in der Zukunft.
2. Es fragt nach einer Bestätigung und stoppt dann Anwendung, Keycloak, Sicherungsjobs und Datenbank.
3. Es stellt die Datenbank in einem **neuen Volume** wieder her. Das alte Volume bleibt erhalten.
4. Es kopiert die Dokumente dieses Zeitpunkts zurück, auch solche, die später gelöscht wurden.
5. Es startet alles und legt eine neue Vollsicherung an.

Änderungen nach dem gewählten Zeitpunkt fehlen danach in der Anwendung. Sie bleiben im alten Volume, bis Sie es
entfernen: Prüfen Sie zuerst die Daten und führen Sie dann `backup/restore.sh --cleanup` aus.

**Nach dem Verlust des Rechners:**

1. Bereiten Sie einen neuen Rechner wie unter [Voraussetzungen](#voraussetzungen) vor und holen Sie das Paket in
   derselben Version.
2. Kopieren Sie Ihre gesicherte `.env` in den Ordner. Sie enthält den Sicherungsschlüssel und den Zugang zum Ziel.
3. Führen Sie `backup/restore.sh --latest --new-machine` aus.
4. Lassen Sie den DNS-Eintrag des Hostnamens auf den neuen Rechner zeigen.

Die Installation kommt mit allen Daten bis zur letzten Änderung zurück, die das Ziel erreicht hat.

## Updates

Neue Versionen stehen in den „Neuigkeiten“ der Anwendung und des Releases. Lesen Sie diese zuerst: Sie nennen
Änderungen und besondere Schritte, falls eine Version einmal welche braucht.

```bash
./update.sh 2027.1.0             # auf diese Version aktualisieren
./update.sh 2027.1.0 --dry-run   # nur die Prüfungen
./update.sh --rollback           # zurück zu Version und Daten vor dem letzten Update
```

Was `update.sh` tut:

1. **Prüfungen:** Die Version existiert und ist neuer als die installierte (nur vorwärts; Versionen überspringen
   ist in Ordnung), die Installation ist gesund und 5 GB Platte sind frei. Es lädt den neuen Installer und die
   Images, bevor sich etwas ändert; ein fehlendes Netz stoppt es also ohne Schaden. Ab dort übernimmt das
   `update.sh` der neuen Version, das Update folgt also schon den Regeln der Version, die es installiert.
2. **Wiederherstellungspunkt:** Es stoppt die Anwendung und legt eine differenzielle Sicherung mit einem benannten
   Wiederherstellungspunkt an.
3. **Neue Dateien:** Es ersetzt `compose.yml`, die Skripte und den Realm, behält `.env` und ergänzt neue
   Einstellungen mit ihren Standardwerten (es listet sie auf). Die alten Dateien bleiben in `.update-backup/`.
4. **Start:** Es startet die neue Version; die Datenbank wird beim Start migriert. Die Anwendung ist ein bis drei
   Minuten nicht erreichbar.
5. **Prüfung:** Ist die neue Version nach 10 Minuten nicht gesund, spielt es den Wiederherstellungspunkt zurück,
   startet von selbst wieder die alte Version und nennt die fehlgeschlagene Datenbankänderung.

`update-history.log` listet jedes Update mit Versionen, Zeiten und Wiederherstellungspunkt.

**Später zurück:** `./update.sh --rollback` stellt Datenbank und Dokumente auf den Wiederherstellungspunkt des
letzten Updates zurück und startet die alte Version. Alles, was seit dem Update eingegeben wurde, geht verloren; das
Skript nennt die Zeit und fragt vorher. Ein Zurück ist immer eine Wiederherstellung: Eine alte Version läuft nie auf
einer Datenbank, die eine neuere migriert hat.

**Ohne Sicherungsziel** gibt es keinen Wiederherstellungspunkt und keinen Weg zurück: `update.sh` lehnt ab, außer Sie
geben `--without-backup` an.

**Neue PostgreSQL-Version:** Bringt eine Version eine neue Hauptversion von PostgreSQL (zum Beispiel 18 → 19),
stellt der Datenbank-Container die Datenbank beim ersten Start mit `pg_upgrade` um (als Kopie; dafür ist so viel freier
Speicher nötig, wie die Datenbank belegt). Das Sicherungs-Repository folgt der neuen Version und legt eine Vollsicherung
an. Die Datenbank der alten Version bleibt als Weg zurück im Volume und wird beim nächsten erfolgreichen Update
entfernt. Die Umstellung braucht eine sauber beendete Datenbank; war sie das nicht, meldet der Container es und
startet nichts – starten Sie die vorherige Version einmal, beenden Sie sie mit `docker compose stop db` und
aktualisieren Sie erneut. Eine Wiederherstellung auf einen Zeitpunkt vor der Umstellung geht nur mit der vorherigen
Version (`./update.sh --rollback`).

**Unterbrochenes Update** (zum Beispiel SSH-Verbindung verloren): Führen Sie dasselbe `./update.sh <Version>` erneut
aus, um es zu beenden, oder `./update.sh --rollback`, um es rückgängig zu machen.

**Auf einem NAS ohne Shell für Skripte:** Legen Sie zuerst mit `backup/restore-point.sh` in der DSM-Aufgabenplanung
einen Wiederherstellungspunkt an (einmal ausführen). Ändern Sie dann `OT_VERSION` in `.env` und stoppen und erstellen
Sie das Projekt im Container Manager neu. Zurück geht es mit `backup/restore.sh --time "<Zeit des Punkts>"` und der
alten Version.

**Modus `external` mit dem Reverse Proxy auf einem anderen Rechner:** In den Versionen nach 2026.12.0-alpha.13 ist der
HTTP-Port nur auf `127.0.0.1` offen, sofern `.env` den Proxy nicht nennt. Tragen Sie vor dem Update seine IP-Adresse als
`OT_PROXY_ADDRESS` ein und setzen Sie `OT_HTTP_BIND='0.0.0.0'` und `OT_TRUSTED_PROXIES='<Adresse>/32'` (siehe
[TLS-Modi](#tls-modi)). Ein Proxy auf demselben Rechner leitet an `http://127.0.0.1:<Port>` weiter.

Die Anwendung prüft nicht selbst auf Updates; neue Versionen stehen unter
[Releases](https://github.com/fabberner/OpenTenancy/releases).

## E-Mails versenden

OpenTenancy versendet E-Mails (Einladungen, Briefe, Abrechnungen, Benachrichtigungen) über jeden SMTP-Server; es
gibt keinen anbieterspezifischen Code (Entscheidung 386). Für wenige E-Mails am Tag genügt das Postfach Ihrer
Domain, für mehr ein Versanddienst. `./setup.sh` fragt nach dem **Anbieter** und trägt Host und Port ein; Benutzer,
Passwort und Absender ergänzen Sie.

| Anbieter | `SMTP_HOST` | `SMTP_PORT` | `SMTP_USERNAME` / `SMTP_PASSWORD` | Daten in der EU |
| --- | --- | --- | --- | --- |
| Mailgun (`mailgun`, `mailgun-eu`) | `smtp.mailgun.org`, EU: `smtp.eu.mailgun.org` | 587 | SMTP-Zugang der Domain (Sending › Domain settings › SMTP credentials) | mit der EU-Region |
| Brevo (`brevo`) | `smtp-relay.brevo.com` | 587 | SMTP-Login und SMTP-Schlüssel (SMTP & API › SMTP) | ja (Frankreich) |
| Mailjet (`mailjet`) | `in-v3.mailjet.com` | 587 | API-Key und Secret-Key | ja (Frankreich) |
| Amazon SES (`ses-eu`) | `email-smtp.eu-central-1.amazonaws.com` | 587 | in der SES-Konsole erzeugte SMTP-Zugangsdaten (nicht die AWS-Zugriffsschlüssel) | Region Frankfurt |
| Postmark (`postmark`) | `smtp.postmarkapp.com` | 587 | das Server-API-Token als Benutzer und Passwort | nein (USA) |
| Eigenes Postfach (`other`) | der SMTP-Server Ihres E-Mail-Anbieters | 587 oder 465 | Adresse und Passwort des Postfachs | je nach Anbieter |

Port 587 verwendet STARTTLS (`SMTP_STARTTLS=true`), Port 465 TLS von Anfang an (`SMTP_SSL=true`); das
Installationsskript setzt beides passend zum Port. `SMTP_FROM` muss eine Adresse sein, von der der Anbieter den
Versand erlaubt.

**Vorher:**

- **Auftragsverarbeitungsvertrag (DSGVO):** E-Mails enthalten Namen und Adressen von Mietern. Schließen Sie den
  Auftragsverarbeitungsvertrag des Anbieters ab (Art. 28 DSGVO); Anbieter außerhalb der EU brauchen zusätzlich
  Standardvertragsklauseln.
- **Absenderdomain:** Tragen Sie die Einträge ein, die der Anbieter für Ihre Domain anzeigt – **SPF** (wer für die
  Domain senden darf), **DKIM** (Signatur) und **DMARC** (was Empfänger bei Fehlern tun). Ohne sie landen E-Mails
  oft im Spam.
- **Amazon SES** startet in einer Sandbox, die nur an bestätigte Adressen sendet; beantragen Sie vorher den
  Produktionszugang.

**Prüfen:** Öffnen Sie als Administrator **Einstellungen › Organisation › E-Mail** und klicken Sie auf
**Test-E-Mail senden**. Schlägt sie fehl, nennt die Seite das Problem – Benutzername oder Passwort abgelehnt, Server
nicht erreichbar, TLS fehlgeschlagen – und das Protokoll des Backends ebenso
(`docker compose logs backend | grep -i "test email"`).

## Postfächer mit Microsoft 365 und Google

Benutzer verbinden Postfächer im Posteingang. Die meisten Anbieter funktionieren mit einem App-Passwort. Für Microsoft 365 / Outlook.com und Google Workspace / Gmail können sich Benutzer stattdessen mit **Mit Microsoft 365 anmelden** oder **Mit Google anmelden** anmelden – sobald Sie beim Anbieter eine App registriert haben. Ohne Registrierung sind diese Knöpfe ausgeblendet.

Die Weiterleitungs-URI ist für beide gleich: `https://<Ihr Host>/api/v1/mailboxes/oauth/callback` (die Adresse aus `APP_PUBLIC_URL`).

**Microsoft Entra ID** (portal.azure.com › Microsoft Entra ID › App-Registrierungen › Neue Registrierung):
1. Unterstützte Kontotypen: Konten in einem beliebigen Organisationsverzeichnis und persönliche Microsoft-Konten (oder nur Ihre Organisation; dann tragen Sie Ihre Mandanten-ID als `MAIL_OAUTH_MICROSOFT_TENANT` ein).
2. Umleitungs-URI: Plattform **Web**, die Adresse oben.
3. API-Berechtigungen › Hinzufügen › Von meiner Organisation verwendete APIs › **Office 365 Exchange Online**, delegiert: `IMAP.AccessAsUser.All`, `SMTP.Send`; dazu Microsoft Graph `openid`, `email`, `offline_access`.
4. Zertifikate & Geheimnisse › Neuer geheimer Clientschlüssel. Anwendungs-(Client-)ID und den Wert des Geheimnisses tragen Sie in `.env` als `MAIL_OAUTH_MICROSOFT_CLIENT_ID` und `MAIL_OAUTH_MICROSOFT_CLIENT_SECRET` ein.
5. In Exchange müssen IMAP und authentifiziertes SMTP für die Postfächer erlaubt sein.

**Google Cloud** (console.cloud.google.com):
1. Projekt anlegen; unter **Google Auth Platform** den Zustimmungsbildschirm einrichten (intern bei Google Workspace, sonst extern) mit den Bereichen `openid`, `email` und `https://mail.google.com/`.
2. Clients › Client erstellen › **Webanwendung**, autorisierte Weiterleitungs-URI: die Adresse oben.
3. Client-ID und Clientschlüssel tragen Sie in `.env` als `MAIL_OAUTH_GOOGLE_CLIENT_ID` und `MAIL_OAUTH_GOOGLE_CLIENT_SECRET` ein.
4. Eine externe App, die Google nicht geprüft hat, funktioniert nur für die auf dem Zustimmungsbildschirm eingetragenen Testnutzer (höchstens 100), und deren Anmeldung läuft nach 7 Tagen ab. Für eine Verwaltung mit Google Workspace wählen Sie **intern**; sonst beantragen Sie die Prüfung.

Danach `docker compose up -d` (oder `./update.sh`) ausführen, damit das Backend die neuen Werte liest. Die Aktualisierungstokens werden mit `APP_SECRET_KEY` verschlüsselt gespeichert. Widerruft ein Benutzer den Zugriff oder läuft das Token ab, bittet der Posteingang um eine erneute Anmeldung.

## Automatischer Export in einen Ordner

Die Anwendung kann den vollständigen Export aller Daten (ZIP mit CSV-Dateien, Dokumenten und den Daten für einen Import) täglich, wöchentlich oder monatlich in einen Ordner des Rechners schreiben, zum Beispiel in einen eingebundenen Cloud-Speicher. Administratoren schalten ihn in der Anwendung ein (Einstellungen › Organisation › Daten exportieren und importieren); den Ordner legen Sie hier fest:

```sh
mkdir -p /mnt/cloud/opentenancy && chmod 770 /mnt/cloud/opentenancy
./setup.sh export-folder /mnt/cloud/opentenancy     # „off“ entfernt den Ordner wieder
```

- **Cloud-Speicher und Netzlaufwerke:** Binden Sie sie zuerst auf dem Rechner ein (zum Beispiel mit rclone, davfs2 oder CIFS), und verwenden Sie einen **Unterordner** der Einbindung. Fehlt das Laufwerk, fehlt auch der Unterordner, und die Administratoren bekommen eine Meldung, statt dass Dateien auf der falschen Platte landen. War das Laufwerk getrennt, führen Sie danach `docker compose restart backend` aus, damit die Anwendung es wieder sieht.
- **Rechte:** Die Anwendung läuft nicht als root. Sie schreibt als Mitglied der Gruppe, der der Ordner gehört; diese Gruppe braucht also Schreibrechte (`chmod g+w`). Laufwerke ohne Unix-Rechte bekommen Gruppe und Rechte über die Einbindung, zum Beispiel `gid=1000,dir_mode=0770,file_mode=0660` (CIFS) oder `--allow-other --gid 1000 --dir-perms 0770` (rclone). Ändert sich die Gruppe, führen Sie den Befehl erneut aus.
- **Datenschutz:** Die Exporte enthalten personenbezogene Daten. Vergeben Sie in der Anwendung ein Passwort, wenn der Ordner Ihren Rechner verlässt (AES-256; öffnen Sie die Dateien mit 7-Zip oder Keka).
- **Keine Sicherung:** Zugänge, das Änderungsprotokoll und Einstellungen wie Postfächer sind nicht Teil eines Exports. Behalten Sie die [Sicherung](#sicherung).

## Texterkennung (OCR)

Der Container `ocr` erkennt den Text von Scans und Fotos von Briefen, damit die Suche sie über ihren Inhalt findet (OCRmyPDF und Tesseract, Deutsch und Englisch). Er ist standardmäßig eingeschaltet: `.env` enthält `COMPOSE_PROFILES='ocr'` und `APP_OCR_URL='http://ocr:8090'`; `update.sh` ergänzt beides in einer älteren `.env`.

- **Ressourcen:** Image von etwa 400 MB; gemessen auf einer Synology mit AMD Ryzen R1600 (2 Kerne): Foto eines Briefs 2,3 s, einseitiger Scan 6,5 s, zehnseitiger Scan 28 s, in der Spitze etwa 340 MB Arbeitsspeicher (Grenze 1 GB). Es wird immer nur ein Dokument erkannt, damit die Anwendung flüssig bleibt.
- **Abschalten,** etwa auf einem kleinen Rechner: beide Werte auf `''` setzen und `docker compose up -d --remove-orphans` ausführen. PDFs mit Text bleiben durchsuchbar; Scans und Fotos werden nur über ihren Namen gefunden. Dokumente, die auf die Erkennung warten, behalten, was ihre Textebene hatte.
- **Datenschutz:** Dateien gehen nur vom Backend zum Container im internen Netz; der Container speichert nichts und protokolliert keine Inhalte.

## Überwachung

Administratoren sehen den Sicherungsstatus in der Anwendung unter Einstellungen › Sicherung: eine Ampel, die letzten
Sicherungen, den Wiederherstellungstest, den freien Speicherplatz und die Version. Beginnt ein Problem, erhält jeder
Administrator eine Aufgabe und eine E-Mail, alle 24 Stunden eine Erinnerung und eine E-Mail, wenn es behoben ist.
Halten Sie mindestens zwei Administratoren.

Auf dem Rechner:

```bash
docker compose ps                                  # alle Dienste "healthy"
docker compose exec backup cat /backup-status/status.json
docker compose logs --since 1h backend backup      # die Logs enthalten keine personenbezogenen Daten
```

### Logs

Jede Zeile des Backend-Logs nennt die Anfrage (`[4f2c9a1b77de0a11 o=3 u=12 p=- updateLease]`: Anfrage-ID,
Organisation, Benutzer, Portalkonto, Operation) oder den Hintergrundjob; Datensätze werden mit Typ und ID genannt, nie
mit Name, Adresse, E-Mail oder IBAN. Meldet ein Benutzer einen Fehler mit Referenz, suchen Sie danach:

```bash
docker compose logs backend | grep 4f2c9a1b77de0a11
```

`ERROR`-Zeilen sind Fehler der Anwendung (mit Stacktrace), `WARN`-Zeilen abgelehnte Anfragen, gleichzeitige
Änderungen, fehlgeschlagene E-Mails und Speicherfehler, `INFO`-Zeilen fachliche Ereignisse (Abrechnung versendet,
Sammellauf, Kontoauszug importiert, Einladung, Rollen, Portalzugang) und der Start mit Version. Für einen
Log-Sammler (Loki, Elasticsearch …) setzen Sie `LOG_FORMAT=json` in `.env` und starten neu: Die Zeilen werden JSON im
Elastic Common Schema mit denselben Feldern.

## TLS-Modi

- **`caddy`** (Standard): Der mitgelieferte Caddy antwortet auf den Ports 80 und 443 und holt ein Zertifikat von
  Let's Encrypt. Der DNS-Eintrag des Hostnamens muss auf den Rechner zeigen, und beide Ports müssen aus dem Internet
  erreichbar sein. HTTPS wird erzwungen (HSTS).
- **`external`**: Ein anderer Reverse Proxy übernimmt TLS und leitet an den gewählten HTTP-Port weiter, zum Beispiel
  8080. Leiten Sie alle Pfade von `https://<Host>` weiter und geben Sie die Header `X-Forwarded-For` und
  `X-Forwarded-Proto` mit; der Proxy muss die Adresse des Clients an `X-Forwarded-For` anhängen (das tun die meisten).
  Nur der Reverse Proxy darf die Adresse des Clients nennen, denn Ratenbegrenzungen und Bestätigungsnachweise verwenden
  sie:
  - **Proxy auf demselben Rechner** (zum Beispiel der eines NAS): Leiten Sie an `http://127.0.0.1:<Port>` weiter. Der
    Port ist nur auf `127.0.0.1` offen, kein anderer Rechner erreicht ihn also und kann sich als Proxy ausgeben.
  - **Proxy auf einem anderen Rechner:** Die Einrichtung fragt nach seiner IP-Adresse (`OT_PROXY_ADDRESS`). Der Port
    ist dann auf allen Schnittstellen offen, und nur Anfragen dieser Adresse dürfen den Client nennen; leiten Sie an
    `http://<Rechner>:<Port>` weiter und sperren Sie den Port in Ihrer Firewall für alle anderen.

  OpenTenancy liest `X-Forwarded-For` von rechts, eine vom Client selbst mitgeschickte Adresse zählt also nicht. In
  den Modi `caddy` und `lan` gilt kein Proxy als vertrauenswürdig: Der Header eines Clients zählt nie.
- **`lan`:** Die Installation ist nur in Ihrem lokalen Netz erreichbar, zum Beispiel unter
  `https://192.168.1.20:8443`. Die Einrichtung fragt nach der Adresse des Rechners im Netz (IP oder Name) und einem
  freien Port. Caddy stellt das Zertifikat aus seiner eigenen Zertifizierungsstelle aus, deshalb warnt der Browser
  beim ersten Aufruf. Wer die Warnung vermeiden will, exportiert einmalig das Stammzertifikat von Caddy und vertraut
  ihm auf den eigenen Rechnern:

  ```bash
  docker compose cp caddy:/data/caddy/pki/authorities/local/root.crt caddy-root.crt
  ```

  Unter macOS öffnen Sie die Datei und wählen in der Schlüsselbundverwaltung „Immer vertrauen“; unter Windows
  doppelklicken Sie sie und installieren sie unter „Vertrauenswürdige Stammzertifizierungsstellen“.

  **Telefone und Tablets** richten Sie über die Seite `https://<Adresse>:<Port>/device-setup` ein (ohne Anmeldung).
  Sie zeigt den Fingerabdruck des Stammzertifikats, einen QR-Code der Seite, ein Profil für iPhone und iPad und das
  Zertifikat für Android, jeweils mit den Schritten (bleibt die Seite in Safari auf einem iPhone weiß, laden Sie das
  Profil auf einem Mac und senden es per AirDrop). `setup.sh` gibt am Ende die Adresse und den Fingerabdruck aus;
  vergleichen Sie beide. Administratoren finden die Seite auch unter Einstellungen › Betrieb › Sicherung. Erst danach
  lässt sich OpenTenancy auf den Home-Bildschirm legen. Mieter und Eigentümer erreichen das Portal in diesem Modus
  nicht von außen; soll das Portal von außen erreichbar sein, nutzen Sie den Modus `caddy` oder `external` mit einer
  eigenen Domain. Ein späterer Wechsel zu `caddy` oder `external` geht über `OT_TLS_MODE`, `OT_HOST` und
  `COMPOSE_FILE` in `.env`; der Realm behält die alte Adresse, passen Sie daher seine Redirect-URIs in der
  Keycloak-Konsole an.

Die Keycloak-Konsole erreichen Sie nur aus privaten Netzen. Sie liegt unter `https://<Host>/auth/admin`, mit dem
Benutzer `admin` und dem Passwort `KEYCLOAK_ADMIN_PASSWORD` aus `.env`. Anfragen aus dem Internet erhalten 403. Dafür
braucht es die echte Adresse des Besuchers:

- **Docker Desktop und Docker ohne Root-Rechte (rootless)** verbergen sie, jeder Besucher scheint dann aus einem privaten
  Netz zu kommen. Verwenden Sie für eine Installation im Internet Docker Engine unter Linux; sonst warnt die Einrichtung.
- **IPv6:** Die Modi `caddy` und `lan` öffnen ihre Ports nur über IPv4, denn Docker verbirgt auch die Adresse von
  IPv6-Besuchern. Der DNS-Eintrag des Hostnamens sollte vom Typ A sein, ohne AAAA. Wer IPv6 anbieten will, legt eine
  Datei `ipv6.yml` mit `networks: {internal: {enable_ipv6: true}}` und den Ports aus `ports-caddy.yml` mit `[::]:` statt
  `0.0.0.0:` an, nennt sie in `COMPOSE_FILE` in `.env` und prüft von außen, dass `/auth/admin` über IPv6 403 ergibt.

## Sicherheit

- **Updates:** Installieren Sie neue Versionen bald; sie enthalten Sicherheitskorrekturen der Anwendung, von Java,
  PostgreSQL und Keycloak.
- **Passwörter:** Die Anmeldung verlangt 12 Zeichen. Bitten Sie Ihre Kolleginnen und Kollegen, einen Passwortmanager
  zu nutzen.
- **Keycloak-Konsole:** nur aus privaten Netzen erreichbar, mit Schutz gegen das Durchprobieren von Passwörtern
  (Einrichtung und Update schalten ihn ein). Leiten Sie `/auth/admin` in Ihrem eigenen Reverse Proxy nicht weiter.
- **Portal veröffentlichen:** Mieter und Eigentümer erreichen das Portal unter demselben Hostnamen. Veröffentlichen
  Sie nur Port 443 (Modus `caddy`) oder Ihren Reverse Proxy; Datenbank, Keycloak und Dokumentenspeicher haben keine
  Ports.
- **`.env`:** enthält alle Geheimnisse. Lassen Sie sie nur für Sie lesbar (Modus 600) und sichern Sie sie getrennt
  zusammen mit dem Sicherungsschlüssel.
- **Der Rechner:** Halten Sie Betriebssystem und Docker aktuell und erlauben Sie SSH nur mit Schlüsseln.
- **Eingebaut (Sicherheitsanalyse vom November 2026):**
  - Der Browser erhält eine strenge Content-Security-Policy: Skripte nur von der Installation, keine Einbettung durch fremde Seiten.
  - Refresh-Tokens sind nur einmal verwendbar.
  - Die API-Dokumentation ist abgeschaltet.
  - Die Images laufen, wo möglich, ohne root und werden vor jedem Release auf bekannte Schwachstellen geprüft.
- **Eingebaut (Sicherheitsanalyse vom Dezember 2026):**
  - Die Anwendung verbindet sich als `ot_app` mit der Datenbank, eingeschränkt durch Row-Level Security, und migriert
    als `ot_owner`, der kein Superuser ist; das Superuser-Passwort (`POSTGRES_PASSWORD`) bleibt in den Containern von
    Datenbank und Sicherung (das erste Update auf diese Version legt `ot_owner` und `OT_OWNER_PASSWORD` selbst an).
  - Dateien werden nie als Seiten der Anwendung geöffnet; nur Bilder und PDFs werden direkt angezeigt.
  - Ratenbegrenzungen und Bestätigungsnachweise verwenden die Adresse des Clients, auch hinter Ihrem eigenen Reverse
    Proxy.
  - Adressen von Paperless-ngx, Postfächern und Messdiensten dürfen nicht in das Netz der Installation zeigen
    (Datenbank, Speicher, Keycloak); einen Paperless-ngx-Container, den Sie der Installation hinzufügen, erlauben Sie
    mit `APP_OUTBOUND_ALLOWED_HOSTS` in `.env`.
- **Eigener Reverse Proxy:** Lassen Sie die Sicherheits-Header der Anwendung bestehen (überschreiben Sie nicht
  `Content-Security-Policy` oder `X-Frame-Options`) und leiten Sie nur `/` und `/auth/` ohne `/auth/admin` weiter.

## Geänderte Versionen

OpenTenancy steht unter der GNU Affero General Public License 3.0 (AGPL-3.0). Wenn Sie die veröffentlichten Images
unverändert betreiben, müssen Sie nichts tun: **Ihr Menü** › **Über** verlinkt den Quelltext der laufenden Version.

Wenn Sie den Code ändern und andere Ihre Version über das Netz nutzen lassen (Mitarbeiter, Mieter, Eigentümer),
verlangt Abschnitt 13 der Lizenz, dass Sie ihnen den Quelltext **Ihrer** Version anbieten. Veröffentlichen Sie ihn,
zum Beispiel in einem eigenen Repository, und tragen Sie dessen Adresse in `.env` ein:

```sh
SOURCE_URL='https://git.example.com/unsere-verwaltung/opentenancy'
```

Führen Sie danach `docker compose up -d` aus; **Über** verlinkt ab dann Ihr Repository.

## Synology-NAS

- Installieren Sie im Paket-Zentrum den **Container Manager**. Aktivieren Sie SSH unter Systemsteuerung →
  Terminal & SNMP.
- Melden Sie sich per SSH an und arbeiten Sie in einem Ordner auf einem Volume, zum Beispiel
  `/volume1/docker/opentenancy`. Führen Sie die Befehle mit `sudo` aus, oder geben Sie Ihrem Benutzer einmalig
  Zugriff auf Docker (danach ohne `sudo`): `sudo /usr/syno/sbin/synogroup --add docker <Benutzer>` und
  `sudo chown root:docker /var/run/docker.sock`, dazu eine ausgelöste Aufgabe beim Hochfahren (Systemsteuerung →
  Aufgabenplanung, Benutzer `root`) mit `sleep 60; chown root:docker /var/run/docker.sock`, weil DSM den Besitzer
  des Sockets zurücksetzt.
- DSM belegt die Ports 80 und 443 selbst. Wählen Sie den Modus `external` mit einem freien Port, zum Beispiel 8090 (DSM nutzt 8080 oft selbst).
- Legen Sie den Reverse Proxy unter Systemsteuerung → Anmeldeportal → Erweitert → Reverse Proxy an:
  - Quelle: HTTPS, Ihr Hostname, Port 443;
  - Ziel: HTTP, `127.0.0.1`, Port 8090.
  - Fügen Sie unter „Benutzerdefinierter Header“ die Einträge „WebSocket“ sowie `X-Forwarded-For` und
    `X-Forwarded-Proto` hinzu.
- Holen Sie das Zertifikat für den Hostnamen unter Systemsteuerung → Sicherheit → Zertifikat (Let's Encrypt).
- Getestet mit DSM 7.4.1 und Container Manager (Docker 24, Compose 2.20). Compose 2.20 warnt nach einer
  Wiederherstellung, das Datenbank-Volume sei „nicht von Docker Compose angelegt“; das ist erwartet und harmlos.

## Fehlersuche

**Ein Dienst startet nicht:** `docker compose ps` zeigt, welcher; `docker compose logs <Dienst>` zeigt, warum. Das
Backend startet nicht, solange ein Geheimnis in `.env` noch einen Platzhalter wie `change-me` hat.

**E-Mails kommen nicht an.** Die Installation läuft auch ohne E-Mail weiter: Der Einladungslink steht im Terminal.
So prüfen Sie die SMTP-Einstellungen:

```bash
docker compose logs backend | grep -i mail
```

Korrigieren Sie `SMTP_*` in `.env` (siehe [E-Mails versenden](#e-mails-versenden)), führen Sie `docker compose up -d`
aus und senden Sie unter **Einstellungen › Organisation › E-Mail** eine Test-E-Mail. Solange keine E-Mails ankommen,
kann
der Administrator eine E-Mail-Adresse in der Keycloak-Konsole bestätigen: Benutzer → der Benutzer →
„E-Mail verifiziert“.

**Die Einladung ist abgelaufen:** `./setup.sh invite <E-Mail>`, solange die Organisation keinen Administrator hat.

**Let's Encrypt schlägt fehl** (Modus `caddy`): Der DNS-Eintrag muss auf den Rechner zeigen und die Ports 80 und 443
müssen aus dem Internet erreichbar sein; `docker compose logs caddy` nennt den Grund.

**Die Platte ist voll:** Solange das Sicherungsziel nicht erreichbar ist, behält die WAL-Archivierung die Änderungen
auf dem Rechner. Beheben Sie zuerst das Problem mit dem Ziel; danach gibt die Datenbank den Platz selbst frei.

## Deinstallation

```bash
docker compose down            # stoppt alles, die Daten bleiben in den Volumes
docker compose down -v         # löscht auch Datenbank, Dokumente und Zertifikate auf diesem Rechner
```

Die Sicherungen auf dem Ziel werden nicht gelöscht: Sie laufen mit der Aufbewahrung ab, oder Sie löschen den Ordner
`opentenancy/` auf dem Ziel selbst. Ohne den Sicherungsschlüssel kann niemand sie lesen.

## Eine Organisation pro Installation

Eine Installation dient genau einer Organisation, und die Einrichtung legt genau eine an. Getrennte Firmen
erhalten je eine eigene Installation. So bleiben ihre Daten, Sicherungen und Updates voneinander unabhängig.

## Dateien der Installation

| Datei | Inhalt |
|---|---|
| `.env` | Ihre Einstellungen und alle Geheimnisse (Modus 600). Sichern Sie die Datei getrennt. |
| `compose.yml` | Die Dienste. Updates ersetzen die Datei; bitte nicht ändern. |
| `ports-caddy.yml`, `ports-external.yml`, `ports-lan.yml` | Die veröffentlichten Ports des TLS-Modus. |
| `caddy/` | Weiterleitung: `/auth` an Keycloak, alles andere an die Anwendung. |
| `keycloak/realm.json` | Der Anmelde-Realm. Er wird einmal beim ersten Start importiert. |
| `storage/s3.json` | Die Schlüssel des Dokumentenspeichers (erzeugt). |
| `backup/restore.sh` | Wiederherstellung auf einen Zeitpunkt, auch auf einem neuen Rechner. |
| `update.sh` | Update auf eine neue Version und Rollback. |
| `backup/restore-point.sh` | Ein Wiederherstellungspunkt von Hand, z. B. vor einem Update im Container Manager. |
| `update-history.log`, `.update-backup/` | Die Updates mit ihren Wiederherstellungspunkten und die Dateien früherer Versionen. |
| `backup-share.yml` | Bindet die Freigabe des Sicherungsziels `share` ein. |
| `export-folder.yml` | Bindet den Ordner des automatischen Exports ein. |
| `backup/ssh/id` | Der SSH-Schlüssel des Sicherungsziels `sftp` (von der Einrichtung kopiert). |

Die Daten liegen in Docker-Volumes: `db-data` (Datenbank), `storage-data` (Dokumente) und `caddy-data` (Zertifikate).
