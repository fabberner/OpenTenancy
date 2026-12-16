# Liegenschaften und Gebäude

Eine Liegenschaft ist ein Grundstück mit einem oder mehreren Gebäuden – ein Einfamilienhaus, ein Mehrfamilienhaus oder eine ganze Wohnanlage. Alles andere hängt daran: Einheiten, Eigentümer, Mietverträge, Zähler, Rechnungen und Nebenkostenabrechnungen.

## Wer darf das? {#permissions}

**Administratoren**, **Objektbetreuer** und **Sachbearbeiter** legen Liegenschaften, Gebäude und Einheiten an und ändern sie. **Buchhaltung** und **Nur lesen** sehen sie, können sie aber nicht ändern.

<!-- decision 16, requirement 022 -->

## Die Liste der Liegenschaften {#list}

**Liegenschaften** im Menü zeigt alle Liegenschaften als Bildkacheln – am Computer und auf dem Handy: großes Bild, Adresse, Gebäude und Einheiten, die Belegung heute („6 von 7 vermietet“) und die offenen Tickets.

![Liegenschaften als Bildkacheln](properties-grid.png)

- Suchen Sie nach Name, Straße, PLZ oder Ort; filtern Sie nach **Art** (Mietobjekt oder Wohnungseigentum (WEG)); sortieren Sie nach Name, Ort oder Anzahl der Einheiten.
- **Meine Liegenschaften** zeigt nur die Liegenschaften, für die Sie zuständig sind.
- **Archivierte anzeigen** zeigt auch Liegenschaften, die Sie nicht mehr verwalten.
- **Liste** (rechts neben den Filtern) zeigt die Liegenschaften als Tabelle mit Adresse und Anzahl der Gebäude und Einheiten; **Bildkacheln** schaltet zurück. Ihr Browser merkt sich die Ansicht.

![Liste der Liegenschaften](properties-list.png)

<!-- requirement 137, decisions 375 and 540 -->

## Eine Liegenschaft anlegen {#create}

1. Klicken Sie auf **Neue Liegenschaft**.
2. Geben Sie den **Namen** (zum Beispiel „Wohnanlage Lindenhof“) und die **Adresse** ein; die Beschreibung ist freiwillig.
3. Wählen Sie bei Bedarf, wer für die Liegenschaft **Zuständig** ist, und die **Kappungsgrenze** für Mieterhöhungen.
4. Klicken Sie auf **Speichern**.

![Neue Liegenschaft](properties-form.png)

Die Anwendung legt das erste Gebäude mit derselben Adresse automatisch an. Private Vermieter mit einem Haus müssen sich um Gebäude nie kümmern.

<!-- decision 12, requirement 001 -->

## Die Seite der Liegenschaft {#detail}

Die Seite einer Liegenschaft sammelt alles dazu in fünf Bereichen; ein Bereich mit mehreren Teilen zeigt sie darunter als Reiter:

- **Übersicht** – Daten, Bankkonten, Gebäude und Einheiten.
- **Vermietung** – **Mietverträge**.
- **Finanzen** – **Eigentümer und Abrechnung**, **Kosten und Heizung**, **Finanzierung** ([Kredite](loans.md)), **WEG**.
- **Betrieb** – **Zähler und Komponenten**, **Tickets und Aufgaben**, **Verträge** ([Dienstleistungsverträge](service-contracts.md)), **Prüfplan**, **Schlüssel** ([Schlüssel](keys.md)), **Prozesse**.
- **Akte** – **Bilder**, **Dokumente**, **Kommunikation**.

Der offene Reiter steht in der Adresse, Links und Neuladen behalten ihn. Administratoren und Objektbetreuer öffnen die Historie mit **Historie** unter dem Titel, siehe [Historie eines Datensatzes](audit-log.md#history).

![Seite einer Liegenschaft](properties-detail.png)

- **Übersicht:** Stammdaten mit den **Bankkonten**, die für die Liegenschaft verwendet werden (siehe [Bankkonten](payments.md#bank-accounts)), und – bei nur einem Gebäude – die Gebäudedaten (Baujahr, Geschosse, Wohn- und Gewerbefläche, Denkmalschutz), **Gebäude** (bei mehr als einem Gebäude) und **Einheiten** – der Name einer Einheit öffnet ihre eigene Seite, siehe [Die Einheitenseite](units.md#unit-page),
- **Eigentümer und Abrechnung:** Eigentümer und die Eigentümerabrechnung,
- **Kosten und Heizung:** Umlage der Nebenkosten und Heizung,
- **WEG:** die WEG-Gemeinschaft einer Eigentümergemeinschaft,
- **Zähler und Komponenten:** Zähler, Bauteile und Wartung,
- **Prüfplan:** die Prüfungen der Liegenschaft mit Fälligkeiten und Nachweisen, siehe [Prüfplan](inspection-plan.md#plan),
- **Tickets und Aufgaben**, **Mietverträge**, **Dokumente** und **Historie**,
- **Prozesse:** die Prozesse der Liegenschaft und ihrer Mietverträge, Einheiten und Tickets sowie die geplanten jährlichen und halbjährlichen Prozesse, siehe [Prozesse](processes.md#schedules).

Die Abschnitte sind in eigenen Kapiteln beschrieben. Oben finden Sie **Brief an alle Mieter** (ein Serienbrief) und **Bearbeiten**; hinter den drei Punkten (**Weitere Aktionen**) **Termin planen** (mit der Anschrift der Liegenschaft, siehe [Einen Termin anlegen](calendar.md#create)), **Rundschreiben an Mieter**, **Archivieren** und **Löschen**.

## Gebäude {#buildings}

Eine Liegenschaft kann mehrere Gebäude haben, zum Beispiel Vorder- und Hinterhaus oder mehrere Häuser einer Wohnanlage.

- **Gebäude hinzufügen** legt ein weiteres Gebäude an. Ab dann zeigt die Seite den Abschnitt **Gebäude**; bei nur einem Gebäude erscheinen seine Daten als Teil der Liegenschaft.
- Ein Gebäude hat einen eigenen Namen (eindeutig innerhalb der Liegenschaft), auf Wunsch eine eigene Adresse (sonst „Wie Liegenschaft“), Baujahr, Geschosse, Wohn- und Gewerbefläche und die Angabe Denkmalschutz.
- Einheiten gehören immer zu einem Gebäude; bei mehreren Gebäuden wählen Sie das Gebäude beim Anlegen der Einheit.

## Zuständiger Benutzer {#responsible}

Jede Liegenschaft kann eine zuständige Kollegin oder einen zuständigen Kollegen haben. Der Filter **Meine Liegenschaften** zeigt ihnen ihre Liegenschaften, und Aufgaben, die die Anwendung für die Liegenschaft anlegt (Fristen, Wartungen), werden ihnen zugewiesen. Die Zuständigkeit schränkt den Zugriff nicht ein: Alle sehen weiterhin alle Liegenschaften.

<!-- decision 74 -->

## Kappungsgrenze {#capping-limit}

Die Kappungsgrenze begrenzt Mieterhöhungen bis zur ortsüblichen Vergleichsmiete innerhalb von drei Jahren auf 20 % – oder auf 15 %, wo eine Landesverordnung das bestimmt (§ 558 Abs. 3 BGB). Voreingestellt sind 20 %; wählen Sie **15 % (Landesverordnung)**, wenn Ihre Liegenschaft in einem solchen Gebiet liegt. Die Anwendung prüft Erhöhungen auf die Vergleichsmiete gegen diese Grenze.

## Bilder {#pictures}

Der Reiter **Bilder** einer Liegenschaft zeigt Vorschaubilder der Bilder der Liegenschaft und ihrer Einheiten, die neuesten zuerst.

- **Bilder hinzufügen** speichert mehrere Bilder auf einmal – wählen Sie einen **Bildtyp** (zum Beispiel „Außenansicht", „Grundriss" oder „Schaden"), optional eine Einheit und eine **Bildunterschrift** für alle. Auf Smartphones und Tablets öffnet **Foto aufnehmen** die Kamera.
- Bilder sind JPEG-, PNG- oder WebP-Dateien bis 20 MB. Sie werden aufrecht als JPEG gespeichert; der Aufnahmeort und alle anderen Metadaten der Kamera werden entfernt. Pläne als PDF bleiben Dokumente der Kategorie „Plan".
- Filtern Sie nach **Einheit** und mit den Knöpfen über den Bildern nach Bildtyp: **Alle Typen** oder ein Typ, jeweils mit der Zahl seiner Bilder. Ein zweiter Klick auf den gewählten Typ zeigt wieder alle. Die Typen stehen in der Reihenfolge der Auswahlliste „Bildtypen“; Typen, die nicht mehr in der Liste stehen, folgen am Ende.
- Rechts daneben wechseln Sie die Ansicht: **Raster** zeigt alle Bilder, die neuesten zuerst; **Nach Typ** zeigt einen Abschnitt je Bildtyp mit Überschrift und Anzahl. Der Browser merkt sich Ihre Wahl.
- Klicken Sie auf ein Bild, um es groß zu sehen. Die Pfeiltasten oder die Pfeile zeigen das vorherige und nächste Bild in der Reihenfolge der Ansicht. Hier ändern Sie Typ und Bildunterschrift, **Herunterladen** oder **Löschen** es.
- **Titelbild der Liegenschaft** zeigt das Bild in der Liste der Liegenschaften und neben dem Namen der Liegenschaft; **Titelbild von WE 01** zeigt es in der Liste der Einheiten. Ein Stern kennzeichnet Titelbilder.
- Die Bilder einer Einheit zeigen auch die Fotos ihrer Übergabeprotokolle (Typ „Zustand") und ihrer Tickets (Typ „Schaden") mit einem Link dorthin; geändert werden sie dort.

![Bilder einer Liegenschaft](properties-pictures.png)

![Bilder nach Typ gruppiert](properties-pictures-by-type.png)

Nur wer Stammdaten ändern darf, fügt Bilder hinzu, ändert und löscht sie; alle anderen sehen sie. Eigene Bildtypen legen Sie unter [Auswahllisten](organization-settings.md#selection-lists) fest.

<!-- requirement 049, decision 145 -->

## Bildergruppen {#picture-groups}

Bilder, die zusammengehören – zum Beispiel eine Badsanierung oder der neue Anstrich des Treppenhauses –, fassen Sie in einer **Gruppe** mit Titel, Datum oder Zeitraum und Beschreibung zusammen.

1. Wählen Sie im Reiter **Bilder** die Ansicht **Nach Gruppe** und klicken Sie auf **Neue Gruppe**.
2. Geben Sie **Titel**, **Datum oder Beginn** und bei einem Zeitraum das **Ende** ein; auf Wunsch eine **Einheit** (die Gruppe gehört dann zur Einheit), eine **Beschreibung**, das **Ticket** und die **Rechnungen** der Arbeiten.
3. **Den Eigentümern im Portal zeigen** zeigt die Gruppe mit ihren Bildern den Eigentümern der Liegenschaft oder der Einheit – ohne Ticket und Rechnungen. Mieter sehen Gruppen nie.
4. **Bilder hinzufügen** wählt Bilder für die Gruppe und ihre **Phase**: **Vorher**, **Während**, **Nachher** oder keine. Eine Gruppe einer Einheit nimmt nur Bilder dieser Einheit auf, eine Gruppe der Liegenschaft Bilder der Liegenschaft und aller ihrer Einheiten.
5. Mit einem Bild **Vorher** und einem **Nachher** zeigt **Vergleichen** beide nebeneinander.

![Eine Bildergruppe mit Vorher und Nachher](properties-picture-groups.png)

- Ein Bild gehört zu höchstens einer Gruppe; fügen Sie es einer anderen Gruppe hinzu, wechselt es dorthin. Das Menü **⋮** eines Bildes setzt seine Phase oder nimmt es aus der Gruppe.
- **Ohne Gruppe** listet die eigenen Bilder der Liegenschaft, die in keiner Gruppe sind. Fotos von Übergabeprotokollen und Tickets lassen sich nicht gruppieren; verknüpfen Sie stattdessen das Ticket.
- Eine mit einem Ticket verknüpfte Gruppe zeigt auch die Fotos des Tickets unter **Aus dem Ticket**; sie bleiben beim Ticket und lassen sich der Gruppe nicht hinzufügen. <!-- requirement 095 -->
- Wird eine Gruppe gelöscht, bleiben ihre Bilder, ohne Gruppe und Phase.
- Die Ticketseite und die Rechnung zeigen die mit ihnen verknüpften Gruppen.

<!-- requirement 095, decisions 270, 281 -->

## Hausordnung {#house-rules}

Auf der Seite der Liegenschaft, Reiter **Dokumente**, Abschnitt **Hausordnung**, erstellen Sie die Hausordnung aus einem Muster mit den Angaben der Liegenschaft.

1. **Hausordnung erstellen** (später **Neue Fassung**) öffnet den Assistenten, vorausgefüllt mit der letzten Fassung oder mit Voreinstellungen.
2. **Schritt 1 – Angaben:** Tragen Sie die Angaben je Thema ein: **Ruhezeiten** (Nachtruhe, auf Wunsch Mittagsruhe), **Reinigung und Winterdienst**, **Müll**, **Waschen und Trocknen**, **Balkon und Grillen**, **Spielen, Fahrräder, Parken und Türen**, **Ansprechpartner** (Hausmeister, Notdienste) und **Eigene Ergänzungen**. Leere Felder lassen ihren Satz weg. **Weiter: Text bearbeiten** schreibt daraus einen Mustertext.
3. **Schritt 2 – Text bearbeiten:** Der Text steht in Abschnitten mit **Überschrift** und **Text**. Ändern Sie, was Sie möchten; **Abschnitt hinzufügen**, die Pfeile und **Abschnitt löschen** ergänzen, verschieben und entfernen Abschnitte. Eine Leerzeile beginnt einen neuen Absatz, eine Zeile mit „- “ am Anfang wird ein Aufzählungspunkt.
4. **Vorschau (PDF)** zeigt das Dokument, **Speichern** legt es als neue Fassung ab, gültig ab dem gewählten Tag.

![Schritt 1: die Angaben der Hausordnung](properties-house-rules-form.png)

![Schritt 2: der Text der Hausordnung](properties-house-rules-text.png)

![Die Hausordnung als PDF](properties-house-rules-pdf.png)

### Eine Fassung überarbeiten {#house-rules-revise}

Um eine bestehende Hausordnung zu ändern, klicken Sie in der Liste der Fassungen auf den Stift **Als neue Fassung überarbeiten**. Der Text dieser Fassung öffnet sich in Schritt 2; nach dem Speichern ist er die neue aktuelle Fassung, die bisherige bleibt als frühere Fassung erhalten. Mit **Zurück zu den Angaben** schreiben Sie den Text neu aus den Angaben – Ihre Änderungen am Text gehen dabei verloren, deshalb fragt OpenTenancy vorher nach.

<!-- requirement 173, decisions 463–466 -->

### Gut zu wissen {#house-rules-good-to-know}

- Die Hausordnung wird als PDF in der Sprache der Organisation bei der Liegenschaft gespeichert (Dokumentkategorie **Hausordnung**). Die **aktuelle Fassung** sehen alle Mieter der Liegenschaft im Portal unter **Dokumente**; frühere Fassungen bleiben als Dokumente erhalten, im Portal erscheinen sie nicht.
- Der [Mietvertragsassistent](leases.md#contract) wählt die aktuelle Hausordnung als Anlage vor. Bestehende Mietverträge ändern sich durch eine neue Fassung nicht.
- Nur die neueste Fassung lässt sich löschen; dann ist die vorherige wieder die aktuelle.
- Eine hochgeladene PDF der Kategorie **Hausordnung** können Sie weiter verwenden; sie wird ebenfalls als Anlage angeboten.
- Erstellen dürfen Benutzer, die Stammdaten ändern und Schreiben verfassen dürfen (**Administratoren**, **Objektbetreuer**, **Sachbearbeiter**). Die Vorlage **Hausordnung** ändern Administratoren unter [Vorlagen](templates.md#documents).

**Muster – keine Rechtsberatung.** Der Hinweis steht im Assistenten, nicht im PDF: Sobald Sie den Text überarbeitet haben, ist es Ihre Hausordnung. Der Mustertext folgt der üblichen Praxis: keine pauschalen Verbote von Besuch oder Haustieren, Ruhezeiten als Empfehlung mit Verweis auf die örtlichen Vorschriften, Pflichten wie Reinigung oder Winterdienst nur, wenn der Mietvertrag sie vorsieht. Eine Hausordnung bindet Mieter nur als Teil des Mietvertrags oder im Rahmen der Befugnis des Vermieters, Regeln für das Zusammenleben aufzustellen. Für Österreich und die Schweiz weist der Assistent darauf hin, dass der Text nicht rechtlich geprüft ist.

<!-- decisions 248, 463; requirements 079, 173 -->

## Liegenschaften importieren {#import}

Liegenschaften, Gebäude und Einheiten lassen sich aus einer CSV- oder Excel-Datei übernehmen, zum Beispiel aus einem anderen Programm oder einer Tabelle. Administratoren und Objektbetreuer importieren.

1. Klicken Sie in der Liste der Liegenschaften auf **Importieren**.
2. Wenn Sie neu beginnen, laden Sie **Vorlage (Excel)** oder **Vorlage (CSV)** herunter: alle Spalten mit Beispielzeilen; die Excel-Vorlage erklärt jede Spalte auf dem Blatt „Hilfe“.
3. Wählen Sie Ihre Datei. Sie hat **eine Zeile pro Einheit** mit deren Liegenschaft und Gebäude.
4. Prüfen Sie die Zuordnung der Spalten; die deutschen und englischen Spaltentitel der Vorlage und viele übliche Titel („Objekt“, „PLZ“, „Wohnung“, „Wohnfläche“ …) werden erkannt. **Liegenschaft**, **Einheit** und **Art** sind Pflicht.
5. **Prüfen** listet jede Zeile: **Wird angelegt**, **Vorhanden – übersprungen** oder **Ungültig** mit dem Grund, darüber wie viele Liegenschaften, Gebäude und Einheiten neu sind. **Ungültige Zeilen (CSV)** lädt sie mit dem Grund herunter, um sie zu korrigieren und erneut zu importieren.
6. **Importieren** legt alles in einem Schritt an – oder nichts, wenn ein Fehler auftritt.

![Die Prüfung eines Imports](properties-import.png)

| Spalte                                                                       | Pflicht                                         | Werte                                                                                   |
| ---------------------------------------------------------------------------- | ----------------------------------------------- | --------------------------------------------------------------------------------------- |
| Liegenschaft, Straße, Hausnummer, PLZ, Ort                                   | Name immer; die Adresse für neue Liegenschaften | wie im Formular                                                                         |
| Land                                                                         | nein                                            | DE (Standard), AT, CH oder der Name des Landes                                          |
| Gebäude                                                                      | nein                                            | leer: das erste Gebäude, benannt wie die Liegenschaft                                   |
| Baujahr, Denkmalschutz, Wohnfläche Gebäude, Gewerbefläche Gebäude, Geschosse | nein                                            | wie im Gebäudeformular                                                                  |
| Einheit, Art                                                                 | ja                                              | Art: Wohnung, Gewerbe, Stellplatz, Garage, Keller, Sonstiges (deutsch oder englisch)    |
| Lage, Fläche, Beheizte Fläche, Zimmer, Bäder, Balkone, …                     | Fläche bei Wohnungen und Gewerbe                | Zahlen mit Komma oder Punkt; Zimmer in halben Schritten; ja/nein auch als „x“, „1“, „0“ |

- **Vorhandenes wird nie geändert:** Eine Liegenschaft mit gleichem Namen oder gleicher Straße, Hausnummer und PLZ gilt als vorhanden, ebenso ein Gebäude mit gleichem Namen darin und eine Einheit mit gleichem Namen in ihrem Gebäude. Neue Gebäude und Einheiten kommen zu einer vorhandenen Liegenschaft hinzu; Einheiten einer archivierten Liegenschaft werden abgelehnt.
- Zeilen derselben Liegenschaft müssen dieselbe Adresse haben; eine abweichende Zeile ist ungültig.
- Höchstens 5.000 Zeilen und 10 MB; CSV in UTF-8 oder Windows-1252 mit „;“ oder „,“. Die Datei wird nicht gespeichert.
- Mietverträge, Eigentümer, Zähler und Bankkonten übernimmt **Ganze Liegenschaft importieren** mit einer Arbeitsmappe (siehe [Daten importieren](importing-data.md#workbook)); WEG-Anteile erfassen Sie danach. <!-- requirement 156 -->

<!-- requirement 096, decisions 271, 282-284 -->

## Archivieren und Löschen {#archive}

- **Archivieren** Sie eine Liegenschaft, die Sie nicht mehr verwalten. Sie verschwindet aus der Liste (Filter **Archivierte anzeigen**) und ist samt Gebäuden, Einheiten und Eigentümern schreibgeschützt. **Wiederherstellen** macht sie wieder bearbeitbar.
- **Löschen** ist nur möglich, solange die Liegenschaft keine Einheiten und keine Dokumente hat; die Gebäude werden mitgelöscht. Eine Liegenschaft mit Einheiten kann nur archiviert werden.
- Ein Gebäude kann nur gelöscht werden, wenn es keine Einheiten hat und nicht das letzte Gebäude der Liegenschaft ist.

<!-- requirement 001, requirement 002, requirement 005 -->

## Gut zu wissen {#good-to-know}

- Adressen in Deutschland brauchen eine fünfstellige PLZ; für andere Länder wählen Sie das Land, dann ist jede Postleitzahl zulässig.
- Das Land der Liegenschaft bestimmt ihre [Rechtsordnung](jurisdictions.md): Für Liegenschaften außerhalb Deutschlands sind die deutschen Automatiken abgeschaltet, und das Feld **Kappungsgrenze** entfällt.
- Hat eine Kollegin die Liegenschaft geändert, während Sie sie bearbeitet haben, erscheint beim Speichern „Der Datensatz wurde inzwischen von jemand anderem geändert“ – laden Sie neu und nehmen Sie Ihre Änderung erneut vor.
- Archivierte Liegenschaften behalten alle Daten, zum Beispiel für spätere Fragen zu alten Nebenkostenabrechnungen.

<!-- decision 14, ADR-013 -->

## Verwandte Kapitel {#related}

- [Touren der Seiten](getting-started.md#page-tours) – in der Hilfe unter **Touren der Seiten**: diese Seite in wenigen Schritten
- [Kommunikation: Notizen und Verlauf](communication.md)
- [Einheiten und Bauteile](units.md)
- [Eigentümer](ownership.md)
- [Kredite](loans.md)
- [Prüfplan](inspection-plan.md)
- [Dokumente](documents.md)
