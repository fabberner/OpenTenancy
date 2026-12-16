# Auswertungen

**Auswertungen** zeigen, wie sich Ihre Liegenschaften entwickeln: Leerstand und Mieterwechsel, Mieten und Rückstände, Betriebs-, Heiz- und Reparaturkosten, Einnahmen und Ausgaben. Jedes Diagramm lässt sich als Tabelle zeigen und als Bild herunterladen.

![Auswertungen](reports-letting.png)

## Wer darf das? {#permissions}

Alle Mitarbeitenden sehen die Reiter **Vermietung**, **Mieten und Rückstände** und **Kosten**. Den Reiter **Finanzen** – Einnahmen, Ausgaben sowie Zinsen und Tilgung der [Kredite](loans.md) – sehen Administratoren, Verwalter, Buchhaltung und Nur-Lesen; Sachbearbeiter sehen keine Finanzierungsdaten.

<!-- decisions 224, 236 -->

## Filter und Zeitraum {#filter}

Die Filterleiste gilt für alle Reiter und steht in der Adresse – Sie können eine Auswertung als Lesezeichen speichern oder weitergeben:

- **Liegenschaft** und **Eigentümer**: nur die Einheiten dieser Liegenschaft oder dieses Eigentümers im Zeitraum. Ein Klick auf den Chip öffnet die Auswahl, × hebt den Filter auf.
- **Zeitraum**: **Dieses Jahr**, **Letztes Jahr**, **Letzte 24 Monate** oder **Eigener Zeitraum** mit Von- und Bis-Monat. Mit **Standardzeitraum** zeigen Monatsauswertungen die letzten 24 Monate (Leerstand) oder 12 Monate (Mieten, Finanzen), Jahresauswertungen die letzten fünf Kalenderjahre.
- **Vergleich**: **Keiner**, **1 Jahr früher**, **2 Jahre früher** oder **3 Jahre früher**. Die Monatsdiagramme zeigen dann dieselben Monate jedes früheren Jahres als gestrichelte Linie, beschriftet mit dem Jahr: **Leerstand im Verlauf** (Leerstandsquote und entgangene Kaltmiete), **Soll und Ist** (die pünktlich und verspätet eingegangene Miete) und in der Monatsansicht **Einnahmen und Ausgaben** (das Ergebnis). Unter den Kennzahlen dieser Diagramme steht der Wert des ersten früheren Jahres, zum Beispiel „2025: 4,2 %“. **Als Tabelle zeigen** listet die früheren Jahre als weitere Spalten, sodass Sie die Zahlen ablesen und kopieren können.

Oben auf jedem Reiter stehen die wichtigsten Kennzahlen, darunter die Abschnitte als Karten mit einer kurzen Erklärung und dem Export. Neben jedem Diagramm wechselt **Als Tabelle zeigen** zu den Zahlen; der Download-Knopf speichert das Diagramm als PNG. Die Farben sind so gewählt, dass sie auch bei Farbsehschwäche unterscheidbar sind; Zahlungsstände wie „fehlt“ haben eigene Farben und stehen immer mit ihrer Bezeichnung.

<!-- decision 262, requirement 088 -->

## Vermietung {#letting}

- **Kennzahlen**: die Leerstandsquote mit ihrer Veränderung seit Beginn des Zeitraums, die leeren Einheiten mit ihrer Fläche, die entgangene Kaltmiete im Zeitraum und die durchschnittliche Mietdauer.
- **Leerstand im Verlauf**: die Leerstandsquote nach Fläche pro Monat und die entgangene Kaltmiete. Eine Tabelle zeigt die Liegenschaften mit ihrer letzten Quote.
- **Mietdauer und Mieterwechsel**: die durchschnittliche Dauer der laufenden und der beendeten Mietverträge, die Auszüge pro Jahr, die Fluktuation und die durchschnittlichen Leerstandstage bis zur Neuvermietung. Das laufende Jahr ist mit „bisher“ gekennzeichnet.

## Mieten und Rückstände {#rents}

- **Kennzahlen**: die Monatsmiete (warm) der vermieteten Einheiten, die durchschnittliche Kaltmiete pro m², der Anteil der pünktlich bezahlten Miete im Zeitraum und die Rückstände heute.
- **Mietenliste**: pro Mietvertrag Einheiten, Mieter, Fläche, Kaltmiete, Vorauszahlungen, sonstige Mietbestandteile, die Warmmiete gesamt, die Kaltmiete pro m² und die letzte Mietänderung, mit Summen je Liegenschaft. Leere Wohnungen und Gewerbeeinheiten stehen als **leer** in der Liste.
- **Soll und Ist**: pro Monat die Mietsollstellungen nach Stand – **pünktlich bezahlt**, **verspätet bezahlt**, **fehlt**, **noch nicht fehlend** – und eine Tabelle mit einer Zeile pro Mietvertrag und einem Punkt pro Monat.
- **Rückstände**: die fehlenden Beträge nach Alter (bis 30, 31–60, 61–90, über 90 Tage nach Fälligkeit) und die Mietverträge mit ihrem Rückstand; die Namen führen zum Mieterkonto.

![Mieten und Rückstände](reports-rents.png)

## Kosten {#costs}

- **Kennzahlen**: Betriebskosten, Kosten pro m² und Monat, Heizkosten und Reparaturen des letzten abgeschlossenen Jahres, jeweils mit der Veränderung zum Vorjahr.
- **Betriebskostenentwicklung**: Betriebs- und Heizkosten pro Jahr nach [Abrechnungsposition](cost-types.md#positions), oder **Pro m² und Monat** der vermieteten Fläche.
- **Nebenkosten pro vermieteter Einheit**: pro Einheit und Jahr aus den endgültigen Nebenkostenabrechnungen, pro m² und Monat; Einheiten mehr als 30 % über dem Durchschnitt ihrer Liegenschaft sind rot.
- **Heizkostenentwicklung**: Heizkosten pro Jahr mit der Energie der Brennstoffrechnungen und den Kosten pro m².
- **Reparaturkostenentwicklung**: Instandhaltung pro Jahr und Liegenschaft sowie die größten Reparaturrechnungen mit ihrem Ticket.

![Kosten](reports-costs.png)

## Finanzen {#finances}

Oben stehen Einnahmen, Ausgaben, Ergebnis und die offenen Rechnungen des Zeitraums. Darunter Einnahmen und Ausgaben pro Monat oder pro Jahr, nach dem Datum der Zahlung: Kaltmieten, Vorauszahlungen, Nachzahlungen aus Abrechnungen und sonstige Einnahmen gegen die bezahlten Rechnungen nach [Ausgabengruppe](cost-types.md#expense-groups); die drei größten Gruppen haben eine eigene Farbe, die übrigen stehen als **Weitere Ausgaben**. Die Linie zeigt das Ergebnis. Noch nicht bezahlte Rechnungen stehen unter dem Diagramm.

Zinsen und Tilgung der [Kredite](loans.md#plan) erscheinen als Ausgaben am Fälligkeitstag jeder Rate, aufgeteilt nach den Anteilen der Liegenschaften. <!-- requirement 070 -->

## Exportieren {#export}

**Exportieren** neben jedem Abschnitt speichert ihn als **Excel (.xlsx)** oder **CSV** – mit den Filtern der Seite, allen Zeilen, Beträgen als Zahlen und Daten als Datum. Die Excel-Datei beginnt mit Titel, Filtern und dem Tag des Exports; CSV-Dateien verwenden Semikolons und auf Deutsch das Dezimalkomma, damit Excel sie richtig öffnet. Die Listen der [Mietverträge](leases.md#list), [Rechnungen](bills.md#list), [Zahlungen](payments.md) und [offenen Posten](dunning.md#open-items) haben denselben Knopf.

![Export-Menü](reports-export.png)

Exportieren dürfen Administratoren, Verwalter und die Buchhaltung. Jeder Export steht mit Art, Filtern und Zeilenzahl im [Änderungsprotokoll](audit-log.md), nie mit seinem Inhalt. Ein Export hat höchstens 50.000 Zeilen; grenzen Sie für größere den Filter ein.

<!-- decisions 224, 232; requirement 069 -->

## Diagramme auf der Übersicht {#dashboard-charts}

Die [Übersicht](dashboard.md) zeigt den Leerstand der letzten 12 Monate und die Einnahmen und Ausgaben – oder, ohne Zugriff auf Finanzierungsdaten, Soll und Ist der Mieten. Ein Klick auf den Titel öffnet die Auswertung.

## Gut zu wissen {#definitions}

- **Leer** ist eine Wohnung oder Gewerbeeinheit ohne aktivierten Mietvertrag an diesem Tag; Entwürfe zählen nicht. Stellplätze, Garagen und Keller zählen nicht zur Quote. Einheiten einer WEG zählen nur, wenn Sie sie vermieten.
- **Leerstandsquote** eines Monats: leere Fläche × Tage ÷ gesamte Fläche × Tage.
- **Entgangene Kaltmiete**: die Kaltmiete des letzten Mietvertrags der Einheit × leere Tage ÷ Tage des Monats; nie vermietete Einheiten verlieren nichts.
- **Fluktuation**: Auszüge des Jahres ÷ Wohnungen und Gewerbeeinheiten.
- **Pünktlich bezahlt**: spätestens am Fälligkeitstag plus den Tagen der Einstellung **Miete gilt als fehlend nach** im [Mahnwesen](dunning.md#settings) gebucht.
- **Kosten** werden nach dem Leistungszeitraum der Rechnungen aufgeteilt, zum Beispiel eine Rechnung für Juli 2025 bis Juni 2026 je zur Hälfte auf beide Jahre. Einnahmen und Ausgaben zählen am Tag der Zahlung.
- Für alle Monate gilt die aktuelle Fläche einer Einheit.
- Mit Eigentümerfilter zeigen die Auswertungen die Einheiten des Eigentümers mit den vollen Beträgen, nicht nach Eigentumsanteilen aufgeteilt.
- Der **Vergleich** verwendet denselben Filter und dieselben Monate wie der aktuelle Zeitraum, um ganze Jahre verschoben – auch beim Standardzeitraum. Jahresdiagramme zeigen ohnehin mehrere Jahre, Mietliste und Rückstände beschreiben einen Stichtag; sie zeigen keinen Vergleich. Der Vergleich ist nicht Teil des Excel- und CSV-Exports; nutzen Sie stattdessen die Tabellenansicht eines Diagramms.

<!-- decisions 68, 221, 223–234, 609; requirement 068 -->

## Verwandte Kapitel {#related}

- [Übersicht](dashboard.md)
- [Offene Posten und Mahnwesen](dunning.md)
- [Kostenarten](cost-types.md)
- [Nebenkostenabrechnung](utility-statements.md)
- [Kredite](loans.md)
