# Benachrichtigungen

Die Glocke oben rechts zeigt Ihnen, was Ihre Aufmerksamkeit braucht: neue Schadensmeldungen und Anfragen aus dem Portal, Antworten, fällige Aufgaben, Fristen von Abrechnungen und Mietrückstände. Je Anlass wählen Sie, ob Sie zusätzlich sofort eine E-Mail erhalten, eine tägliche Zusammenfassung oder keine E-Mail.

## Wer darf das? {#permissions}

Alle Mitarbeitenden sehen ihre eigenen Benachrichtigungen – und nur zu Datensätzen, die ihre Rolle bearbeiten darf: Wer nur lesen darf, erhält zum Beispiel keine zu Tickets. Administratoren legen den Standard der Organisation für die E-Mails fest.

<!-- requirement 143, decisions 382–384 -->

## Die Glocke {#bell}

![Die Glocke mit ihrer Liste](notifications-bell.png)

1. Die Zahl an der Glocke ist die Zahl der ungelesenen Benachrichtigungen. Sie wird jede Minute aktualisiert, solange die Seite offen ist.
2. Klicken Sie auf die Glocke, um die neuesten Benachrichtigungen zu sehen, die neuesten zuerst; ungelesene sind fett.
3. Ein Klick auf eine Benachrichtigung öffnet den Datensatz – das Ticket, die Anfrage, die Aufgaben. Sie gilt dann als gelesen.
4. **Alle als gelesen markieren** in der Liste oder auf der Seite setzt die Zahl zurück.
5. **Alle Benachrichtigungen** öffnet die Seite **Benachrichtigungen** mit allen; **Anzeigen** › **Nur ungelesene** und **Anlass** filtern die Liste.

## E-Mails {#emails}

![Die Auswahl je Anlass](notifications-preferences.png)

1. Öffnen Sie Ihr Menü oben rechts (Ihr Name) › **Benachrichtigungen** oder **Benachrichtigungen** auf der gleichnamigen Seite.
2. Wählen Sie je Anlass: **Sofort** – eine E-Mail innerhalb weniger Minuten; **Tägliche Zusammenfassung** – eine E-Mail um 7:00 Uhr mit allem seit der letzten Zusammenfassung; **Aus** – nur die Glocke.
3. Klicken Sie auf **Speichern**.

Anlässe, die innerhalb weniger Minuten zusammenkommen, werden in einer E-Mail verschickt, z. B. „3 neue Tickets“.

## Standard der Organisation {#defaults}

Administratoren öffnen **Einstellungen** › **Organisation** › **Standard-Benachrichtigungen** und wählen genauso. Der Standard gilt für alle Benutzer, die nichts anderes gewählt haben; die eigene Wahl eines Benutzers geht immer vor.

## Anlässe {#occasions}

| Anlass                                                    | Wer sie erhält                                                                                      | E-Mail im Standard       |
| --------------------------------------------------------- | --------------------------------------------------------------------------------------------------- | ------------------------ |
| Neue Tickets aus dem Portal                               | der Verantwortliche der Liegenschaft; ist keiner eingetragen: alle, die Aufgaben bearbeiten         | sofort                   |
| Antworten in Tickets                                      | der Bearbeiter des Tickets; ohne Bearbeiter: wie oben                                               | sofort                   |
| Neue Anfragen aus dem Portal                              | der Verantwortliche der Liegenschaft; ist keiner eingetragen: alle, die über Anfragen entscheiden   | sofort                   |
| Antworten in Anfragen                                     | wie neue Anfragen                                                                                   | sofort                   |
| Morgen fällige Aufgaben                                   | der Bearbeiter; ohne Bearbeiter: der Verantwortliche der Liegenschaft der Aufgabe                   | tägliche Zusammenfassung |
| Überfällige Aufgaben (einmal, am Tag nach der Fälligkeit) | wie oben                                                                                            | tägliche Zusammenfassung |
| Fristen von Nebenkostenabrechnungen (vier Wochen vorher)  | der Verantwortliche der Liegenschaft; ist keiner eingetragen: alle, die Abrechnungen erstellen      | tägliche Zusammenfassung |
| Mietrückstände nach dem Mahnlauf                          | der Verantwortliche der Liegenschaft; ist keiner eingetragen: alle, die in der Buchhaltung arbeiten | tägliche Zusammenfassung |
| Neue Dokumente im Dokumenteneingang (Paperless-ngx)       | alle, die den Dokumenteneingang sehen (nur mit Verbindung zu Paperless-ngx)                         | sofort                   |
| Automatischer Export fehlgeschlagen                       | alle Administratoren                                                                                | sofort                   |
| Technische Probleme                                       | alle Administratoren                                                                                | sofort                   |
| E-Mail nicht zugestellt                                   | wer die E-Mail gesendet hat, sonst der Verantwortliche der Liegenschaft                             | sofort                   |
| Einladung nicht zugestellt                                | alle Administratoren                                                                                | sofort                   |
| Export oder Import fehlgeschlagen                         | wer ihn gestartet hat                                                                               | sofort                   |
| Online-Bestätigung abgelaufen                             | wer sie gesendet hat                                                                                | sofort                   |
| Eigentümerberichte per Post                               | alle, die Stammdaten bearbeiten                                                                     | tägliche Zusammenfassung |
| Verbrauchsinformationen per Post                          | alle, die Stammdaten bearbeiten                                                                     | tägliche Zusammenfassung |

Wer eine Antwort schreibt, wird nie benachrichtigt, und nur Benutzer, deren Rolle den Datensatz bearbeiten darf, erhalten eine Benachrichtigung. Die täglichen Anlässe werden um 6:00 Uhr geprüft, einmal am Tag.

## Gut zu wissen {#good-to-know}

- **Ohne Namen:** Die E-Mails nennen nur den Anlass, die Nummer (z. B. T-000012) und den Link – keine Titel, Texte oder Namen von Mietern. Die Einzelheiten sehen Sie nach der Anmeldung.
- **Eigene Aktionen** lösen nie eine Benachrichtigung an Sie aus.
- **Deaktivierte Benutzer** erhalten keine Benachrichtigungen.
- **Löschung:** Gelesene Benachrichtigungen werden nach 90 Tagen gelöscht, ungelesene nach 180 Tagen.
- E-Mails laufen wie Briefe über den Postausgang der Organisation; schlägt der Versand fehl, wird er wiederholt. Siehe [Wenn eine E-Mail nicht zugestellt wird](letters.md#undelivered).

<!-- decision 383 -->

## Rechtlicher Hintergrund {#legal}

Die E-Mails verlassen die Anwendung, deshalb enthalten sie keine personenbezogenen Daten von Mietern oder Eigentümern (Art. 5 Abs. 1 lit. c DSGVO, Datenminimierung); Benachrichtigungen werden nach den genannten Fristen gelöscht. Keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Tickets](tickets.md)
- [Organisation](organization-settings.md)
- [Benutzer und Rollen](users-and-roles.md)
