# Korrespondenz

Briefe entstehen aus Vorlagen mit Platzhaltern, die die Anwendung ausfüllt – für einen Mieter oder Kontakt oder als Serienbrief an alle Mieter einer Liegenschaft. Jeder Brief wird als PDF gespeichert; er lässt sich drucken oder per E-Mail senden.

## Wer darf das? {#permissions}

- **Administratoren**, **Objektbetreuer**, **Sachbearbeiter** und **Buchhaltung** schreiben Briefe und senden E-Mails. Ein Brief mit Zugangscode für das Portal braucht das Recht, zum Portal einzuladen (Administratoren, Objektbetreuer, Sachbearbeiter); andere sehen weder den Code noch den Brief als PDF.
- Vorlagen ändern **Administratoren** und **Objektbetreuer**.
- Absendername und Antwortadresse legen Administratoren in den [Einstellungen der Organisation](organization-settings.md#settings) fest.

<!-- decision 52, decision 71 -->

## Einen Brief schreiben {#write}

1. Klicken Sie auf der Seite eines Mietvertrags oder Kontakts auf **Brief schreiben**.
2. Wählen Sie die **Vorlage**. Betreff und Text werden ausgefüllt und lassen sich für diesen Brief ändern. Die **Vorschau** zeigt das Ergebnis; Platzhalter ohne Wert werden aufgelistet („Ohne Wert (im Brief leer)“).
3. **PDF erstellen** für einen Brief per Post oder **Per E-Mail senden**.

![Brief schreiben](letters-write.png)

Bei einem Mietvertrag sind alle aktuellen Mieter Empfänger. Hat ein Mieter keine E-Mail-Adresse, sagt die Anwendung das vor dem Versand; schicken Sie diesen Brief per Post.

Briefe an Mieter und Kontakte mit Portalzugang erscheinen in ihrem Portal unter **Dokumente** › **Briefe**, sobald sie geschrieben sind. Abschalten lässt sich das in den Organisationseinstellungen mit **Briefe im Portal zeigen**; siehe [Organisationseinstellungen](organization-settings.md#settings).

## Serienbriefe {#serial}

Auf der Seite einer Liegenschaft schreibt **Brief an alle Mieter** einen Brief an alle oder ausgewählte laufende Mietverhältnisse: ein PDF zum Drucken oder eine E-Mail je Mietverhältnis, wenn alle Mieter eine E-Mail-Adresse haben – die übrigen per Post.

Jeder Brief wird in der Korrespondenzsprache seiner Mieter geschrieben; die Bestätigung nennt die Anzahl, zum Beispiel „14 Briefe geschrieben: 12 auf Deutsch, 2 auf Englisch“. Für eine Liegenschaft außerhalb Deutschlands warnt der Dialog wie beim einzelnen Brief, wenn der Text auf deutsches Recht (§) verweist – siehe [Rechtsordnung](jurisdictions.md#framework). <!-- requirement 217 -->

Dieselbe Nachricht für alle Bewohner – etwa eine Wasserabsperrung – senden Sie besser als [Rundschreiben](circulars.md): über das Portal, per E-Mail, per Brief und als Aushang in einem Schritt, mit einem Text für alle.

<!-- decision 64 -->

## Versendete Briefe und E-Mails {#sent}

**Kommunikation** › **Korrespondenz** im Menü (früher **Briefe**) hat fünf Reiter:

- **Briefe:** alle Briefe mit Datum, Empfänger, Betreff und Versandweg; suchen Sie nach Betreff oder Empfänger, filtern Sie nach **Versandweg** (Post oder E-Mail) und **Status** der E-Mail (**Wartet**, **Versendet**, **Fehlgeschlagen**), sortieren Sie nach Datum. <!-- requirement 221 --> **PDF öffnen** zeigt den Brief.
- **E-Mails:** die in der Korrespondenz abgelegten E-Mails – aus dem [Posteingang](email.md#take-over) übernommen oder in einer Notiz aus einer `.eml`-Datei gelesen – mit Datum, Absender, Betreff, den gespeicherten Dateien und wen sie betreffen. Suchen Sie nach Betreff, Absender oder Empfänger, filtern Sie nach **Richtung** (**Empfangen** oder **Gesendet**); ein Klick auf den Betreff öffnet die E-Mail mit Text und Dateien. <!-- requirement 159 -->
- **Postausgang E-Mail:** alle E-Mails – auch Abrechnungen, Mahnungen, Protokolle und Eigentümerabrechnungen – mit Status **Wartet**, **Versendet** oder **Fehlgeschlagen**. Suchen Sie nach Betreff oder Empfänger, filtern Sie nach Status und **Art**; ein Klick auf eine E-Mail öffnet sie mit Empfängern, Text und Anhängen. Eine fehlgeschlagene E-Mail zeigt den Grund; **Erneut senden** versucht es noch einmal.
- **Rundschreiben:** die Rundschreiben an die Mieter einer Liegenschaft mit ihrem Lesestand, siehe [Rundschreiben](circulars.md#sent). <!-- requirement 178 -->
- **Vorlagen:** die Vorlagen (siehe unten); durchsuchen Sie sie nach Namen und filtern Sie nach Sprache und Kategorie.

Die Reiter **Briefe** und **E-Mails** filtern außerdem nach **Liegenschaft**, **Kontakt** und **Zeitraum**:

- **Liegenschaft:** Briefe und E-Mails ihrer Mietverträge, Tickets und Mieterhöhungen und die bei der Liegenschaft selbst abgelegten.
- **Kontakt:** Suchen Sie den Kontakt im Filter; er zeigt, was an den Kontakt gerichtet oder mit ihm verknüpft ist, und auch, was die Mietverträge betrifft, in denen er Mieter ist.
- **Zeitraum:** das Datum des Briefs oder das Datum der E-Mail.

Die Filter der Briefe bleiben in der Adresse der Seite, ein Lesezeichen oder Link behält sie also.

<!-- requirement 134; requirement 218, decision 619 -->

![E-Mails](letters-emails.png)

E-Mails enthalten nur die Anrede und einen kurzen Text; das Dokument hängt als PDF an. Das Öffnen von E-Mails wird nicht verfolgt.

<!-- decisions 61, 62, 63 -->

### Wenn eine E-Mail nicht zugestellt wird {#undelivered}

Nimmt der Mailserver eine E-Mail nicht an, versucht die Anwendung es etwa einen Tag lang immer wieder. Ist die Adresse ungültig oder lehnt der Mailserver sie ab, gibt sie sofort auf. Danach steht die E-Mail auf **Fehlgeschlagen**, und Sie erhalten eine [Benachrichtigung](notifications.md#occasions):

1. Öffnen Sie **Postausgang E-Mail** und filtern Sie nach dem Status **Fehlgeschlagen**. Unter dem Status steht der Grund.
2. Ist die Adresse falsch, korrigieren Sie sie beim Kontakt und senden das Schreiben neu. **Erneut senden** verwendet die alte Adresse.
3. War der Mailserver nicht erreichbar, klicken Sie auf **Erneut senden**.

Können gar keine E-Mails verschickt werden, sehen Administratoren das auch auf der Übersicht unter [Technische Probleme](installation-and-operation.md#operating-problems).

Die Anwendung erkennt nur, was der Mailserver ihr sofort meldet. Kommt später eine Unzustellbarkeitsnachricht, liegt sie in Ihrem Posteingang.

<!-- requirement 209, decisions 590, 591 -->

## Per E-Mail aus einem Postfach senden {#send-email}

Briefe und Dokumente gehen aus Ihrem eigenen oder einem gemeinsamen [Postfach](email.md#connect) hinaus:

1. Wählen Sie **Per E-Mail senden** (Umschlag mit Pfeil) in der Zeile eines Briefs unter **Korrespondenz** › **Briefe** oder eines Dokuments in den Dokumenten einer Liegenschaft, eines Mietvertrags oder Kontakts.
2. **Aus Postfach** ist Ihr eigenes Postfach, wenn Sie eines haben, sonst ein gemeinsames. Die Mieter des Mietvertrags oder der Kontakt werden als Empfänger angeboten – ein Klick übernimmt sie in **An**; weitere Adressen tippen Sie durch Kommas getrennt ein.
3. Prüfen Sie **Betreff** und **Text**; der Brief oder das Dokument hängt an (alle Anhänge zusammen höchstens 20 MB).
4. **Senden** verschickt die E-Mail über den Server des Postfachs und legt eine Kopie in dessen Ordner für gesendete E-Mails („Sent“ wird angelegt, wenn es keinen gibt).

![Einen Brief per E-Mail senden](letters-send.png)

Die E-Mail wird als gesendete E-Mail in der Korrespondenz abgelegt, beim Mietvertrag, Kontakt oder der Liegenschaft des Dokuments – unter **Korrespondenz** › **E-Mails** und im [Verlauf](communication.md#timeline). Schlägt das Senden fehl, wird nichts abgelegt und der Grund angezeigt. Ohne verbundenes Postfach erklärt das Fenster, wie Sie eines verbinden; der E-Mail-Server der Installation dient nur für Benachrichtigungen.

<!-- requirement 160, decision 418 -->

## Vorlagen {#templates}

Die Anwendung bringt Vorlagen mit für allgemeine Briefe an Mieter und Kontakte, die Terminankündigung, den Handwerkerauftrag, die Wohnungsgeberbestätigung (§ 19 BMG), Mieterhöhungsschreiben für Index- und Vergleichsmiete, die Einzugsbestätigung und den Brief **Zugang zum Online-Portal** mit Zugangscode (siehe [Portale](portals-staff.md#invite)).

- **Neue Vorlage:** Name, **Kategorie** (Mieter, Kontakt, Handwerkerauftrag, Mieterhöhung, Allgemein, Rundschreiben), Betreff und Text. Rundschreiben-Vorlagen dienen den [Rundschreiben](circulars.md) und kennen nur die Platzhalter der Liegenschaft, der Organisation und des Rundschreibens.
- Text: Eine Leerzeile beginnt einen neuen Absatz, `**Text**` ist fett, Platzhalter stehen in doppelten geschweiften Klammern. Ein Klick auf einen Platzhalter der Kategorie fügt ihn ein. Der Editor schlägt die Platzhalter vor, sobald Sie `{{` tippen, und markiert Fehler schon beim Tippen – siehe [Der Vorlageneditor](templates.md#editor).
- Mitgelieferte Vorlagen lassen sich ändern und **Zurücksetzen**, aber nicht löschen – deaktivieren Sie sie stattdessen (**Für neue Briefe anbieten**).
- Briefkopf, Anschriftfeld und Fußzeile kommen aus dem [Briefbild](templates.md#layout) Ihrer Organisation.

![Vorlage](letters-template.png)

<!-- decisions 59, 60; ADR-015 -->

## Platzhalter {#placeholders}

Jede Kategorie bietet eigene Platzhalter; eine Vorlage mit einem Platzhalter, den ihre Kategorie nicht anbietet, lässt sich nicht speichern.

Eine Zeile der Form `Bezeichnung: {{platzhalter}}` – etwa `**Kostenrahmen:** {{ticket.costLimit}}` – entfällt, wenn ihre Platzhalter keinen Wert haben. Alle anderen Zeilen bleiben; ein Platzhalter ohne Wert ist dann im Brief leer und wird in der Vorschau aufgeführt.

**Für jede Vorlage**

| Platzhalter                | Bedeutung                                                                |
| -------------------------- | ------------------------------------------------------------------------ |
| `{{organization.name}}`    | Name der Organisation (Absender)                                         |
| `{{date.today}}`           | Heutiges Datum                                                           |
| `{{recipient.name}}`       | Name(n) des Empfängers                                                   |
| `{{recipient.salutation}}` | Anrede, z. B. „Sehr geehrte Frau Schulz,“ oder „Guten Tag Kim Beispiel,“ |
| `{{recipient.address}}`    | Anschrift des Empfängers                                                 |

**Mieter und Mieterhöhungen**

| Platzhalter            | Bedeutung                       |
| ---------------------- | ------------------------------- |
| `{{lease.reference}}`  | Mietvertragsnummer (M-000001)   |
| `{{lease.startDate}}`  | Mietbeginn                      |
| `{{lease.endDate}}`    | Mietende                        |
| `{{lease.moveInDate}}` | Einzugsdatum (sonst Mietbeginn) |
| `{{lease.baseRent}}`   | Aktuelle Nettokaltmiete         |
| `{{tenant.names}}`     | Namen der aktuellen Mieter      |
| `{{property.name}}`    | Name der Liegenschaft           |
| `{{property.address}}` | Anschrift der Liegenschaft      |
| `{{unit.names}}`       | Mietobjekte des Vertrags        |

**Kontakte und Handwerkeraufträge**

| Platzhalter              | Bedeutung              |
| ------------------------ | ---------------------- |
| `{{contact.name}}`       | Name des Kontakts      |
| `{{contact.salutation}}` | Anrede des Kontakts    |
| `{{contact.address}}`    | Anschrift des Kontakts |

**Handwerkeraufträge**

| Platzhalter              | Bedeutung                       |
| ------------------------ | ------------------------------- |
| `{{ticket.reference}}`   | Ticketnummer (T-000001)         |
| `{{ticket.title}}`       | Titel der Schadensmeldung       |
| `{{ticket.description}}` | Beschreibung des Schadens       |
| `{{ticket.place}}`       | Gebäude, Mietobjekt und Bauteil |
| `{{ticket.costLimit}}`   | Kostenrahmen                    |
| `{{ticket.reportedAt}}`  | Datum der Meldung               |

**Mieterhöhungen**

| Platzhalter                    | Bedeutung                        |
| ------------------------------ | -------------------------------- |
| `{{increase.currentRent}}`     | Bisherige Nettokaltmiete         |
| `{{increase.newRent}}`         | Neue Nettokaltmiete              |
| `{{increase.difference}}`      | Erhöhung in Euro                 |
| `{{increase.effectiveDate}}`   | Wirksam ab                       |
| `{{increase.consentDeadline}}` | Zustimmungsfrist                 |
| `{{increase.justification}}`   | Begründung                       |
| `{{increase.indexOldMonth}}`   | Monat des alten Index            |
| `{{increase.indexOldValue}}`   | Alter Indexwert                  |
| `{{increase.indexNewMonth}}`   | Monat des neuen Index            |
| `{{increase.indexNewValue}}`   | Neuer Indexwert                  |
| `{{increase.indexChange}}`     | Veränderung des Index in Prozent |

**Kautionsabrechnung**

| Platzhalter                   | Bedeutung                                                    |
| ----------------------------- | ------------------------------------------------------------ |
| `{{deposit.balance}}`         | Kaution einschließlich Zinsen                                |
| `{{deposit.deductions}}`      | Die Abzüge, je einer pro Zeile                               |
| `{{deposit.retention}}`       | Einbehalt für die ausstehende Nebenkostenabrechnung          |
| `{{deposit.retentionReason}}` | Grund des Einbehalts, in Klammern                            |
| `{{deposit.retentionNote}}`   | Satz, dass der Einbehalt später abgerechnet wird (leer ohne) |
| `{{deposit.payout}}`          | Auszahlungsbetrag                                            |
| `{{deposit.iban}}`            | Konto der Auszahlung                                         |
| `{{deposit.legal}}`           | „ (§ 551 BGB)“ für Liegenschaften in Deutschland             |
| `{{deposit.backPayment}}`     | Mit dem Einbehalt verrechnete Nachzahlung                    |

**Mieter, Kontakte und Mieterhöhungen**

| Platzhalter             | Bedeutung                                                                    |
| ----------------------- | ---------------------------------------------------------------------------- |
| `{{portal.accessCode}}` | Zugangscode für das Portal (wird beim Schreiben erzeugt, 90 Tage gültig)     |
| `{{portal.url}}`        | Adresse, unter der der Zugangscode eingegeben wird (Registrierung im Portal) |

**Rundschreiben** (von den allgemeinen nur `{{organization.name}}` und `{{date.today}}`)

| Platzhalter            | Bedeutung                                  |
| ---------------------- | ------------------------------------------ |
| `{{property.name}}`    | Name der Liegenschaft                      |
| `{{property.address}}` | Anschrift der Liegenschaft                 |
| `{{circular.date}}`    | Im Rundschreiben eingetragenes Datum       |
| `{{circular.from}}`    | Beginn, z. B. 08:00                        |
| `{{circular.to}}`      | Ende, z. B. 12:00                          |
| `{{circular.place}}`   | Ort, z. B. der Treffpunkt für die Ablesung |

## Gut zu wissen {#good-to-know}

- Briefe werden in der Korrespondenzsprache des Empfängers geschrieben; **Deutsch** und **Englisch** oben im Dialog wechseln die Sprache, englische Briefe können die deutsche Fassung enthalten. Siehe [Sprachen](templates.md#languages).
- Kündigungen und andere Erklärungen, die die Schriftform brauchen, werden nicht per E-Mail angeboten.
- Mieterhöhungsschreiben übernehmen ihre Zahlen aus der vorbereiteten Erhöhung.

<!-- requirement 019, decision 33 -->

## Verwandte Kapitel {#related}

- [Touren der Seiten](getting-started.md#page-tours) – in der Hilfe unter **Touren der Seiten**: diese Seite in wenigen Schritten
- [Kommunikation: Notizen und Verlauf](communication.md)
- [Vorlagen](templates.md)
- [Dokumente ans Portal senden](documents.md#dispatch)
- [Mietanpassungen](rent-adjustments.md)
- [Tickets](tickets.md#order)
- [Rundschreiben](circulars.md)
