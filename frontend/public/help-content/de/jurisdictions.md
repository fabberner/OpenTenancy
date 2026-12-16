# Rechtsordnung

Die Regeln für Mieten, Abrechnungen und Wohnungseigentum hängen vom Land ab, in dem das Gebäude steht. Die Anwendung leitet deshalb aus dem **Land der Adresse einer Liegenschaft** ihre **Rechtsordnung** ab: Deutschland, Österreich, die Schweiz oder ein anderes Land. Für Deutschland sind die gesetzlichen Regeln umgesetzt. Für Österreich, die Schweiz und andere Länder gibt es ein **Grundgerüst**: Alle Funktionen arbeiten, aber die deutschen Automatiken – Fristen, Grenzen, Rechtstexte – sind abgeschaltet.

## Wer darf das? {#permissions}

- Die Rechtsordnung folgt aus dem Land der Liegenschaft. Wer **Stammdaten ändern** darf (Administratoren, Objektbetreuer, Sachbearbeiter), ändert mit dem Land auch die Rechtsordnung.
- Alle anderen sehen sie am Kopf der Liegenschaft.

<!-- decision 195 -->

## Woran Sie die Rechtsordnung erkennen {#display}

- Am Kopf jeder Liegenschaft steht ihr Land, zum Beispiel **Deutschland** oder **Österreich – Grundgerüst**.
- Bei Liegenschaften außerhalb Deutschlands erklärt eine Zeile darunter, dass Fristen, Grenzen und Rechtstexte nicht geprüft werden. Dieselbe Zeile steht auf den Seiten ihrer Einheiten und Mietverträge.
- An den betroffenen Funktionen steht ein Hinweis, was nicht geprüft wird – zum Beispiel auf der Nebenkostenabrechnung oder bei den Heizkosten.

![Kopf einer Liegenschaft in Österreich](jurisdictions-property.png)

<!-- decision 206 -->

## Was im Grundgerüst gilt {#framework}

| Bereich                                | Deutschland                                                                                  | Österreich, Schweiz, andere Länder                                                                                                            |
| -------------------------------------- | -------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------- |
| Fälligkeit der Miete und des Hausgelds | dritter Werktag des Monats                                                                   | erster Tag des Monats                                                                                                                         |
| Kaution                                | Warnung über drei Kaltmieten                                                                 | keine Prüfung                                                                                                                                 |
| Mieterhöhung                           | Assistent mit Kappungsgrenze, Fristen, Index- und Staffelmiete                               | nicht angeboten; neue Miete als Mietänderung erfassen                                                                                         |
| Nebenkostenabrechnung                  | Frist von zwölf Monaten, Ausschluss verspäteter Nachzahlungen, Arbeitskosten nach § 35a EStG | Berechnung wie gewohnt, ohne Frist, Ausschluss und § 35a                                                                                      |
| Heizkosten                             | Verbrauchsanteil 50–70 %, Schätzungsregel, CO₂-Kostenaufteilung                              | Verbrauchsanteil 0–100 %, keine CO₂-Aufteilung                                                                                                |
| Mahnwesen                              | Hinweis auf kündigungsrelevante Rückstände                                                   | Mahnstufen wie gewohnt, ohne diesen Hinweis                                                                                                   |
| Wohnungsgeberbestätigung               | Dokument nach § 19 BMG, Aufgabe nach dem Einzug, Anfrage im Portal                           | nicht angeboten                                                                                                                               |
| Geförderter Wohnraum (WBS)             | Prüfung und Bindung                                                                          | ausgeblendet                                                                                                                                  |
| Verkauf                                | Mieterbrief „Vermieterwechsel“, Verwalterzustimmung, Vorkaufsrecht                           | Assistent wie gewohnt; diese Schritte werden übersprungen                                                                                     |
| WEG                                    | Einladungsfrist von drei Wochen                                                              | keine Prüfung der Frist; Hinweis auf deutsches WEG                                                                                            |
| Briefe                                 | –                                                                                            | Warnung, wenn der Text auf deutsche Paragraphen (§) verweist; auch bei Serienbriefen, Rundschreiben und Massenläufen für Abrechnungsschreiben |
| Mietvertrag                            | vollständiger Mustervertrag mit Wahlklauseln                                                 | Grundgerüst mit Hinweis „kein rechtlich geprüfter Text“; für andere Länder keine Vorlage                                                      |

Prozessschritte, deren Funktion im Grundgerüst nicht angeboten wird, werden beim Start eines Prozesses automatisch übersprungen – mit dem Grund „In Österreich von der Anwendung nicht abgedeckt“.

<!-- decisions 196, 198–205; requirement 217 -->

## Das Land einer Liegenschaft ändern {#change-country}

1. Öffnen Sie die Liegenschaft und klicken Sie auf **Bearbeiten**.
2. Wählen Sie das neue **Land** der Adresse.
3. Wechselt die Liegenschaft dadurch nach Deutschland oder aus Deutschland heraus, fragt die Anwendung nach: **Land ändern?** mit einer Liste dessen, was sich ändert. Bestätigen Sie mit **Land ändern**.

Bereits erstellte Daten – Mietänderungen, Abrechnungen, Briefe – bleiben unverändert. Gebäude mit eigener Adresse müssen im selben Land liegen wie ihre Liegenschaft; ändern Sie zuerst deren Adresse.

<!-- decision 197 -->

## Gut zu wissen {#good-to-know}

- Beträge bleiben in Euro, auch bei Liegenschaften in der Schweiz.
- Die Rechtsordnung hängt nur an der Liegenschaft, nicht an der Organisation: Eine deutsche Hausverwaltung kann Liegenschaften in Österreich verwalten.
- Österreichische und schweizerische Regeln sind für später geplant; bis dahin sind Sie für Fristen, Grenzen und Texte selbst verantwortlich.

<!-- decisions 196, 207 -->

## Rechtlicher Hintergrund {#legal}

Für Mietverträge über Wohnraum gilt das Recht des Landes, in dem die Wohnung liegt (Art. 4 Abs. 1 Buchst. c Rom-I-Verordnung). Die Anwendung setzt nur das deutsche Recht um. Diese Hilfe ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Liegenschaften](properties.md)
- [Mieterhöhungen](rent-adjustments.md)
- [Nebenkostenabrechnung](utility-statements.md)
- [Heizkosten](heating-costs.md)
