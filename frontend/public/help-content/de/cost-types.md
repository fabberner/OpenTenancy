# Kostenarten und Umlage

Jede Rechnung gehört zu einer Kostenart – Grundsteuer, Wasser, Müllabfuhr, Hausmeister und so weiter. Die Kostenart bestimmt, ob die Kosten auf Mieter umgelegt werden dürfen und nach welchem Schlüssel sie verteilt werden. Für jede Liegenschaft können Sie andere Schlüssel wählen und festlegen, welche Einheiten teilnehmen.

## Wer darf das? {#permissions}

**Administratoren**, **Objektbetreuer** und **Sachbearbeiter** pflegen die Kostenarten und legen die Umlageregeln und die eigenen Abrechnungspositionen einer Liegenschaft fest. Die Standard-Abrechnungspositionen ändern **Administratoren** und **Buchhalter**. Alle anderen sehen sie.

<!-- decision 35, requirement 022, requirement 074 -->

## Der Katalog der Kostenarten {#catalogue}

**Einstellungen** › **Listen** › **Kostenarten für Nebenkostenabrechnungen** listet den Katalog: die 17 Kostenarten des § 2 der Betriebskostenverordnung (BetrKV) und „sonstige Betriebskosten“. Jede hat einen **Standard-Umlageschlüssel** und die Kennzeichnung **Auf Mieter umlegbar**.

![Kostenarten](cost-types-list.png)

- **Neue Kostenart** ergänzt eine eigene Kostenart, zum Beispiel für eine Leistung, die Ihre Mietverträge gesondert nennen.
- Kostenarten lassen sich umbenennen und deaktivieren. Eine Kostenart, die von Rechnungen verwendet wird, kann nicht gelöscht, nur deaktiviert werden.
- Ob eine Kostenart wirklich umgelegt werden darf, hängt von Ihren Mietverträgen ab; die Kennzeichnung ist die Voreinstellung für neue Rechnungen.

<!-- decision 35, decision 7 -->

## Ausgabengruppen {#expense-groups}

Jede Kostenart gehört zu einer **Ausgabengruppe** und hat eine **Steuerliche Einordnung**. Die Gruppe entscheidet, was auf Mieter umgelegt werden kann und wie Auswertungen und Steuerübersicht die Kosten zusammenfassen. Die Chips über der Liste filtern nach Gruppe.

| Ausgabengruppe                  | Mitgelieferte Kostenarten                       | Auf Mieter umlegbar | Steuerliche Einordnung (Voreinstellung)     |
| ------------------------------- | ----------------------------------------------- | ------------------- | ------------------------------------------- |
| **Betriebskosten**              | die Kostenarten des § 2 BetrKV, Rauchwarnmelder | ja                  | Betriebskosten; Grundsteuer; Versicherungen |
| **Heizung und Warmwasser**      | Heizung, Warmwasser, verbundene Anlagen         | ja                  | Betriebskosten                              |
| **Instandhaltung**              | Instandhaltung und Reparaturen                  | nie                 | Erhaltungsaufwand                           |
| **Modernisierung**              | Modernisierung (Herstellungsaufwand)            | nie                 | Herstellungskosten (AfA)                    |
| **Verwaltung**                  | Verwaltungskosten                               | nie                 | Verwaltungskosten                           |
| **Versicherungen**              | Versicherungen (nicht umlagefähig)              | nie                 | Versicherungen                              |
| **Finanzierung und Bank**       | Kontoführung und Bankgebühren                   | nie                 | Geldbeschaffungs- und Kontoführungskosten   |
| **Rechts- und Beratungskosten** | Rechts- und Beratungskosten                     | nie                 | Sonstige Werbungskosten                     |
| **Sonstiges**                   | Fahrtkosten, Sonstige Ausgaben                  | nie                 | Sonstige Werbungskosten                     |

- Erfassen Sie **alle** Kosten einer Liegenschaft als [Rechnungen](bills.md), auch Reparaturen und Verwaltungsgebühren: Auswertungen und Steuerübersicht verwenden sie.
- Kosten der Gruppen ab **Instandhaltung** trägt der Vermieter. Ihre Kostenarten können nicht als **Auf Mieter umlegbar** markiert werden, ihre Rechnungen haben keinen umlagefähigen Betrag; sie erscheinen nie in einer Nebenkostenabrechnung.
- Eigene Kostenarten wählen ihre Gruppe beim Anlegen. Bestehende eigene Kostenarten, die umgelegt werden, sind Betriebskosten, die übrigen **Sonstiges**.
- Die **Steuerliche Einordnung** verwendet die Steuerübersicht; ändern Sie sie, wenn Ihre Steuerberatung eine Kostenart anders zuordnet.

<!-- decision 226, requirement 067 -->

## Umlageschlüssel {#keys}

| Schlüssel                | Verteilt die Kosten nach                                      |
| ------------------------ | ------------------------------------------------------------- |
| **Wohnfläche**           | Fläche der Einheiten × Tage                                   |
| **Personen**             | Personenzahl × Tage (Personentage)                            |
| **Einheiten**            | Anzahl der Einheiten × Tage                                   |
| **Verbrauch**            | Zählerständen einer Zählerart (zum Beispiel Kaltwasser)       |
| **Miteigentumsanteil**   | Miteigentumsanteilen der Einheiten × Tage                     |
| **Direkte Zuordnung**    | je Einheit eingegebenen Beträgen, zum Beispiel vom Messdienst |
| **Heizkostenverordnung** | der eigenen Heizkostenberechnung der Anwendung                |
| **Gemischter Schlüssel** | zwei oder drei dieser Schlüssel mit Anteilen, siehe unten     |

<!-- decision 36 -->

## Regeln einer Liegenschaft {#rules}

Auf der Seite der Liegenschaft, Abschnitt **Umlage der Nebenkosten**:

![Umlageregeln einer Liegenschaft](cost-types-rules.png)

1. **Regel hinzufügen**: Wählen Sie die **Kostenart**, den **Umlageschlüssel** (bei Verbrauch auch die **Zählerart**), die teilnehmenden **Einheiten** und **Gültig ab**.
2. Kostenarten ohne Regel werden mit ihrem Standardschlüssel auf alle Wohnungen und Gewerbeeinheiten umgelegt.
3. Für den Schlüssel **Miteigentumsanteil** tragen Sie die Anteile der Einheiten unter **Miteigentumsanteile** ein, zum Beispiel 125/1.000.

**Beteiligte Einheiten:** Standardmäßig nehmen Wohnungen und Gewerbeeinheiten teil; Stellplätze, Garagen, Keller und sonstige Einheiten nur, wenn Sie **Ausgewählte Einheiten** wählen. Eine Regel lässt sich auch auf Wohnungen oder Gewerbeeinheiten beschränken.

Die am Ende des Abrechnungszeitraums gültige Regel gilt für den ganzen Zeitraum; ein Schlüsselwechsel im Zeitraum wird nicht aufgeteilt.

<!-- decisions 36, 37; requirement 011 -->

## Gemischter Schlüssel {#mixed-key}

Manche Kosten verteilen Sie besser nach zwei Schlüsseln, zum Beispiel Wasser zur Hälfte nach Fläche und zur Hälfte nach Personen, oder Kaltwasser zu 30 % nach Fläche und zu 70 % nach Verbrauch.

![Gemischter Schlüssel in einer Regel](cost-types-mixed-key.png)

1. Wählen Sie in der Regel den **Umlageschlüssel** **Gemischter Schlüssel**.
2. Legen Sie zwei oder drei Schlüssel mit ihrem **Anteil** fest; zusammen ergeben sie 100 %. Für **Verbrauch** wählen Sie die **Zählerart**.
3. Möglich sind Wohnfläche, Personen, Einheiten, Miteigentumsanteil und Verbrauch. **Direkte Zuordnung** und **Heizkostenverordnung** lassen sich nicht mischen.

Jeder Teil wird nach seinem Schlüssel verteilt und erscheint in der Abrechnung als eigene Zeile, zum Beispiel „50 % Wohnfläche“; die Anteile werden je Teil auf den Cent gerundet. Ein Teil, dessen Grundlage fehlt (etwa keine Miteigentumsanteile erfasst), geht wie bisher an den Eigentümer, mit einem Hinweis.

<!-- decision 243, requirement 074 -->

## Abrechnungspositionen {#positions}

Positionen bestimmen, wie die Nebenkostenabrechnung die Kostenarten zeigt: welche Kostenarten eine Zeile bilden, wie sie heißt und in welcher Reihenfolge sie steht. Die Beträge je Kostenart ändern sich dadurch nicht.

![Abrechnungspositionen in den Einstellungen](cost-types-positions.png)

- **Standard:** **Einstellungen** › **Listen** › **Kostenarten für Nebenkostenabrechnungen**, Reiter **Abrechnungspositionen**. Voreingestellt ist eine Position je Kostenart in der Reihenfolge des Katalogs; **Wasserversorgung** und **Entwässerung** bilden zusammen „Wasser und Abwasser“. Ziehen Sie eine Position am Griff an ihren Platz, geben Sie ihr einen deutschen und einen englischen Namen und wählen Sie ihre **Kostenarten**; eine Kostenart gehört zu genau einer Position. **Positionen speichern** übernimmt die Änderungen, **Zur Voreinstellung zurück** stellt die Voreinstellung wieder her.
- **Eigene Positionen einer Liegenschaft:** Auf der Seite der Liegenschaft, Reiter **Kosten und Heizung**, Abschnitt **Abrechnungspositionen**, wählen Sie **Eigene Positionen für diese Liegenschaft**. Die Liegenschaft erhält eine Kopie des Standards, die Sie ändern können; spätere Änderungen am Standard gelten für sie nicht mehr. **Standard verwenden** löscht die eigenen Positionen wieder.
- **Unterschiedliche Schlüssel:** Haben die Kostenarten einer Position in der Liegenschaft unterschiedliche Schlüssel oder Einheiten, zeigt ein Warnsymbol das an. Die Abrechnung nennt dann unter der Position jede Kostenart mit ihrem Schlüssel.
- **Im Schreiben** steht eine Position aus mehreren Kostenarten mit ihrer Summe; die Kostenarten folgen klein darunter, mit Gesamtkosten, Schlüssel und Ihrem Anteil.

![Abrechnungspositionen einer Liegenschaft](cost-types-property-positions.png)

<!-- decision 242, requirement 074 -->

## Gut zu wissen {#good-to-know}

- Leerstand trägt der Eigentümer: Der Anteil einer leeren Einheit geht in die Abrechnung des Eigentümers. Beim Schlüssel Personen zählt eine leere Einheit mit einer Person, damit die übrigen Mieter den Leerstand nicht mittragen.
- Änderungen im Jahr (Einzug, Auszug, Personenzahl) werden tage- oder personentageweise berücksichtigt.
- Rauchwarnmelder: Die Wartung ist standardmäßig umlegbar, die Miete nicht.
- Eine neue eigene Kostenart, die in keiner Position steht, erscheint automatisch als eigene Position am Ende. Positionen ohne Kostenarten werden nicht gezeigt; eine später deaktivierte Kostenart verschwindet aus der Liste, ihre Position bleibt.
- Abgeschlossene Abrechnungen behalten die Positionsnamen, die bei ihrer Berechnung galten; spätere Änderungen ändern alte Schreiben nicht.
- Der Reiter **Prüfungen** neben den Abrechnungspositionen stellt die [Plausibilitätsprüfungen](utility-statements.md#check) der Abrechnungsläufe ein.
- Die Auswertung **Betriebskostenentwicklung** fasst die Kosten nach Positionen zusammen: für eine gewählte Liegenschaft nach ihren Positionen, sonst nach dem Standard.

<!-- decisions 7, 39, 40, 242 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

§ 556 BGB mit § 2 BetrKV nennt die Betriebskosten, die umgelegt werden dürfen, wenn der Mietvertrag es vorsieht; nach § 556a BGB ist die Wohnfläche der gesetzliche Schlüssel, soweit nichts anderes vereinbart ist. Diese Hilfe ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Rechnungen](bills.md)
- [Nebenkostenabrechnungen](utility-statements.md)
