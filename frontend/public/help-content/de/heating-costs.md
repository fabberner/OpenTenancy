# Heizkosten

Heiz- und Warmwasserkosten müssen überwiegend nach Verbrauch verteilt werden (Heizkostenverordnung, HeizkostenV). Die Anwendung berechnet das selbst aus den Ständen der Heizkostenverteiler, Wärmemengenzähler und Warmwasserzähler – einschließlich Mieterwechsel, geschätzter Stände und der Aufteilung der CO₂-Kosten zwischen Mieter und Vermieter.

## Wer darf das? {#permissions}

Alle, die Nebenkostenabrechnungen vorbereiten, richten die Heizung ein und erfassen Brennstoffbestände: **Administratoren**, **Objektbetreuer**, **Sachbearbeiter** und **Buchhaltung**.

<!-- decision 71 -->

## Die Heizung einrichten {#setup}

Klicken Sie auf der Seite der Liegenschaft im Abschnitt **Heizung (HeizkostenV)** auf **Heizung einrichten**:

![Einrichtung der Heizung](heating-costs-setup.png)

- **Anlage:** Heizung und Warmwasser (verbunden), nur Heizung oder nur Warmwasser.
- **Brennstoff:** Gas, Öl, Pellets, Strom / Wärmepumpe oder Fernwärme.
- **Messgeräte der Einheiten:** Heizkostenverteiler oder Wärmezähler.
- **Heizung nach Verbrauch (%)** und **Warmwasser nach Verbrauch (%)**: 50–70 %, voreingestellt 70 %; der Rest wird nach beheizter Fläche verteilt.
- **Wärmezähler Warmwasser** bei verbundenen Anlagen; ohne ihn gilt die Formel des § 9 Abs. 2.
- Bei Öl und Pellets die Energie je Liter bzw. kg (Standard 10 und 4,8 kWh).
- **Gültig ab:** Eine geänderte Einrichtung gilt für Zeiträume ab diesem Datum.

Geben Sie dann den Heizkostenarten (BetrKV Nr. 4–6) den Schlüssel **Heizkostenverordnung**. Für Einheiten, deren beheizte Fläche von der Fläche abweicht, tragen Sie bei der Einheit die **Beheizte Fläche** ein.

<!-- decisions 96, 97 -->

## Kosten {#costs}

Es zählen alle Rechnungen der Heizkostenarten im Abrechnungszeitraum: Brennstoff, Betriebsstrom, Wartung und Reinigung, Schornsteinfeger, Messdienst und Gerätemiete.

- **Gas, Strom, Fernwärme:** die Rechnungen des Zeitraums.
- **Öl und Pellets:** nur der tatsächlich verbrauchte Brennstoff. Erfassen Sie den **Brennstoffbestand** zu Beginn und Ende jedes Abrechnungszeitraums; Verbrauch = Anfangsbestand + Zukäufe − Endbestand, bewertet nach den Kaufrechnungen in der Reihenfolge des Einkaufs (first in, first out). Ein fehlender Anfangs- oder Endbestand ist in [Schritt 2](utility-statements.md#step-2) der Nebenkostenabrechnung ein Fehler: Er hält die Abrechnung an, bis Sie den Bestand erfassen (**Heizung öffnen**) oder ihn mit einer Notiz akzeptieren – dann zählen die Brennstoffrechnungen des Zeitraums so, wie sie sind.

<!-- decision 98; requirement 213, decision 603 -->

## Ablesungen {#readings}

Die Berechnung braucht die Stände aller Geräte zu Beginn und Ende des Zeitraums und bei jedem Mieterwechsel. Die Auszugsstände des Übergabeprotokolls werden automatisch verwendet.

## Die Berechnung {#calculation}

Die Berechnung läuft mit der Nebenkostenabrechnung. Schritt 4 **Berechnen und prüfen** des Laufs zeigt die Schritte und Hinweise; jedes Schreiben an den Mieter enthält einen Abschnitt mit Gesamtkosten, Aufteilung, eigenem Verbrauch und eigener Fläche.

**Rechenbeispiel** – verbundene Anlage, drei Wohnungen A 60 m², B 90 m², C 50 m² (200 m² beheizte Fläche), Verbrauchsanteil 70 %, Gesamtkosten 6.000,00 €. Der Wärmezähler des Warmwassers hat 6.000 von 30.000 kWh gemessen = 20 %: Warmwasser 1.200,00 €, Heizung 4.800,00 €.

|                                                                 |            A |            B |            C |        Summe |
| --------------------------------------------------------------- | -----------: | -----------: | -----------: | -----------: |
| Einheiten der Heizkostenverteiler                               |        1.200 |        2.000 |          800 |        4.000 |
| Heizung 70 % nach Verbrauch (3.360,00 ÷ 4.000 = 0,84 €/Einheit) |     1.008,00 |     1.680,00 |       672,00 |     3.360,00 |
| Heizung 30 % nach Fläche (1.440,00 ÷ 200 = 7,20 €/m²)           |       432,00 |       648,00 |       360,00 |     1.440,00 |
| Warmwasser m³                                                   |           20 |           30 |           10 |           60 |
| Warmwasser 70 % nach Verbrauch (840,00 ÷ 60 = 14,00 €/m³)       |       280,00 |       420,00 |       140,00 |       840,00 |
| Warmwasser 30 % nach Fläche (360,00 ÷ 200 = 1,80 €/m²)          |       108,00 |       162,00 |        90,00 |       360,00 |
| **Summe**                                                       | **1.828,00** | **2.910,00** | **1.262,00** | **6.000,00** |

<!-- requirement 028, phase-6 reference example -->

## Ohne Wärmezähler für das Warmwasser {#formula}

Bei verbundenen Anlagen soll die Energie für das Warmwasser mit einem Wärmezähler gemessen werden (§ 9 Abs. 2 HeizkostenV). Ohne ihn verwendet die Anwendung die Formel 2,5 kWh/(m³·K) × Warmwasser-m³ × (60 °C − 10 °C), oder 32 kWh je m² beheizter Fläche, wenn die Warmwassermenge unbekannt ist, und zeigt einen Hinweis.

## Mieterwechsel {#tenant-change}

Zieht ein Mieter im Zeitraum aus,

- wird der Verbrauch nach der Zwischenablesung (dem Auszugsstand) aufgeteilt;
- wird der Flächenanteil der Heizung nach **Gradtagzahlen** aufgeteilt – einer festen Tabelle, die kalte Monate stärker gewichtet (Januar 170 ‰, Februar 150 ‰, März 130 ‰, April 80 ‰, Mai 40 ‰, Juni bis August je 13⅓ ‰, September 30 ‰, Oktober 80 ‰, November 120 ‰, Dezember 160 ‰);
- wird der Flächenanteil des Warmwassers nach Tagen aufgeteilt.

Beispiel: Mieterwechsel in C am 30. Juni (Zwischenablesung C1 500 Einheiten und 6 m³, C2 300 Einheiten und 4 m³). Januar bis Juni sind 583⅓ ‰ der Gradtagzahlen:

| C                     | Heizung Verbrauch | Heizung Fläche | Warmwasser Verbrauch | Warmwasser Fläche |      Summe |
| --------------------- | ----------------: | -------------: | -------------------: | ----------------: | ---------: |
| C1 (1. Jan – 30. Jun) |            420,00 |         210,00 |                84,00 |             44,63 | **758,63** |
| C2 (1. Jul – 31. Dez) |            252,00 |         150,00 |                56,00 |             45,37 | **503,37** |

Ohne Zwischenablesung wird der ganze Anteil der Einheit so aufgeteilt, mit einem Hinweis.

<!-- decision 99 -->

## Geschätzte Stände {#estimates}

Ein ausgefallenes Gerät wird von Hand mit Begründung geschätzt (siehe [Zähler](meters.md#estimated)). Decken geschätzte Geräte mehr als 25 % der beheizten Fläche ab, werden alle Kosten der Anlage in diesem Zeitraum nur nach Fläche verteilt, und die Prüfung zeigt einen Hinweis (§ 9a HeizkostenV).

<!-- decision 100 -->

## Aufteilung der CO₂-Kosten {#co2}

Bei Wohnraum mit Gas, Öl oder Pellets werden die CO₂-Kosten laut Brennstoffrechnungen nach dem Stufenmodell des Kohlendioxidkostenaufteilungsgesetzes (CO2KostAufG) zwischen Mieter und Vermieter aufgeteilt: Die Emissionen je m² Wohnfläche und Jahr bestimmen den Anteil des Mieters.

| kg CO₂/m²/Jahr |  < 12 | 12–17 | 17–22 | 22–27 | 27–32 | 32–37 | 37–42 | 42–47 | 47–52 | ≥ 52 |
| -------------- | ----: | ----: | ----: | ----: | ----: | ----: | ----: | ----: | ----: | ---: |
| Anteil Mieter  | 100 % |  90 % |  80 % |  70 % |  60 % |  50 % |  40 % |  30 % |  20 % |  5 % |

Gewerbe wird 50 : 50 geteilt. Der Anteil des Vermieters wird in der Abrechnung des Mieters abgezogen und erscheint in der Eigentümerabrechnung. Tragen Sie CO₂-Emissionen und -Kosten bei den Brennstoffrechnungen ein; ohne sie wird nicht aufgeteilt, und die Prüfung weist darauf hin.

<!-- decision 101 -->

## Nicht berechnet {#not-included}

Die monatliche Verbrauchsinformation (§ 6a, braucht fernablesbare Geräte), Bewertungsfaktoren je Heizkörper (tragen Sie bewertete Einheiten ein), der Import von Messdienstdateien und das Kürzungsrecht des Mieters um 15 % (§ 12) gehören nicht zur Berechnung. Eine Einheit ohne Heizungsgerät nimmt nur nach Fläche teil, und die Prüfung weist auf das Kürzungsrecht hin.

<!-- decision 102 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

HeizkostenV §§ 7–9 (Verbrauchsanteil und Warmwasser), § 9a (Schätzungen), § 9b (Mieterwechsel), § 12 (Kürzung um 15 %); CO2KostAufG §§ 5–8 (Aufteilung der CO₂-Kosten). Bitte prüfen Sie die Stufen einmal mit Ihrem Messdienst. Diese Hilfe ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Zähler und Ablesungen](meters.md)
- [Nebenkostenabrechnungen](utility-statements.md)
- [Beträge vom Messdienst](external-cost-shares.md)
