# Prüfplan

Als Vermieter müssen Sie Ihr Gebäude verkehrssicher halten: Rauchwarnmelder, Heizung, Aufzug, Spielplatz, Bäume und vieles mehr werden in festen Abständen geprüft – und im Schadensfall müssen Sie das nachweisen. Der Prüfplan führt alle wiederkehrenden Prüfungen und Wartungen Ihrer Liegenschaften mit Fälligkeit, Ergebnis und Nachweis.

![Der Prüfplan](inspection-plan-list.png)

## Wer darf das? {#permissions}

**Administratoren**, **Objektbetreuer** und **Sachbearbeiter** planen Prüfungen. Alle außer Nur-Lesen erfassen erledigte Prüfungen und beauftragen Dienstleister. Nur-Lesen sieht den Prüfplan. Im Eigentümerportal erscheint der Prüfplan nicht; einzelne Nachweise können Sie wie jedes Dokument freigeben.

<!-- decisions 467, 472 -->

## Der Prüfplan {#plan}

**Instandhaltung** › **Prüfplan** im Hauptmenü zeigt die Prüfungen aller Liegenschaften, der Reiter **Prüfplan** einer Liegenschaft nur ihre – sortiert nach Fälligkeit. Jede Zeile zeigt Ort, Intervall und Grundlage, wer zuständig ist, die letzte Prüfung mit Ergebnis und die nächste Fälligkeit:

- **Überfällig** (rot, mit Warnsymbol): Die Fälligkeit ist überschritten.
- **Bald fällig** (mit Uhr): Die Prüfung liegt innerhalb ihres Vorlaufs.
- **Geplant:** später fällig.
- **ohne Nachweis:** Die letzte Prüfung wurde ohne Dokument erfasst; der Filter **Status** › **Ohne Nachweis** listet diese Prüfungen.

Filtern Sie außerdem nach **Art** – den Arten des Katalogs, **Wartung** (aus den Bauteilen übernommen) und **Eigene Prüfung** – und nach **Verantwortlich** (**Ich** oder ein Benutzer). <!-- requirement 221 -->

**Prüfplan drucken** im Reiter einer Liegenschaft erzeugt den Prüfplan als PDF, zum Beispiel für die Versicherung oder die Eigentümer.

![Der gedruckte Prüfplan](inspection-plan-pdf.png)

**Termin planen** im Menü einer Zeile öffnet einen neuen Termin zur Prüfung mit der Anschrift und ihrem Dienstleister, siehe [Einen Termin anlegen](calendar.md#create).

## Eine Prüfung planen {#create}

![Prüfung aus dem Katalog](inspection-plan-dialog.png)

1. Klicken Sie auf **Prüfung planen**.
2. Wählen Sie unter **Aus dem Katalog** eine vorgeschlagene Prüfung, zum Beispiel „Rauchwarnmelder prüfen“. Name, Intervall und Grundlage werden übernommen und lassen sich ändern. Für eine eigene Prüfung lassen Sie **Eigene Prüfung** stehen.
3. Wählen Sie den **Ort**: die ganze Liegenschaft, ein Gebäude, eine Einheit oder ein [Bauteil](units.md#components).
4. Prüfen Sie **Intervall** und **Vorlauf der Aufgabe** (Standard 30 Tage) und geben Sie die **Letzte Prüfung** ein, wenn Sie sie kennen. Ohne letzte Prüfung ist die Prüfung sofort fällig.
5. Wählen Sie, wer **Zuständig** ist: ein Benutzer, ein [Dienstleister](contacts.md#service-providers) oder ein [Vertrag](service-contracts.md) – dann gilt dessen Dienstleister. **Speichern**.

Der Katalog enthält unter anderem Rauchwarnmelder (jährlich, DIN 14676), Heizungswartung, Feuerstättenschau, Aufzug (Haupt- und Zwischenprüfung, BetrSichV), Spielplatz (DIN EN 1176-7), Baumkontrolle, Legionellenprüfung (alle 3 Jahre, TrinkwV), Feuerlöscher, Rückstausicherung, Dach und Dachrinne, Blitzschutz und Gasleitungen.

<!-- decision 468 -->

## Eine Prüfung erfassen {#complete}

**Prüfung erfassen** (Häkchen in der Zeile) fragt nach dem Datum, dem Ergebnis **In Ordnung** oder **Mängel festgestellt**, einer Notiz und dem **Nachweis**: ein Dokument der Liegenschaft oder **Nachweis hochladen** – die Datei wird als Bescheinigung bei der Liegenschaft abgelegt. Bei Mängeln legt **Neues Ticket für die Mängel** ein [Ticket](tickets.md) an und öffnet es.

Die nächste Fälligkeit folgt aus dem Datum plus Intervall. **Verlauf** im Menü **⋮** zeigt alle Erledigungen mit Nachweis und Ticket.

Ein Schritt schneller: Die [Aufgabe](tasks.md#generated) „Prüfung: …“ erscheint im Vorlauf vor der Fälligkeit bei der zuständigen Person. **Erledigt** an der Aufgabe erfasst die Prüfung mit dem Ergebnis „In Ordnung“, ohne Nachweis.

<!-- decision 469 -->

## Beauftragen {#order}

Ist ein Dienstleister oder Vertrag zuständig, legt **Beauftragen** im Menü **⋮** ein Ticket mit diesem Dienstleister als Handwerker an und öffnet es. Dort schreiben Sie wie gewohnt den [Handwerkerauftrag](tickets.md#order) und erfassen später die Rechnung. Der Auftrag steht im Verlauf der Prüfung.

**Mieter informieren** im selben Menü bereitet ein [Rundschreiben](circulars.md#create) mit Fälligkeit und Ort vor – für den Schornsteinfeger oder die Heizungswartung mit eigener Vorlage.

<!-- decisions 471, 493 -->

## Objektbegehung {#site-inspection}

Der Katalog enthält die **Objektbegehung** (Vorschlag: alle 6 Monate): Ihren eigenen Rundgang durch das Gebäude. **Begehung starten** im Menü **⋮** startet die Begehung auf dem Telefon oder Tablet; ihr Abschluss erledigt die Prüfung mit dem Ergebnis und dem Protokoll als Nachweis. Siehe [Objektbegehung](site-inspection.md).

<!-- decision 498 -->

## Gut zu wissen {#good-to-know}

- Die Wartungsintervalle, die Bauteile früher hatten, sind zu Prüfungen „Wartung“ des Bauteils geworden; ihre offenen Aufgaben blieben erhalten.
- Eine überfällige Prüfung bleibt fällig, bis sie erfasst ist – ihre Aufgabe schließt sich erst dann.
- Wird ein Bauteil gelöscht, werden seine Prüfungen mit ihrem Verlauf gelöscht; Nachweise bleiben bei der Liegenschaft.
- Eine Prüfung kann nicht in der Zukunft erfasst werden.

<!-- requirement 175 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

Die Verkehrssicherungspflicht folgt aus § 823 BGB: Wer ein Gebäude bereitstellt, muss zumutbare Vorkehrungen gegen Gefahren treffen und sie im Streitfall nachweisen. Welche Prüfungen in welchem Abstand nötig sind, hängt vom Bundesland, von der Anlage und vom Hersteller ab. Die Intervalle und Grundlagen des Katalogs sind Vorschläge und **keine Rechtsberatung**.

## Verwandte Kapitel {#related}

- [Bauteile](units.md#components)
- [Aufgaben](tasks.md#generated)
- [Verträge](service-contracts.md)
- [Tickets](tickets.md)
- [Rundschreiben](circulars.md)
- [Objektbegehung](site-inspection.md)
