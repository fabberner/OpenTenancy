# Beträge vom Messdienst

Viele Liegenschaften haben einen Messdienst, der die Geräte abliest und die Heiz- und Warmwasserkosten je Einheit berechnet. Diese Beträge tragen Sie im Abrechnungslauf ein, statt sie von der Anwendung berechnen zu lassen.

## Wer darf das? {#permissions}

Alle, die Nebenkostenabrechnungen vorbereiten: **Administratoren**, **Objektbetreuer**, **Sachbearbeiter** und **Buchhaltung**.

<!-- decision 71 -->

## Beträge eintragen {#enter}

1. Geben Sie den Heiz- und Warmwasserkostenarten der Liegenschaft den Schlüssel **Direkte Zuordnung** (siehe [Kostenarten und Umlage](cost-types.md#rules)).
2. Öffnen Sie den Abrechnungslauf und seinen Schritt **Kosten und Schlüssel**; die Beträge vom Messdienst stehen unter den Kosten. Er listet alle Einheiten mit ihren Nutzungszeiträumen im Abrechnungszeitraum – Mieterwechsel und Leerstand eingeschlossen.
3. Tragen Sie je Einheit und Zeitraum den Betrag und, falls angegeben, den Arbeitskostenanteil für haushaltsnahe Dienstleistungen aus der Abrechnung des Messdienstes ein.
4. Tragen Sie einmal die **Summe laut Messdienst** ein. Eine Differenz zwischen Summe und eingetragenen Beträgen wird als Warnung angezeigt.

![Beträge vom Messdienst](external-cost-shares-tab.png)

Beispiel: Summe laut Messdienst für Heizung 4.000,00 €; eingetragen A 1.250,40, B 1.980,10, C (Mieter) 402,75, C (leer) 366,75 = 4.000,00 – keine Warnung.

<!-- decision 41, requirement 014 -->

## Gut zu wissen {#good-to-know}

- Die Beträge werden genau so übernommen, wie sie eingetragen sind; die Anwendung rechnet sie nicht nach.
- Leerstandszeiten trägt der Eigentümer.
- Hängen Sie die Abrechnung des Messdienstes an den Lauf; die Abrechnung des Mieters verweist darauf.
- Soll die Anwendung die Heizkosten selbst aus den Ablesungen berechnen, verwenden Sie stattdessen die [Heizkostenberechnung](heating-costs.md).

<!-- requirement 014 -->

## Verwandte Kapitel {#related}

- [Nebenkostenabrechnungen](utility-statements.md)
- [Heizkosten](heating-costs.md)
