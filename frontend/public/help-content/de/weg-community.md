# WEG-Gemeinschaft

Eine Liegenschaft mit Wohnungseigentum gehört mehreren Eigentümern, jeder mit eigener Einheit und einem Miteigentumsanteil (MEA) am Gemeinschaftseigentum. Die Anwendung verwaltet die Wohnungseigentümergemeinschaft (WEG): Anteile, Schlüssel, Wirtschaftsplan und Hausgeld, Jahresabrechnung, Eigentümerversammlungen und Beschlusssammlung.

## Wer darf das? {#permissions}

- **Administratoren**, **Objektbetreuer** und **Sachbearbeiter** richten die Gemeinschaft, Schlüssel, Wirtschaftspläne, Rücklagen, Versammlungen und Beschlüsse ein.
- Einen Wirtschaftsplan aktivieren, eine Sonderumlage fordern, eine Jahresabrechnung abschließen und einen Beschluss mit solcher Wirkung umsetzen sind Freigaben: **Administratoren**, **Objektbetreuer** und **Buchhaltung**.

<!-- decisions 71, 90; requirement 029 -->

## Die Gemeinschaft einrichten {#setup}

Klicken Sie auf der Seite der Liegenschaft im Abschnitt **WEG-Gemeinschaft** auf **Neue WEG-Gemeinschaft**:

- **Name**, zum Beispiel „WEG Ahornweg 5“.
- **Summe Miteigentumsanteile** laut Teilungserklärung, zum Beispiel 1.000.
- **Stimmprinzip**: Kopfprinzip (gesetzlicher Regelfall), Objektprinzip oder Wertprinzip (MEA) – wie es die Teilungserklärung bestimmt.
- **Verwaltung seit**.

![WEG-Gemeinschaft](weg-community-page.png)

**Gemeinschaft öffnen** führt zur Seite der Gemeinschaft mit Wirtschaftsplänen, Einheitenkonten, Rücklagen, Sonderumlagen, Jahresabrechnungen, Versammlungen, Beschlüssen und Verwaltungsbeirat.

<!-- decision 103 -->

## Miteigentumsanteile {#shares}

Tragen Sie den Anteil jeder Einheit im Abschnitt **Umlage der Nebenkosten** › **Miteigentumsanteile** der Liegenschaft ein (siehe [Kostenarten und Umlage](cost-types.md#rules)), zum Beispiel 300/1.000. Die Seite der Gemeinschaft warnt, wenn die Anteile der Einheiten nicht die Summe ergeben; vorher lässt sich kein Wirtschaftsplan aktivieren.

Jede Einheit braucht einen Eigentümer (siehe [Eigentümer](ownership.md)). Mehrere Eigentümer einer Einheit haften gemeinsam; Schreiben gehen an alle.

<!-- decision 103, requirement 029 -->

## Bankkonten {#bank}

Die Gemeinschaft hat eigene Konten (§ 9a WEG). Ordnen Sie unter **Bankkonten** die Konten der Gemeinschaft zu; ihre Zahlungen sind die Grundlage der Jahresabrechnung.

## Umlageschlüssel {#keys}

Je Kostenart verwendet die Gemeinschaft einen Schlüssel: **Miteigentumsanteile** (gesetzlicher Regelfall), **Einheiten**, **Fläche**, **Verbrauch** (Zähler) oder **direkt**. Ein geänderter Schlüssel gilt ab einem Datum und verweist auf den Beschluss, der ihn geändert hat.

<!-- decision 104 -->

## Verwaltungsbeirat {#board}

Unter **Verwaltungsbeirat** erfassen Sie die Mitglieder – Eigentümer der Gemeinschaft – mit **Vorsitz** und Amtszeit (**Ab**, **Amtszeit beenden**). Mitglieder des Beirats sehen im Eigentümerportal die Rechnungen der Gemeinschaft.

<!-- decision 114 -->

## Gut zu wissen {#good-to-know}

- Die Mietverwaltung einzelner Einheiten in derselben Liegenschaft läuft weiter: Eine vermietete Einheit hat ihren Mietvertrag, ihr Eigentümer bekommt eine Eigentümerabrechnung, und das Hausgeld der Einheit erscheint dort als Ausgabe.
- Die Gemeinschaft einer archivierten Liegenschaft ist schreibgeschützt.

<!-- decisions 103, 115 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

§ 9a WEG (Gemeinschaft mit eigenem Vermögen und eigenen Konten), § 16 Abs. 2 WEG (Kosten nach Miteigentumsanteilen, soweit nichts anderes beschlossen ist), § 25 Abs. 2 WEG (eine Stimme je Eigentümer, sofern die Teilungserklärung nichts anderes bestimmt), § 29 WEG (Verwaltungsbeirat). Diese Hilfe ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Wirtschaftsplan und Hausgeld](weg-house-money.md)
- [Jahresabrechnung](weg-annual-statement.md)
- [Versammlungen und Beschlüsse](weg-meetings.md)
