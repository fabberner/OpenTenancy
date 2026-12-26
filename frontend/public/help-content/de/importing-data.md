# Daten importieren

Bestände aus einem anderen Programm oder aus Excel übernehmen Sie auf drei Wegen: eine **ganze Liegenschaft** mit Eigentümern, Mietern, Verträgen, Zählern und Konten aus einer Arbeitsmappe, nur **Liegenschaften und Einheiten** aus einer Tabelle, oder **Kontakte**. Dieses Kapitel beschreibt die Arbeitsmappe Spalte für Spalte.

## Wer darf das? {#permissions}

**Administratoren**, **Objektbetreuer** und **Sachbearbeiter**. Zeilen des Blatts **Bankkonten** werden nur für Benutzer importiert, die auch die Bankkonten der Organisation verwalten dürfen (Administratoren, Buchhaltung); für andere nennt die Prüfung sie als nicht importiert.

<!-- requirement 156 -->

## Eine ganze Liegenschaft importieren {#workbook}

1. Öffnen Sie **Liegenschaften** und klicken Sie auf **Ganze Liegenschaft importieren**.
2. **Leere Arbeitsmappe herunterladen** lädt eine Excel-Datei mit einem Blatt je Bereich, je einer Beispielzeile und dem Blatt **Anleitung**.
3. Tragen Sie Ihre Daten ein; die Beispielzeilen können Sie überschreiben oder löschen.
4. Laden Sie die Datei hoch. Die **Prüfung** zeigt, was angelegt wird, welche vorhandenen Kontakte verwendet werden, mit Blatt und Zeile – zum Beispiel „Eigentümer, Zeile 3: Beispiel, Anna“ unter **Vorhandene Kontakte verwendet** –, und listet Zeilen mit Problemen mit Blatt, Zeile und Spalte.
5. **Importieren** legt alles an; Zeilen mit Problemen werden ausgelassen. Korrigieren Sie sie und laden Sie dieselbe Datei erneut – vorhandene Liegenschaften, Einheiten und Kontakte werden wiedererkannt.

![Die Prüfung einer Arbeitsmappe](importing-data-workbook.png)

Die Blätter werden in dieser Reihenfolge gelesen: **Einheiten**, **Eigentümer**, **Mieter**, **Mietverträge**, **Zähler**, **Bankkonten**. Die späteren Blätter verweisen auf die Namen aus dem Blatt **Einheiten**. Jede Zeile wird mit denselben Regeln geprüft wie das passende Formular. Mietverträge werden als Wohnraummietverträge mit normaler Miete angelegt und gleich aktiviert. Sie können eine Datei auch einfach auf die Anwendung ziehen.

<!-- decisions 410, 411 -->

## Die Blätter und Spalten {#columns}

Spaltentitel dürfen deutsch oder englisch sein; Groß- und Kleinschreibung und Leerzeichen spielen keine Rolle. Datumsangaben wie 01.01.2026 oder 2026-01-01, Beträge wie 1.234,56 oder 1234.56. * = eine der beiden Spalten ist Pflicht.

### Einheiten {#sheet-units}

Das erste Blatt hat die Spalten des [Liegenschaftsimports](properties.md#import): eine Zeile je Einheit mit Liegenschaft und Gebäude.

### Eigentümer {#sheet-owners}

| Spalte                       | Pflicht | Werte und Hinweise                        |
| ---------------------------- | ------- | ----------------------------------------- |
| Liegenschaft                 | ja      | Name wie im Blatt Einheiten               |
| Einheit                      | nein    | leer: Eigentum an der ganzen Liegenschaft |
| Anrede                       | nein    | Herr, Frau, Divers                        |
| Vorname                      | nein    |                                           |
| Nachname                     | *       | Nachname oder Firma                       |
| Firma                        | *       |                                           |
| E-Mail                       | nein    | erkennt vorhandene Kontakte               |
| Telefon                      | nein    |                                           |
| Straße, Hausnummer, PLZ, Ort | nein    | Postanschrift des Eigentümers             |
| Anteil                       | nein    | z. B. 1/2; leer: 1/1                      |
| Eigentümer seit              | nein    | Datum                                     |

### Mieter {#sheet-tenants}

| Spalte   | Pflicht | Werte und Hinweise          |
| -------- | ------- | --------------------------- |
| Anrede   | nein    | Herr, Frau, Divers          |
| Vorname  | nein    |                             |
| Nachname | *       | Nachname oder Firma         |
| Firma    | *       |                             |
| E-Mail   | nein    | erkennt vorhandene Kontakte |
| Telefon  | nein    |                             |

### Mietverträge {#sheet-leases}

| Spalte                    | Pflicht | Werte und Hinweise                                     |
| ------------------------- | ------- | ------------------------------------------------------ |
| Liegenschaft              | ja      |                                                        |
| Einheiten                 | ja      | Namen, mit Komma getrennt                              |
| Mieter                    | ja      | E-Mail oder „Nachname, Vorname“, mehrere mit Semikolon |
| Beginn                    | ja      | Datum                                                  |
| Ende                      | nein    | Datum; leer: unbefristet                               |
| Kaltmiete                 | ja      | Euro je Monat                                          |
| Nebenkosten-Vorauszahlung | nein    | Euro je Monat                                          |
| Heizkosten-Vorauszahlung  | nein    | Euro je Monat                                          |
| Kaution                   | nein    | Betrag (Barkaution)                                    |
| Kündigungsfrist (Monate)  | nein    | leer: 3                                                |
| Personen                  | nein    | für die Nebenkostenabrechnung                          |

### Zähler {#sheet-meters}

| Spalte        | Pflicht | Werte und Hinweise                                                     |
| ------------- | ------- | ---------------------------------------------------------------------- |
| Liegenschaft  | ja      |                                                                        |
| Einheit       | nein    | leer: Zähler des Gebäudes                                              |
| Zählernummer  | ja      |                                                                        |
| Art           | ja      | Wasser, Kaltwasser, Warmwasser, Strom, Gas, Wärme, Heizkostenverteiler |
| Letzter Stand | nein    | Zahl                                                                   |
| Ablesedatum   | nein    | Datum; leer: heute                                                     |

### Bankkonten {#sheet-bank-accounts}

| Spalte       | Pflicht | Werte und Hinweise                                      |
| ------------ | ------- | ------------------------------------------------------- |
| Liegenschaft | ja      |                                                         |
| Bezeichnung  | nein    | leer: die IBAN                                          |
| IBAN         | ja      | ein bekanntes Konto dient dann auch dieser Liegenschaft |
| BIC          | nein    |                                                         |

## Gut zu wissen {#good-to-know}

- Höchstens 5.000 Zeilen und 500 Spalten je Blatt und 10 MB je Datei.
- Ein vorhandener Kontakt wird an der E-Mail-Adresse oder am Namen erkannt und nicht doppelt angelegt. Die Prüfung nennt jeden so gefundenen Kontakt, sodass eine falsche Zuordnung vor dem Import auffällt; ein Kontakt, den dieselbe Arbeitsmappe in einer früheren Zeile anlegt, wird nicht aufgeführt. <!-- requirement 222, decision 640 -->
- Nicht importiert werden offene Posten, Buchungen und WEG-Daten; erfassen Sie Salden zum Stichtag danach.
- Die Datei wird nicht gespeichert und nicht protokolliert.

## Verwandte Kapitel {#related}

- [Liegenschaften](properties.md#import)
- [Kontakte](contacts.md#import)
- [Mietverträge](leases.md)
- [Zähler](meters.md)
