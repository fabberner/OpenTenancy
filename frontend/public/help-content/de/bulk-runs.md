# Massenläufe

Massenläufe erledigen denselben Schritt für viele Mietverträge oder Liegenschaften auf einmal: Mieterhöhungen, Nebenkostenabrechnungen, Schreiben, Versanddaten, neue Vorauszahlungen. Sie folgen genau den Regeln der Einzelaktion, zeigen zuerst eine Vorschau und arbeiten im Hintergrund.

## Wer darf das? {#permissions}

**Administratoren**, **Objektbetreuer** und **Buchhaltung** starten, halten und wiederholen Massenläufe. Jede Art braucht außerdem das Recht ihrer Einzelaktion – zum Beispiel braucht das Erklären von Mieterhöhungen das Freigaberecht der Objektbetreuer.

<!-- decisions 71, 87 -->

## Arten von Massenläufen {#kinds}

| Massenlauf                     | Gestartet von           | Macht                                                                                          |
| ------------------------------ | ----------------------- | ---------------------------------------------------------------------------------------------- |
| Indexerhöhungen                | Mietanpassungen         | Entwürfe auf die Miete nach dem neuesten Indexwert                                             |
| Vergleichsmieterhöhungen       | Mietanpassungen         | Entwürfe auf eine Zielmiete je m² oder um einen Prozentsatz, begrenzt durch die Kappungsgrenze |
| Erhöhungsschreiben             | Mietanpassungen         | ein Schreiben je Erhöhung, per Post oder E-Mail                                                |
| Zugang der Erhöhungen erfassen | Mietanpassungen         | erfasst den Tag, an dem die Mieter die Erklärungen erhalten haben                              |
| Abrechnungsläufe               | Nebenkostenabrechnungen | legt je Liegenschaft einen Lauf für einen Zeitraum an und berechnet ihn                        |
| Abrechnungen abschließen       | Nebenkostenabrechnungen | berechnet die ausgewählten Läufe erneut und schließt sie ab                                    |
| Abrechnungsschreiben           | Nebenkostenabrechnungen | Schreiben als ein PDF oder als E-Mails                                                         |
| Versand erfassen               | Nebenkostenabrechnungen | ein Versanddatum für alle noch nicht versandten Abrechnungen                                   |
| Vorauszahlungen übernehmen     | Nebenkostenabrechnungen | übernimmt die vorgeschlagenen Vorauszahlungen                                                  |

<!-- decision 88 -->

## Einen Massenlauf ausführen {#run}

1. Wählen Sie auf der Seite der Aktion die Mietverträge oder Liegenschaften aus (oder **Alle auswählen**) und geben Sie die Parameter ein, zum Beispiel Zielmiete je m² und Begründung.
2. **Vorschau** zeigt je Eintrag, was passiert, und welche Einträge mit welchem Grund übersprungen werden. Noch wird nichts gespeichert.
3. **Für … starten** stellt den Lauf in die Warteschlange. Sie können die Seite verlassen.
4. **Massenläufe** listet alle Läufe mit Fortschritt (Filter nach Art); jeder Eintrag zeigt **Erledigt**, **Übersprungen** mit Grund oder **Fehlgeschlagen**. **Anhalten** stoppt einen Lauf; **Wiederholen** bearbeitet fehlgeschlagene Einträge erneut.

Ist ein Lauf fertig, bekommen Sie eine Aufgabe „Massenlauf abgeschlossen – erledigt / übersprungen / fehlgeschlagen“.

- **Briefe je Sprache**: Läufe, die Briefe schreiben, zeigen unter den Zahlen, wie viele in welcher Sprache hinausgingen, zum Beispiel „Briefe: 12 auf Deutsch, 2 auf Englisch“; jeder Eintrag zeigt seine eigenen. Jeder Brief verwendet die Korrespondenzsprache seines Empfängers.
- **Liegenschaften außerhalb Deutschlands**: Die Abrechnungsschreiben verweisen auf deutsches Recht. Die Vorschau der Abrechnungsläufe **Briefe** und **Versand erfassen** warnt, wenn Einträge Liegenschaften in Österreich, der Schweiz oder einem anderen Land betreffen, und markiert diese Einträge; starten bleibt möglich. Siehe [Rechtsordnung](jurisdictions.md#framework).
- **Fehlerhafte Vorlage**: Vor der Vorschau, beim Start und noch einmal vor dem ersten Eintrag prüft der Lauf die Vorlagen, die er verwendet. Muss eine davon korrigiert werden (siehe [Dokumentvorlagen](templates.md#documents)), wird der Lauf abgelehnt oder hält vor dem ersten Brief an; die Meldung nennt die Vorlage und ihre Sprache.

<!-- requirement 217, decision 202 -->

![Massenlauf](bulk-runs-page.png)

**Beispiel** – Vergleichsmieterhöhungen auf 12,00 € je m², wirksam ab 1. Juni 2027:

| Mietvertrag |   Fläche | Aktuell | Vor 3 Jahren | Kappungsgrenze |   Ziel |            Vorschlag |
| ----------- | -------: | ------: | -----------: | -------------: | -----: | -------------------: |
| 1           | 62,50 m² |  700,00 |       650,00 |  20 % → 780,00 | 750,00 |           **750,00** |
| 2           | 80,00 m² |  760,00 |       700,00 |  20 % → 840,00 | 960,00 | **840,00** (gekappt) |
| 3           | 62,50 m² |  700,00 |       650,00 |  15 % → 747,50 | 750,00 | **747,50** (gekappt) |

## Gut zu wissen {#good-to-know}

- Jeder Eintrag wird für sich bearbeitet: Ein fehlgeschlagener Eintrag hält den Lauf nicht an, und erledigte Einträge bleiben erledigt. Ausnahme ist eine Vorlage, die korrigiert werden muss: Sie hält den Lauf vor dem ersten Brief an, weil jeder Brief scheitern würde.
- Wird derselbe Lauf erneut gestartet, werden bereits erledigte Einträge übersprungen.
- Höchstens 1.000 Einträge je Lauf.
- Ein Mietvertrag, dessen letzte Erhöhung vor weniger als 15 Monaten wirksam wurde oder der eine offene Erhöhung hat, wird mit Grund übersprungen.

<!-- decision 87, requirement 026 -->

## Verwandte Kapitel {#related}

- [Mietanpassungen](rent-adjustments.md#overview)
- [Nebenkostenabrechnungen](utility-statements.md)
