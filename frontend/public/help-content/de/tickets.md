# Tickets

Ein Ticket begleitet einen Schaden oder eine Reparatur von der Meldung bis zur Handwerkerrechnung: wer was gemeldet hat, welchen Status es hat, wer daran arbeitet, welcher Handwerker mit welchem Kostenrahmen beauftragt wurde und was es gekostet hat.

## Wer darf das? {#permissions}

**Administratoren**, **Objektbetreuer** und **Sachbearbeiter** erfassen und ändern Tickets und beauftragen Handwerker; alle anderen lesen sie.

<!-- decision 52, requirement 022 -->

## Die Liste der Tickets {#list}

**Anliegen** › **Tickets** im Menü listet die Tickets – offene zuerst, nach Priorität und Alter. Filtern Sie nach Status, Priorität, Liegenschaft und **Zuständig** (**Ich**, **Nicht zugewiesen** oder ein Benutzer) – die Liste beginnt mit den offenen Tickets; suchen Sie nach Nummer, Titel oder Beschreibung; sortieren Sie nach Nummer, Priorität oder Meldedatum. Ein Klick auf eine Zeile öffnet das Ticket. Der zuständige Benutzer steht mit seinem Profilbild da, in der Liste und auf der Ticketseite. <!-- requirement 221 -->

![Tickets](tickets-list.png)

## Das Board {#board}

**Board** oben rechts zeigt die Tickets in den Spalten **Neu**, **In Bearbeitung**, **Wartet** und **Erledigt (30 Tage)**; stornierte Tickets stehen nicht darauf. Verschieben Sie eine Karte durch Ziehen oder über ihr Menü **⋮** › **Verschieben nach …**:

- Ein Ticket geht nie zurück nach **Neu**, und ein erledigtes Ticket kann nur nach **In Bearbeitung** verschoben (wieder geöffnet) werden; die anderen Spalten werden nicht angeboten.
- Ein Verschieben ist ein Statuswechsel wie auf der Ticketseite: Der meldende Mieter wird im Portal informiert.
- Priorität, Liegenschaft, **Zuständig** und Suche gelten auch für das Board; ein Klick auf den Titel öffnet das Ticket.

![Das Ticket-Board](tickets-board.png)

<!-- requirement 094, decision 269 -->

## Einen Schaden melden {#create}

**Schaden melden**: Wählen Sie die Liegenschaft und auf Wunsch Gebäude, Einheit oder Bauteil; geben Sie Titel, Beschreibung, **Priorität** (niedrig, normal, hoch, dringend), wer gemeldet hat und wann ein. Fotos kommen als Dokumente zum Ticket. Das Ticket bekommt eine Nummer wie T-000001.

Mieter können Schäden auch im Mieterportal melden; solche Tickets beginnen mit dem Status **Neu** und sind als „Im Portal gemeldet“ gekennzeichnet.

<!-- decisions 57, 93 -->

## Aus einem Brief {#from-document}

Eine Mängelanzeige oder ein Angebot, das als Brief, Scan oder E-Mail-Anhang kam, wird mit **Neues Ticket** im Menü des Dokuments (oder im Eingang aus Paperless-ngx) zum Ticket. Titel, Liegenschaft, Melder und Beschreibung kommen aus dem Dokument; das Dokument steht beim Ticket. Siehe [Tickets und Rechnungen aus Dokumenten](documents.md#actions).

![Ein Ticket aus einem Dokument](tickets-from-document.png)

## An einem Ticket arbeiten {#detail}

![Ticket](tickets-detail.png)

- **Status ändern:** **Bearbeitung beginnen** (in Bearbeitung), **Warten** (auf Handwerker, Mieter oder Freigabe), **Als erledigt markieren**, **Ticket stornieren**. Erledigte und stornierte Tickets lassen sich wieder öffnen.
- **Kommentieren** fügt eine Notiz zum **Verlauf** des Tickets hinzu, neueste zuerst. Bei Tickets aus dem Portal kann ein Kommentar **Für die meldende Person im Portal sichtbar** sein.
- Wählen Sie eine **zuständige** Kollegin oder einen Kollegen und einen **Handwerker**. **Gewerk des Handwerkers** schränkt die Vorschläge auf Dienstleister dieses Gewerks ein; die Gewerke stehen neben jedem Namen.
- Der **Verlauf** hält jeden Schritt mit Person und Zeit fest; **Historie** unter dem Titel zeigt die Änderungen an den Daten des Tickets.
- Nacharbeiten sind [Aufgaben](tasks.md) des Tickets.
- **Prozesse** unter den Daten führt eine Checkliste wie „Reparatur“ am Ticket, siehe [Prozesse](processes.md).
- **Bildergruppen** der Liegenschaft oder Einheit, die mit dem Ticket verknüpft sind – zum Beispiel die Vorher- und Nachher-Bilder der Reparatur –, stehen auf der Seite des Tickets; siehe [Bildergruppen](properties.md#picture-groups).
- **Dokumente** am Ende der Seite enthält die Fotos und Dateien des Tickets, zum Beispiel das Foto des Schadens, das der Mieter gemacht hat.

  ![Das Foto des Schadens in den Dokumenten eines Tickets](tickets-photo.png)

<!-- decision 56 -->

## Einen Handwerker beauftragen {#order}

**Handwerker beauftragen** erfasst den Auftrag mit Zugang und Ansprechpartner vor Ort und einem freiwilligen **Kostenrahmen** (höchstens 10 Stellen vor dem Komma). Das Auftragsschreiben entsteht aus der Vorlage „Handwerkerauftrag“ und lässt sich drucken oder per E-Mail senden; ohne Kostenrahmen entfällt diese Zeile.

Unter den drei Punkten (**Weitere Aktionen**) finden Sie **Auftragsschreiben**, **Termin planen** und **Termine anbieten**: **Termin planen** legt einen [Termin](calendar.md#create) mit dem Handwerker an, **Termine anbieten** lässt den Mieter einen von mehreren Terminen im Portal wählen ([Termine anbieten](calendar.md#offer)).

## Handwerkerlink {#contractor-link}

Statt zu telefonieren, erhält der Handwerker einen persönlichen Link zum Auftrag und arbeitet ohne Konto darüber.

1. Beauftragen Sie den Handwerker (siehe oben) und wählen Sie dann unter **Handwerkerlink** am Ticket **Link senden**. Der Auftrag mit seinem Link geht per E-Mail an den Handwerker; ohne E-Mail-Adresse senden Sie ihn mit **Link kopieren** selbst.
2. Auf der Seite des Links sieht der Handwerker Adresse, Einheit, Beschreibung, Fotos, den Hinweis und den Kostenrahmen und kann **Auftrag annehmen** oder mit Grund **Ablehnen**.
3. Der Handwerker schlägt bis zu drei Termine vor. **Bestätigen** Sie einen: Er wird ein [Termin](calendar.md#create) des Tickets, und Handwerker und meldender Mieter erhalten eine Einladung per E-Mail.
4. Nachrichten gehen in beide Richtungen: Die des Handwerkers erscheinen unter **Nachrichten** und im Verlauf; Ihre gehen per E-Mail an den Handwerker.
5. **Erledigt melden** mit Notiz und bis zu zehn Fotos setzt das Ticket auf **Wartet**; der meldende Mieter sieht das im Portal und kann mit **Nicht erledigt** antworten, dann ist das Ticket wieder in Bearbeitung. Sie schließen das Ticket.
6. **Rechnung hochladen** legt die Rechnung (PDF oder E-Rechnung) am Ticket ab und erstellt eine Aufgabe, sie zu erfassen. Eine E-Rechnung wird mit **Als Rechnung erfassen** im Menü des Dokuments gelesen, siehe [E-Rechnungen](bills.md#e-invoices).

![Die Seite des Handwerkers auf dem Telefon](tickets-contractor-page.png)

Jede Aktion des Handwerkers benachrichtigt Sie (die zuständige Person, sonst die Verantwortlichen). **Link erneuern** ersetzt den Link – der alte funktioniert nicht mehr.

**Kontaktdaten des Mieters:** Der Handwerker sieht Name und Telefon des meldenden Mieters nur, wenn der Mieter in der Schadensmeldung „Mein Name und meine Telefonnummer dürfen an den Handwerker weitergegeben werden“ angehakt hat oder wenn Sie **Name und Telefon des Melders an den Handwerker weitergeben** einschalten. Sonst ist die Verwaltung der Kontakt.

<!-- requirement 184, decisions 527–530 -->

## Handwerkerrechnung {#bill}

Erfassen Sie die Rechnung des Handwerkers als Rechnung und verknüpfen Sie sie mit dem Ticket (**Rechnung erfassen** beim Ticket). Das Ticket zeigt die verknüpften Rechnungen und ihre Summe.

<!-- decision 58 -->

## Gut zu wissen {#good-to-know}

- Tickets archivierter Liegenschaften lassen sich nicht ändern.
- Beschreibungen und Kommentare können personenbezogene Daten enthalten; sie erscheinen nie in Protokolldateien.
- Die Mängel eines Auszugsprotokolls lassen sich mit einem Klick zu Tickets machen.
- Ein Handwerkerlink gilt bis 30 Tage nach Erledigung des Tickets; ein storniertes Ticket beendet ihn sofort. Ein weitergegebener Link öffnet bis dahin diesen einen Auftrag. Beauftragen Sie einen anderen Handwerker, funktioniert der Link des bisherigen nicht mehr.

<!-- requirement 018, requirement 020 -->

- **Benachrichtigungen:** Eine neue Schadensmeldung aus dem Portal erreicht den Verantwortlichen der Liegenschaft (sonst alle, die Aufgaben bearbeiten); Antworten erreichen den Bearbeiter des Tickets. Siehe [Benachrichtigungen](notifications.md#occasions).

## Verwandte Kapitel {#related}

- [Touren der Seiten](getting-started.md#page-tours) – in der Hilfe unter **Touren der Seiten**: diese Seite in wenigen Schritten
- [Rechnungen](bills.md)
- [Briefe und E-Mails](letters.md)
