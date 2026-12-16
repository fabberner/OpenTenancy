# Installation und Betrieb

Auf dem eigenen Server oder NAS installiert, sichert sich die Anwendung laufend selbst und zeigt Administratoren, ob die Daten sicher sind. Dieses Kapitel beschreibt den Sicherungsstatus in der Anwendung und die Desktop-App. Installation, Sicherung und Wiederherstellung auf dem Rechner beschreibt das Handbuch, das zum Installationspaket gehört. Einen Überblick über Funktionen, Installation und Support gibt die Produkt-Website, die nach der Testphase veröffentlicht wird.

## Wer darf das? {#permissions}

**Administratoren** sehen **Einstellungen** › **Betrieb** › **Sicherung** und erhalten die Aufgaben und E-Mails zu Problemen der Sicherung. Andere Rollen und die Portale sehen nichts von der Sicherung.

Die **Desktop-App** kann jeder Benutzer verwenden; sie zeigt dieselben Seiten und Rechte wie der Browser.

<!-- decision 253, requirement 083 -->

## Der Sicherungsstatus {#backup-status}

**Einstellungen** › **Betrieb** › **Sicherung** zeigt oben eine Ampel:

- **Grün:** „Ihre Daten sind gesichert.“
- **Gelb:** Die Sicherung braucht Aufmerksamkeit, zum Beispiel weil die Datenplatte voll wird.
- **Rot:** Ihre Daten sind nicht sicher gesichert.

Darunter stehen fünf Karten:

- **Datenbanksicherung:** die letzte Voll- und die letzte differenzielle Sicherung mit Zeit und Größe und wie lange die letzte gesicherte Änderung her ist.
- **Wiederherstellungstest:** der letzte monatliche Test mit Datum, wie viele Prüfungen bestanden wurden, und das Datum des nächsten Tests. Der Test läuft am ersten Sonntag des Monats um 4:00 Uhr.
- **Dokumente:** die letzte Kopie der Dokumente und die Zahl der Dateien.
- **Speicher:** der freie Platz auf der Datenplatte, die Art des Sicherungsziels und wie weit eine Wiederherstellung zurückreicht.
- **Version:** die installierte Version der Anwendung.

![Sicherungsstatus](installation-and-operation-backup-status.png)

In der Entwicklungsumgebung sagt die Seite nur, dass es keine Sicherung gibt.

## Probleme und was zu tun ist {#backup-problems}

Beginnt ein Problem, erhält jeder Administrator eine Aufgabe „Problem mit der Sicherung: …“ und eine E-Mail. Solange Probleme bestehen, folgt alle 24 Stunden eine Erinnerung per E-Mail. Ist ein Problem behoben, wird seine Aufgabe erledigt und eine E-Mail „Problem mit der Sicherung behoben“ folgt.

| Problem                                               | Wann                                                                                            | Stufe                              |
| ----------------------------------------------------- | ----------------------------------------------------------------------------------------------- | ---------------------------------- |
| Kein Sicherungsziel eingerichtet                      | Die Installation wurde ohne Sicherungsziel eingerichtet.                                        | rot, bis ein Ziel eingerichtet ist |
| Änderungen werden nicht gesichert                     | Die Datenbank kann ihre Änderungen seit mehr als 15 Minuten nicht an das Sicherungsziel senden. | rot                                |
| Seit mehr als 8 Tagen keine Vollsicherung             | Die wöchentliche Vollsicherung ist fehlgeschlagen oder lief nicht.                              | rot                                |
| Der Wiederherstellungstest ist fehlgeschlagen         | Der monatliche Test konnte die neueste Sicherung nicht zurückspielen und prüfen.                | rot                                |
| Seit mehr als fünf Wochen kein Wiederherstellungstest | Der monatliche Test lief nicht.                                                                 | gelb                               |
| Die Datenplatte ist fast voll                         | Mehr als 85 % der Platte sind belegt (über 95 % rot).                                           | gelb oder rot                      |
| Der Sicherungsdienst meldet sich nicht                | Sein Status fehlt, ist unlesbar oder älter als 30 Minuten.                                      | rot                                |
| Dokumente werden nicht kopiert                        | Die letzte Kopie der Dokumente ist älter als eine Stunde.                                       | gelb                               |

Die Seite nennt zu jedem Problem, was zu tun ist. Die meisten Probleme brauchen jemanden mit Zugang zum Rechner, zum Beispiel Ihren IT-Dienstleister: Das Sicherungsziel ist nicht erreichbar, sein Zugang ist abgelaufen oder der Sicherungsdienst steht. Die Befehle beschreibt das Handbuch des Installationspakets.

## Die Version {#version}

Die installierte Version steht auf der Karte **Version** der Sicherungsseite und unter den Kapiteln der Hilfe, zum Beispiel „Version 2026.12.0-alpha.1“. Versionen sind Kalenderversionen: Jahr, Monat und eine laufende Nummer.

## Version, Lizenz und Quelltext {#license}

**Ihr Menü** › **Über** zeigt die installierte Version, die Lizenz der Software, einen Link zu ihrem Quelltext – bei einem Release genau zum Quelltext dieser Version – und die Website opentenancy.org. **Lizenzen von Drittanbietern** führt zur Liste der enthaltenen Komponenten und ihrer Lizenzen; dieselben Links stehen unter den Kapiteln dieser Hilfe. Die Software steht unter der GNU Affero General Public License 3.0 (AGPL-3.0). Wer eine geänderte Version betreibt, muss den Nutzern ihren Quelltext anbieten; Installationen aus geändertem Quelltext tragen dafür ihre eigene Quelltext-Adresse ein.

OpenTenancy ist ein Hobbyprojekt: Fragen und Fehlermeldungen (am besten als Issue auf GitHub) werden nach Möglichkeit beantwortet, ohne feste Reaktionszeiten, zugesicherte Wartung oder Gewährleistung.

<!-- decision 258, requirement 101, decision 581 -->

## Updates {#updates}

Wer den Rechner betreut, aktualisiert die Installation mit einem Befehl, zum Beispiel `./update.sh 2027.1.0`. Vor dem Update hält die Anwendung für ein bis drei Minuten an und ein Wiederherstellungspunkt wird angelegt. Startet die neue Version nicht, kommt die alte von selbst zurück. Ist später etwas nicht in Ordnung, führt `./update.sh --rollback` zurück zu Version und Daten vor dem Update; alles, was seitdem eingegeben wurde, geht verloren. Lesen Sie vor dem Update die „Neuigkeiten“ der neuen Version. Bringt eine Version eine neue Hauptversion der Datenbank (PostgreSQL), stellt das Update die Datenbank selbst um und dauert einige Minuten länger; die Datenbank der alten Version bleibt bis zum nächsten Update als Weg zurück auf dem Rechner. Das Handbuch des Installationspakets beschreibt jeden Schritt. Seit Dezember 2026 enthält das Paket die Texterkennung für Scans (Container `ocr`); sie lässt sich in der `.env` abschalten (Handbuch, Abschnitt „Texterkennung“).

## E-Mail {#email}

![Die E-Mail-Einstellungen mit der Test-E-Mail](installation-and-operation-email.png)

Die Installation versendet alle E-Mails über einen SMTP-Server, den der Betreiber in der Datei `.env` einträgt (`SMTP_*`). Administratoren sehen **Absenderadresse** und **SMTP-Server** unter **Einstellungen** › **Organisation** › **E-Mail**; ist kein Server eingetragen, warnt die Seite, dass keine E-Mails versendet werden können.

1. Klicken Sie auf **Test-E-Mail senden**. Die Test-E-Mail geht sofort an die E-Mail-Adresse Ihres eigenen Benutzers, am Postausgang vorbei.
2. Die Seite zeigt das Ergebnis: gesendet, oder warum nicht – Benutzername oder Passwort abgelehnt, Server nicht erreichbar, verschlüsselte Verbindung fehlgeschlagen.
3. Korrigieren Sie `SMTP_*` in `.env`, starten Sie die Installation neu und senden Sie erneut eine Test-E-Mail.

Eine Organisation kann ihre E-Mails stattdessen über eines ihrer gemeinsamen Postfächer senden; ihre Administratoren wählen das im selben Abschnitt (siehe [Organisationseinstellungen](organization-settings.md#email)). E-Mails zur Sicherung gehen immer über den Server aus `.env`. <!-- requirement 218 -->

Welcher Versanddienst sich eignet – Mailgun, Brevo, Mailjet, Amazon SES, Postmark oder Ihr eigenes Postfach –, deren Servernamen und was für die Absenderdomain einzurichten ist (SPF, DKIM, DMARC), beschreibt die Anleitung des Installationspakets („E-Mails versenden“ in seiner README).

<!-- requirement 146, decision 386 -->

## Protokolle und Fehlerreferenzen {#logs}

Geht etwas unerwartet schief, nennt die Meldung eine Referenz, zum Beispiel „Die Änderungen konnten nicht gespeichert werden. Referenz: 4f2c9a1b77de0a11“. Geben Sie die Referenz an die Person weiter, die Ihre Installation betreut: Sie führt zum genauen Eintrag im Protokoll des Servers.

- Das Protokoll nennt Organisationen, Benutzer und Datensätze nur mit Nummern – nie Namen, Adressen, E-Mail-Adressen oder IBANs.
- Wer die Installation betreut, findet das Protokoll mit `docker compose logs backend` und kann es für einen Log-Sammler auf JSON umstellen; das Handbuch des Installationspakets beschreibt beides.

<!-- requirement 128, decisions 368, 369, ADR-045 -->

## Nächtliche Läufe und technische Probleme {#operating-problems}

Vieles erledigt die Anwendung nachts von selbst: Sie berechnet Mieten und Hausgeld, schlägt Mahnungen vor, legt Aufgaben an, erinnert an Fristen und erstellt Monatsberichte und Verbrauchsinformationen. War die Anwendung zu dieser Zeit aus oder der Computer im Ruhezustand, holt sie das beim nächsten Start nach – auch für mehrere Nächte. Nichts wird doppelt berechnet oder verschickt.

Schlägt ein Lauf fehl, versucht die Anwendung es nach zehn Minuten, nach einer Stunde und danach alle vier Stunden noch einmal. Ein einzelner fehlerhafter Datensatz hält die übrigen nicht auf. Ab dem zweiten Fehlschlag sehen Administratoren auf der **Übersicht** den Kasten **Technische Probleme** und erhalten einmal eine Benachrichtigung. Der Kasten nennt, was nicht funktioniert und seit wann; er verschwindet von selbst, sobald der Lauf wieder klappt.

Der Kasten erscheint auch, wenn der Mailserver keine E-Mails annimmt, weil er nicht erreichbar ist oder die Anmeldung ablehnt. Prüfen Sie dann die Zugangsdaten des E-Mail-Versands. Was in der Zwischenzeit fehlgeschlagen ist, steht im [Postausgang](letters.md#undelivered). <!-- requirement 209, decision 591 -->

Weitere Probleme, die der Kasten nennt:

- **Gespeicherte Passwörter sind nicht lesbar:** Der geheime Schlüssel (`APP_SECRET_KEY`) fehlt oder ist nicht mehr derselbe, etwa nach einem Umzug oder einer Wiederherstellung ohne die alte Datei `.env`. Setzen Sie den alten Schlüssel wieder ein. Haben Sie ihn nicht mehr, geben Sie die Passwörter der Postfächer, der Messdienste und des automatischen Exports sowie das API-Token von Paperless-ngx erneut ein. <!-- requirement 211, decision 596 -->
- **Paperless-ngx oder die Texterkennung antwortet seit einer Stunde nicht:** Prüfen Sie, ob der Dienst läuft. Was wartet, wird danach von selbst nachgeholt. <!-- requirement 211, decision 597 -->
- **Der automatische Export schlägt fehl, oder Dateien von Dokumenten fehlen:** siehe [Daten exportieren und importieren](organization-settings.md#data). <!-- requirement 210 -->

![Der Kasten „Technische Probleme“ auf der Übersicht](installation-and-operation-problems.png)

**Das können Sie tun:**

1. Klicken Sie auf **Öffnen**, wenn der Kasten einen Eintrag nennt, und prüfen Sie dessen Angaben.
2. Bleibt das Problem, geben Sie der Person, die Ihre Installation betreut, den Text und den Zeitpunkt weiter. Das Protokoll nennt die Ursache.

<!-- requirement 208, decisions 588, 589 -->

## Telefone und Tablets im lokalen Netz {#devices}

Eine Installation, die nur in Ihrem lokalen Netz läuft (Modus „lan“ des Installationspakets), hat ein Zertifikat ihrer eigenen Zertifizierungsstelle. Telefone und Tablets kennen es nicht: Der Browser warnt, und OpenTenancy lässt sich nicht auf den Home-Bildschirm legen. Richten Sie das Stammzertifikat einmal auf jedem Gerät ein:

1. **Einstellungen** › **Betrieb** › **Sicherung** zeigt in diesem Modus die Karte **Telefone und Tablets**. Klicken Sie auf **Geräte einrichten**, oder öffnen Sie die Adresse der Installation mit `/device-setup` dahinter, zum Beispiel `https://192.168.1.20:8443/device-setup`.
2. Scannen Sie den QR-Code dieser Seite mit dem Telefon, damit sie sich dort öffnet.
3. Vergleichen Sie den **Fingerabdruck** mit dem, der beim Einrichten der Installation ausgegeben wurde. Nur wenn er übereinstimmt, folgen Sie den Schritten für **iPhone und iPad** (Profil installieren, dann das Zertifikat unter Zertifikatsvertrauenseinstellungen einschalten) oder für **Android** (CA-Zertifikat installieren).

Bleibt die Seite in Safari auf einem iPhone weiß, öffnen Sie sie stattdessen auf einem Mac, klicken Sie auf **Profil laden** und senden Sie die Datei per **AirDrop** an das iPhone. Das iPhone zeigt dann in den Einstellungen **Profil geladen**; installieren Sie es dort mit **Installieren** und schalten Sie das Zertifikat wie beschrieben ein.

Die Seite braucht keine Anmeldung und enthält nur das öffentliche Stammzertifikat. Sein privater Schlüssel bleibt auf Ihrem Server. Entfernen Sie Profil oder Zertifikat, wenn ein Gerät Ihre Organisation verlässt. Mieter und Eigentümer erreichen das Portal in diesem Modus nicht von außen; dafür braucht die Installation eine eigene Domain, und dann ist auf den Geräten nichts einzurichten.

<!-- requirement 119, decisions 348, 349 -->

## Die Desktop-App {#desktop}

Statt im Browser können Sie in der Desktop-App **OpenTenancy** für Windows, macOS und Linux arbeiten. Sie öffnet Ihre Installation – zum Beispiel auf Ihrem NAS oder einem gemieteten Server – in einem eigenen Fenster mit Menü und ohne Browser-Tabs. Sie zeigt dieselben Seiten mit derselben Anmeldung und denselben Rechten wie der Browser und speichert keine Geschäftsdaten auf dem Computer. Mieter und Eigentümer nutzen das Portal weiter im Browser. Wie Sie ganz ohne Server allein auf diesem Computer arbeiten, steht in [Desktop-App auf diesem Computer](desktop-local.md).

![Die Startseite der Desktop-App mit zwei Installationen](installation-and-operation-desktop.png)

1. **Installieren:** Wer Ihre Installation betreut, gibt Ihnen das Paket für Ihr System – `.exe` für Windows, `.dmg` für macOS, `.deb` oder `.AppImage` für Linux.
   - **Windows:** Die Testversionen sind noch nicht signiert. Zeigt Windows „Der Computer wurde durch Windows geschützt“, klicken Sie auf **Weitere Informationen** und **Trotzdem ausführen**.
   - **macOS:** Ziehen Sie die App in **Programme**. Beim ersten Start lehnt macOS die nicht signierte App ab: Öffnen Sie **Systemeinstellungen** › **Datenschutz & Sicherheit** und klicken Sie neben der Meldung zu „OpenTenancy“ auf **Dennoch öffnen**. Mit [Homebrew](https://brew.sh) installieren Sie die App auch im Terminal mit `brew install --cask fabberner/tap/opentenancy` und holen neue Versionen mit `brew upgrade --cask opentenancy`. <!-- decision 580 -->
   - **Linux:** Installieren Sie das `.deb`-Paket (Debian, Ubuntu) oder machen Sie das `.AppImage` ausführbar und starten Sie es.
2. **Installation hinzufügen:** Geben Sie beim ersten Start unter **Adresse** die Adresse Ihrer Installation ein, zum Beispiel `https://192.168.1.20:8443`, und auf Wunsch einen **Namen**, dann klicken Sie auf **Hinzufügen**. Die App prüft die Adresse und öffnet die Installation.
3. **Dem Zertifikat vertrauen:** Ein NAS im lokalen Netz nutzt oft ein eigenes Zertifikat, das Ihr Computer nicht kennt. Die App zeigt dann einmal seinen **Fingerabdruck**. Vergleichen Sie ihn mit dem Fingerabdruck, den Ihnen die Person nennt, die die Installation eingerichtet hat, und klicken Sie auf **Vertrauen**. Die App merkt sich das Zertifikat für diese Adresse.
4. **Anmelden** wie im Browser.

**Arbeiten mit der App:**

- Bei jedem Start zeigt die App ihre Startseite, sodass Sie die Installation wählen – einen Server oder die auf diesem Rechner. Die zuletzt verwendete steht vorne und ist mit **Zuletzt verwendet** markiert; **Enter** öffnet sie. Melden Sie sich dort erneut an. Mit **Beim Start die zuletzt verwendete Installation direkt öffnen** überspringen Sie die Startseite.
- **Mehrere Installationen,** zum Beispiel Ihre eigenen Häuser und die eines Auftraggebers: Fügen Sie alle hinzu; **OpenTenancy** › **Installation wählen …** im Menü (Strg+Umschalt+O, auf dem Mac Cmd+Umschalt+O) führt zurück zur Liste. **Entfernen** löscht nur den Eintrag in der App, nie Daten der Installation.
- **Downloads** wie PDFs und Exporte fragen, wo sie gespeichert werden. Links auf andere Websites und E-Mail-Adressen öffnen sich in Ihrem Browser oder E-Mail-Programm.
- Das Menü **Navigation** bietet **Zurück**, **Vorwärts** und **Neu laden**, das Menü **Ansicht** den Zoom; **OpenTenancy** › **Über OpenTenancy** zeigt die Version der App und der Installation.
- **Updates in der Testphase:** Die App aktualisiert sich noch nicht selbst. Wer Ihre Installation betreut, gibt Ihnen das neue Paket; installieren Sie es über das alte, Ihre Liste der Installationen bleibt erhalten.

<!-- decisions 272, 288, 289, 290, requirement 099 -->

## Gut zu wissen {#good-to-know}

- **Aufbewahrung und Löschung:** 4 Vollsicherungen bleiben erhalten, eine Wiederherstellung reicht also etwa vier bis fünf Wochen zurück. Gelöschte Daten verschwinden nach höchstens fünf Wochen aus den Sicherungen.
- **Der Sicherungsschlüssel:** Sicherungen sind verschlüsselt. Ohne den Schlüssel, den die Einrichtung einmal angezeigt hat, kann sie nach einem Verlust des Rechners niemand zurückspielen. Bewahren Sie ihn getrennt vom Rechner auf.
- **Export und Datensicherung:** Die Datensicherung stellt die ganze Installation wieder her und läuft von selbst. Der [Export](organization-settings.md#data) nimmt die Daten einer Organisation mit – lesbar in Excel und importierbar in eine andere Installation; er lässt sich auch [automatisch in einen Ordner](organization-settings.md#automatic-export) schreiben. <!-- requirements 155, 206 -->
- **Server im Netz der Installation:** Adressen von Paperless-ngx, Postfächern und Messdiensten dürfen nicht in das Netz der Installation zeigen (Datenbank, Speicher, Anmeldung). Läuft Paperless-ngx als Container der Installation, trägt der Betreiber seinen Hostnamen in `.env` unter `APP_OUTBOUND_ALLOWED_HOSTS` ein. <!-- requirement 188, decision 548 -->
- **Keine Update-Prüfung:** Solange die Images privat sind, sucht die Anwendung nicht selbst nach neuen Versionen; neue Versionen stehen in den „Neuigkeiten“.
- In der Anwendung lässt sich nichts starten: Sicherungen laufen von selbst, eine Wiederherstellung erfolgt auf dem Rechner.
- Seite und E-Mails nennen die Art des Sicherungsziels, nie seine Adresse, Zugangsdaten oder Pfade.
- Eine Installation ohne Änderungen sendet nichts an das Sicherungsziel, und das ist kein Problem: Nur ein fehlgeschlagener Versuch zählt.
- Ohne aktiven Administrator erhält niemand die E-Mails, das Problem bleibt aber bestehen und wird dem nächsten Administrator angezeigt. Halten Sie mindestens zwei Administratoren.
- Nach einer Wiederherstellung auf einen früheren Zeitpunkt werden Probleme, die nicht mehr bestehen, innerhalb von 5 Minuten als behoben markiert.

<!-- decisions 252, 253, 254, requirements 083, 084 -->

## Rechtlicher Hintergrund {#legal}

Nach der DSGVO (Art. 32) muss, wer personenbezogene Daten verarbeitet, ihre Verfügbarkeit nach einem Zwischenfall rasch wiederherstellen können und die Maßnahmen regelmäßig überprüfen. Die laufende Sicherung mit monatlichem Wiederherstellungstest und die Warnungen in der Anwendung helfen Ihnen dabei. Auch Sicherungen sind eine Verarbeitung personenbezogener Daten: Sie gehören in Ihr Verzeichnis der Verarbeitungstätigkeiten, und gelöschte Daten verschwinden nach höchstens fünf Wochen daraus. Sicherungen sind kein Archiv im Sinne der GoBD: Dokumente mit Aufbewahrungsfristen bleiben in der Anwendung (siehe [Aufbewahrung](documents.md#retention)). Dies ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Benutzer und Rollen](users-and-roles.md)
- [Aufgaben](tasks.md)
- [Desktop-App auf diesem Computer](desktop-local.md)
