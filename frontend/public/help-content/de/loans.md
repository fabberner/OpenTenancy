# Kredite

Erfassen Sie die Kredite, mit denen Ihre Liegenschaften finanziert sind. Die Anwendung berechnet den Tilgungsplan – Zinsen, Tilgung und Restschuld jeder Rate – und verwendet Zinsen und Tilgung in den [Auswertungen](reports.md#finances). Sechs Monate vor Ende der Zinsbindung erinnert eine Aufgabe daran, Angebote zu vergleichen.

![Kredit mit Tilgungsplan](loans-plan.png)

## Wer darf das? {#permissions}

Administratoren, Verwalter und die Buchhaltung erfassen und ändern Kredite. Nur-Lesen sieht sie. Sachbearbeiter sehen keine Finanzierungsdaten.

<!-- decision 236 -->

## Einen Kredit erfassen {#record}

1. Öffnen Sie **Buchhaltung** › **Ausgaben** › **Kredite** oder den Reiter **Finanzierung** einer Liegenschaft und klicken Sie auf **Kredit erfassen**.
2. Wählen Sie die **Bank** (einen Kontakt), geben Sie die **Darlehensnummer** ein und wählen Sie den **Eigentümer** – leer lassen, wenn die Organisation selbst Vermieter ist.
3. Wählen Sie die **Liegenschaft**. Ein Kredit für mehrere Liegenschaften bekommt eine Zeile je Liegenschaft mit ihrem **Anteil**; die Anteile ergeben zusammen 100 %.
4. Wählen Sie die **Art**:
   - **Annuitätendarlehen**: jeden Monat dieselbe **Monatliche Rate**; die Tilgung steigt, während die Zinsen sinken.
   - **Tilgungsdarlehen**: eine feste **Monatliche Tilgung** plus die Zinsen des Monats.
   - **Endfälliges Darlehen**: nur Zinsen, der ganze Betrag wird am Datum **Rückzahlung am** zurückgezahlt.
5. Geben Sie **Darlehensbetrag**, **Auszahlung am**, **Erste Rate am**, den **Sollzins** und **Zinsbindung bis** ein und **Speichern** Sie.

## Der Tilgungsplan {#plan}

Die Seite des Kredits zeigt die **Restschuld heute**, ein Diagramm der Restschuld am Jahresende, die Jahressummen von Zinsen und Tilgung und den Plan mit jeder Rate.

**Beispiel:** 200.000,00 € zu 3,600 %, ausgezahlt am 1. Januar 2026, erste Rate am 1. Februar, 1.000,00 € im Monat. Die erste Rate enthält 200.000,00 × 3,6 % ÷ 12 = 600,00 € Zinsen und 400,00 € Tilgung, die zweite 199.600,00 × 0,3 % = 598,80 € Zinsen und 401,20 € Tilgung.

Bei Annuitätendarlehen warnt die Seite vor dem, was nach der Zinsbindung kommt:

- Solange **Zinsbindung bis** heute oder später liegt und dann noch Schuld bleibt, nennt ein Hinweis, wie viel bei Ende der Zinsbindung noch offen ist, zum Beispiel: „Wenn die Zinsbindung am 31.03.2026 endet, sind noch 199.198,80 € offen. Planen Sie die Anschlussfinanzierung rechtzeitig.“ Im Beispiel oben mit Zinsbindung bis 31. März 2026 ist die letzte Rate davor die vom 1. März: 200.000,00 − 400,00 − 401,20 = 199.198,80 €. Diesen Betrag muss die Anschlussfinanzierung abdecken.
- Tilgt der Plan den Kredit nie, weil die Rate die Zinsen nicht deckt, sagt das ein roter Hinweis, zum Beispiel: „Mit der Rate von 1.000,00 € wird das Darlehen nie getilgt: Die Rate deckt die Zinsen nicht.“ Im Beispiel geschieht das nach einem neuen Zinssatz von 7,000 % ab 1. März 2026: 199.198,80 × 7 % ÷ 12 = 1.161,99 € Zinsen im Monat sind mehr als die Rate.
- Die Liste der Kredite markiert solche Kredite mit einem Warnzeichen; zeigen Sie darauf, erscheint derselbe Text.

Tilgungs- und Endfälligkeitsdarlehen zeigen keinen solchen Hinweis: Ihr Ende steht durch die Tilgung oder das Enddatum fest.

<!-- decision 607, requirement 214 -->

## Änderungen {#changes}

Unter **Änderungen** erfassen Sie, was den Plan ab einem Datum ändert:

- **Sondertilgung**: Der Betrag senkt die Restschuld sofort; die folgenden Zinsen werden aus der niedrigeren Schuld berechnet.
- **Neuer Zinssatz**: nach Ende der Zinsbindung, mit der **Neuen Rate**, wenn sie sich ändert.
- **Restschuld laut Bank**: setzt die Restschuld zu einem Datum, zum Beispiel aus dem Jahreskontoauszug der Bank, wenn sie um einige Cent abweicht.

## Bankbuchungen {#payments}

Importierte abgehende Zahlungen lassen sich mit **Zuordnen** einer Rate zuordnen: Der Plan schlägt Buchungen mit dem Betrag der Rate innerhalb von 10 Tagen um die Fälligkeit vor. Raten, die seit mehr als 10 Tagen fällig sind und keine Buchung haben, sind mit **nicht im Kontoauszug** gekennzeichnet. Das ist nur eine Kontrolle; Zinsen und Tilgung kommen weiter aus dem Plan.

## Gut zu wissen {#good-to-know}

- Die Zinsen werden monatlich aus der Schuld am Monatsanfang berechnet: Schuld × Zinssatz ÷ 12, auf den Cent gerundet (30/360-Methode, wie deutsche Banken rechnen). Ein erster Zeitraum, der kürzer oder länger als ein Monat ist, wird nach Tagen ÷ 360 berechnet.
- Ein Annuitätendarlehen, dessen Rate nicht einmal die ersten Zinsen deckt, wird abgelehnt – es würde nie getilgt.
- Ein späterer **Neuer Zinssatz** wird auch angenommen, wenn die Rate die Zinsen danach nicht mehr deckt – die Bank kann andere Bedingungen vereinbart haben. Die Seite des Kredits sagt dann, dass das Darlehen nie getilgt wird; erfassen Sie die **Neue Rate** der Bank, um den Plan zu korrigieren.
- Auswertungen und Steuerübersicht zählen Zinsen und Tilgung am Fälligkeitstag jeder Rate, aufgeteilt nach den Anteilen der Liegenschaften.
- Sechs Monate vor **Zinsbindung bis** entsteht die [Aufgabe](tasks.md) „Zinsbindung endet“ für die zuständige Person der Liegenschaft.
- **Liegenschaft verkauft:** Der Kredit bleibt bei seinem Eigentümer; die Anwendung beendet ihn nicht. Wird der Kredit abgelöst – oft aus dem Kaufpreis –, erfassen Sie unter [Änderungen](loans.md#changes) eine **Sondertilgung** über die Restschuld am Tag der Ablösung; der Plan endet dann. Übernimmt der Käufer den Kredit, erfassen Sie die Ablösung genauso und den Kredit des Käufers neu. <!-- requirement 070 -->

<!-- decision 235, requirement 070 -->

## Rechtlicher Hintergrund {#legal}

Die Anwendung berechnet den Plan aus den Angaben, die Sie erfassen; maßgeblich sind der Darlehensvertrag und die Abrechnungen Ihrer Bank. Das ist keine Finanzberatung.

## Verwandte Kapitel {#related}

- [Auswertungen](reports.md#finances)
- [Zahlungen](payments.md)
- [Liegenschaften](properties.md)
