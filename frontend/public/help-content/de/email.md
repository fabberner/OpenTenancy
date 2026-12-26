# E-Mail und Postfächer

OpenTenancy verbindet Ihre E-Mail-Postfächer: ein gemeinsames Postfach der Verwaltung (zum Beispiel info@) und Ihr eigenes Postfach. Der **Posteingang** zeigt deren E-Mails direkt vom Mailserver – OpenTenancy kopiert sie nicht.

## Wer darf das? {#permissions}

- **Jeder Benutzer** kann im **Posteingang** ein eigenes Postfach verbinden; nur er sieht es.
- **Administratoren** verbinden gemeinsame Postfächer der Organisation unter **Einstellungen** › **Organisation** › **Gemeinsame Postfächer**.
- Gemeinsame Postfächer sehen alle, die personenbezogene Daten lesen dürfen: **Administratoren**, **Verwalter** und **Sachbearbeiter**. Ändern oder entfernen können sie nur Administratoren.

<!-- decision 413 -->

## Postfach verbinden {#connect}

![Das Fenster „Postfach verbinden“](email-connect.png)

1. Öffnen Sie **Kommunikation** › **Posteingang** in der Navigation und wählen Sie **Postfach verbinden**.
2. Geben Sie die **E-Mail-Adresse** und einen **Namen** ein, zum Beispiel „Hausverwaltung Muster“.
3. Wählen Sie Ihren **Anbieter**: IONOS, STRATO, WEB.DE, GMX, Telekom, Outlook.com oder Gmail tragen die Server ein. Bei anderen Anbietern wählen Sie **Anderer Anbieter** und tragen **Posteingangsserver (IMAP)**, **Postausgangsserver (SMTP)**, **Port** und **Verschlüsselung** aus der Anleitung Ihres Anbieters ein.
4. **Benutzername** ist meist die E-Mail-Adresse; sie wird eingetragen.
5. Geben Sie das **Passwort** ein. Viele Anbieter verlangen statt des normalen Passworts ein **App-Passwort**, das Sie in den Kontoeinstellungen des Anbieters erstellen.
6. **Testen** meldet sich an beiden Servern an und nennt das Problem, falls es nicht klappt. **Speichern** verbindet das Postfach.

<!-- decisions 414, 419 -->

## Microsoft 365 und Google {#oauth}

Hat der Betreiber der Installation OpenTenancy bei Microsoft oder Google registriert, zeigt das Fenster **Postfach verbinden** die Knöpfe **Mit Microsoft 365 anmelden** und **Mit Google anmelden**. Ein Klick führt zur Anmeldung des Anbieters; nach Ihrer Zustimmung kommen Sie mit verbundenem Postfach in den Posteingang zurück – ein App-Passwort ist nicht nötig, und es wird keines gespeichert. Administratoren setzen vorher das Häkchen **Gemeinsames Postfach der Organisation**, um so das gemeinsame Postfach zu verbinden.

Läuft die Anmeldung ab oder wurde der Zugriff beim Anbieter widerrufen, sagt der Posteingang es; **Erneut anmelden** in den Postfach-Einstellungen erneuert sie. Melden Sie sich mit demselben Postfach an wie zuvor; ein anderes verbinden Sie als neues Postfach.

<!-- requirement 161, decision 414 -->

## E-Mails lesen {#inbox}

![Der Posteingang ohne Postfach](email-inbox-empty.png)

- Wählen Sie über der Liste **Postfach** und **Ordner**; **Absender oder Betreff suchen** sucht auf dem Mailserver.
- Ungelesene E-Mails sind fett. Das Öffnen markiert eine E-Mail auch auf dem Mailserver als gelesen; **Als ungelesen markieren** nimmt das zurück.
- Anhänge laden Sie mit einem Klick herunter.
- **Verschieben nach …** an einer geöffneten E-Mail verschiebt sie in einen anderen Ordner des Mailservers; das Menü nennt die anderen Ordner (**Posteingang** für den Posteingang). Markierungen und die Kennzeichnung „OpenTenancy“ wandern mit.
- Das Kästchen vor einer E-Mail wählt sie aus, bis zu 20 der Seite. Mit einer Auswahl übernimmt **Übernehmen (3)** sie nacheinander (siehe unten), und **Verschieben (3)** verschiebt sie in einen Ordner; **Auswahl aufheben** beendet sie. Auch ein Wechsel von Ordner, Seite oder Postfach hebt die Auswahl auf.
- Das Zahnrad neben dem Ordner öffnet die **Postfach-Einstellungen**: Server oder Passwort ändern oder **Postfach entfernen**. Die E-Mails bleiben auf dem Mailserver.

<!-- decision 415, requirement 218 -->

## E-Mail in die Korrespondenz übernehmen {#take-over}

1. Öffnen Sie die E-Mail im **Posteingang** und wählen Sie **Übernehmen**.
2. Das Fenster **Neue Notiz** öffnet sich mit Betreff, Text, Absender und Datum der E-Mail. Gehört die Absenderadresse zu genau einem Kontakt, ist der Kontakt gewählt – mit seinem laufenden Mietvertrag und der Liegenschaft, wenn er genau einen hat. Sonst wählen Sie sie aus den Vorschlägen oder suchen sie.
3. **Speichern** legt die Notiz mit der Original-E-Mail (`.eml`) und ihren Anhängen als Dokumente des ersten Objekts ab. Im Posteingang zeigt die E-Mail danach **Übernommen**, und der Mailserver behält die Markierung „OpenTenancy“, wo er das unterstützt.

Die E-Mail erscheint im [Verlauf](communication.md#timeline) von Liegenschaft, Einheit, Mietvertrag und Kontakt und unter **Korrespondenz** › **E-Mails** (siehe [Korrespondenz](letters.md#sent)).

- **Absender ohne Kontakt:** Hat kein Kontakt die Absenderadresse, sagt das Fenster es und bietet **Neuer Kontakt** an. Das Kontaktformular öffnet sich mit E-Mail-Adresse und Namen des Absenders; der neue Kontakt ist für die Notiz gewählt.
- **Schon übernommen:** Ist die E-Mail schon in der Korrespondenz, sagt das Fenster es und bietet **Eintrag öffnen** an, das die vorhandene Notiz zeigt. Speichern Sie trotzdem, wird sie ein zweites Mal abgelegt.
- **Mehrere E-Mails:** Wählen Sie sie in der Liste aus und wählen Sie **Übernehmen (3)**. Das Fenster öffnet sich einmal je E-Mail, von oben nach unten, jeweils mit den Angaben ihres eigenen Absenders; der Titel sagt **E-Mail 1 von 3 übernehmen**. **Speichern** übernimmt die E-Mail, **Überspringen** macht mit der nächsten weiter, **Abbrechen** beendet den Rest. Eine Bestätigung nennt, wie viele übernommen und übersprungen wurden.

<!-- requirement 159, decision 416; requirement 218, decisions 620 and 621 -->

## Antworten und weiterleiten {#reply}

**Antworten** an einer geöffneten E-Mail öffnet **Antworten** mit dem Absender als Empfänger, „AW:“ vor dem Betreff und dem zitierten Text. Die Antwort geht aus demselben Postfach, verweist auf die beantwortete E-Mail und wird in der Korrespondenz bei den Kontakten mit der Empfängeradresse abgelegt (siehe [Per E-Mail senden](letters.md#send-email)).

**Weiterleiten** öffnet **Weiterleiten** ohne Empfänger, mit „WG:“ vor dem Betreff und Absender, Datum, Betreff und Empfängern der E-Mail über ihrem Text. Die Anhänge der E-Mail stehen mit Namen darunter; entfernen Sie die, die nicht mitgehen sollen, mit dem Kreuz an ihrem Chip. Zusammen dürfen sie höchstens 20 MB groß sein. Die weitergeleitete E-Mail geht aus demselben Postfach, liegt in dessen Ordner für gesendete E-Mails und in der Korrespondenz bei den Kontakten mit einer Empfängeradresse.

<!-- requirement 160; requirement 218, decision 622 -->

## E-Rechnungen {#e-invoices}

Anhänge, die XRechnungen oder ZUGFeRD-Rechnungen sind, tragen die Kennzeichnung **E-Rechnung**. Administratoren, Verwalter und Buchhalter wählen neben dem Anhang **Als Rechnung erfassen**: Das Fenster **Rechnung erfassen** öffnet sich mit den Werten der Rechnung und der angehängten Datei. Siehe [E-Rechnungen](bills.md#e-invoices).

<!-- requirement 182, decision 517 -->

## Gut zu wissen {#good-to-know}

- Der Posteingang zeigt immer den aktuellen Stand des Mailservers; in einem anderen E-Mail-Programm gelöschte oder verschobene E-Mails verschwinden auch hier. Ordner legen Sie in Ihrem E-Mail-Programm an und benennen sie dort um; OpenTenancy verschiebt E-Mails nur zwischen vorhandenen Ordnern eines Postfachs.
- Einige alte Mailserver können eine einzelne E-Mail nicht sicher verschieben; OpenTenancy sagt das dann und lässt die E-Mail, wo sie ist. Verschieben Sie sie in Ihrem E-Mail-Programm. <!-- requirement 218 -->
- Passwörter werden verschlüsselt gespeichert und nie wieder angezeigt. Wenn Sie die Einstellungen ändern, behält ein leeres Passwortfeld das gespeicherte Passwort – außer Sie ändern einen Server oder Port: Dann geben Sie das Passwort erneut ein, damit es nie an einen Server geht, für den es nicht eingegeben wurde. <!-- open-source audit, finding 5.4 -->
- Hat der Betreiber keinen geheimen Schlüssel gesetzt (`APP_SECRET_KEY`, siehe [Installation und Betrieb](installation-and-operation.md#email)), lassen sich keine Postfächer verbinden.
- Der E-Mail-Server der Installation für Benachrichtigungen und Einladungen ist davon getrennt; er wird unter **Einstellungen** › **Organisation** › **E-Mail** eingestellt. Administratoren können dort stattdessen ein gemeinsames Postfach wählen, das die E-Mails der Anwendung sendet (siehe [Organisationseinstellungen](organization-settings.md#email)). <!-- requirement 218, decision 624 -->
- Bei einer Installation aus dem Selbsthosting-Paket dürfen IMAP- und SMTP-Server nicht in das Netz der Installation selbst zeigen (zum Beispiel `localhost`); OpenTenancy lehnt sie mit einer Meldung ab. <!-- requirement 188, decision 548 -->
- Ein über Microsoft 365 oder Google angemeldetes Postfach erhält eine E-Mail, die Organisation und Benutzer nennt, die es verbunden haben. So bemerkt der Inhaber eine unerwartete Anmeldung und kann den Zugriff im Konto des Anbieters entfernen. Verbinden, Ändern und Entfernen von Postfächern steht im Änderungsprotokoll, Passwort und Token nicht. <!-- requirement 188, decision 549 -->

## Rechtlicher Hintergrund {#legal}

_Keine Rechtsberatung._ E-Mails von Mietern und Eigentümern enthalten personenbezogene Daten. Gemeinsame Postfächer sind deshalb nur für Rollen sichtbar, die personenbezogene Daten lesen dürfen; Ihr eigenes Postfach sehen nur Sie.

## Verwandte Kapitel {#related}

- [Korrespondenz](letters.md)
- [Kommunikation](communication.md)
- [Organisationseinstellungen](organization-settings.md)
- [Benutzer und Rollen](users-and-roles.md)
