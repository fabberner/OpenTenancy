# Mietanpassungen

Falsche Termine und Beträge sind der häufigste Grund, warum Mieterhöhungen scheitern. Die Anwendung berechnet deshalb für jeden Mietvertrag, wann und um wie viel die Miete steigen darf, hält die rechtlich wichtigen Daten fest und stellt die neue Miete ab dem Wirksamkeitsdatum automatisch.

## Wer darf das? {#permissions}

- **Administratoren**, **Objektbetreuer** und **Sachbearbeiter** bereiten Mieterhöhungen vor und pflegen den Preisindex.
- Den Zugang der Erklärung, die Zustimmung oder Ablehnung des Mieters zu erfassen ist eine Freigabe: nur **Administratoren** und **Objektbetreuer**.
- **Buchhaltung** und **Nur lesen** sehen die Erhöhungen.

<!-- decisions 19, 71 -->

## Übersicht der möglichen Anpassungen {#overview}

**Mietverträge** › **Mietanpassungen** listet alle laufenden Mietverträge mit aktueller Nettokaltmiete, letzter Änderung und frühestmöglicher nächster Anpassung. Suchen Sie nach Mieter, Liegenschaft oder Einheit; filtern Sie nach Mietart, offener Erhöhung und Liegenschaft; sortieren Sie nach jeder Spalte. Massenläufe ohne Auswahl verwenden die angezeigten Mietverträge.

![Mietanpassungen](rent-adjustments-overview.png)

- Staffelmieten zeigen die nächste Staffel.
- Indexmieten zeigen das früheste Wirksamkeitsdatum und die neue Miete nach dem letzten Indexwert.
- Normale Mieten zeigen, ab wann eine Erklärung möglich ist, wann sie frühestens wirkt und den Höchstbetrag nach der Kappungsgrenze.
- Geförderte Wohnungen stehen mit dem Hinweis „Geförderter Wohnraum – nicht unterstützt“ in der Liste (ihre Kostenmiete wird nicht berechnet).
- **Massenläufe** bereitet die Erhöhungen vieler Mietverträge auf einmal vor.

<!-- requirement 010, decision 87 -->

## Drei Arten von Miete {#kinds}

| Mietart           | So ändert sich die Miete                                                           | Gesetz          |
| ----------------- | ---------------------------------------------------------------------------------- | --------------- |
| **Staffelmiete**  | nach den im Vertrag vereinbarten Staffeln, jeweils mindestens ein Jahr auseinander | § 557a BGB      |
| **Indexmiete**    | entsprechend dem Verbraucherpreisindex                                             | § 557b BGB      |
| **Normale Miete** | bis zur ortsüblichen Vergleichsmiete, mit Zustimmung des Mieters                   | §§ 558–558b BGB |

Es ändert sich nur die Nettokaltmiete; Vorauszahlungen werden mit der Nebenkostenabrechnung angepasst.

## Staffelmiete {#stepped}

Erfassen Sie die Staffeln im Fenster des Mietvertrags – beim Anlegen (Schritt 3, **Mietstaffeln**) oder später mit **Bearbeiten**: **Ab** und **Neue Nettokaltmiete**, jede Staffel mindestens ein Jahr nach der vorigen Änderung. Eine Staffel übernimmt die Vorauszahlungen und übrigen Positionen der Miete, die am Vortag gilt; nur die Nettokaltmiete ändert sich. Die Staffeln werden ab ihrem Datum automatisch gestellt. Eine zu frühe Staffel wird in ihrer Zeile markiert.

Staffeln, die schon gelten, zeigt das Fenster des Mietvertrags nur an; ändern Sie sie mit **Miete ändern** auf der Seite des Mietvertrags, das auch bereits gestellte Beträge korrigiert. Wählen Sie eine andere Mietart, werden die künftigen Staffeln beim Speichern entfernt; vergangene bleiben als Mietverlauf. Eine Staffelmiete bekommt keine Index- oder Vergleichsmieterhöhungen.

<!-- requirement 222, decision 642 -->

## Indexmiete {#index}

1. Pflegen Sie den Verbraucherpreisindex auf dem Reiter **Preisindex** der Seite **Mietanpassungen** (Monatswerte von Destatis, Basis 2020 = 100, von Hand eingetragen).
2. Klicken Sie auf der Seite des Mietvertrags im Abschnitt **Mieterhöhungen** auf **Erhöhung vorbereiten** und wählen Sie **Indexanpassung**. Die Anwendung schlägt die neue Nettokaltmiete aus der Veränderung des Index vor; Sie dürfen einen niedrigeren Betrag eintragen, nie einen höheren.
3. Schreiben Sie die Erklärung (der Brief-Knopf verwendet die Vorlage für Indexanpassungen) und schicken Sie sie dem Mieter.
4. Tragen Sie das Datum ein, an dem sie dem Mieter zugegangen ist, und klicken Sie auf **Erklärung zugegangen**. Die neue Miete gilt ab Beginn des übernächsten Monats und wird ab dann gestellt.

![Mieterhöhung beim Mietvertrag](rent-adjustments-increase.png)

Beispiel: Indexbasis 117,4, neuer Index 121,8, Nettokaltmiete 800,00 € → 800,00 × 121,8 ÷ 117,4 = **829,98 €**. Erklärung zugegangen am 20. Mai 2027 → wirksam ab **1. Juli 2027**.

Die Miete muss beim Wirksamwerden mindestens ein Jahr unverändert gewesen sein. Die erste Anpassung geht von der Indexbasis des Mietvertrags aus, jede weitere vom Index der letzten Anpassung.

<!-- requirement 010 -->

## Erhöhung auf die Vergleichsmiete {#comparative}

1. Klicken Sie auf **Erhöhung vorbereiten** und wählen Sie **Erhöhung auf die Vergleichsmiete**.
2. Geben Sie die neue Nettokaltmiete und die **Begründung** ein (zum Beispiel Feld und Wert des Mietspiegels). Die Anwendung zeigt den Höchstbetrag nach der Kappungsgrenze.
3. Schreiben und verschicken Sie die Erklärung, tragen Sie das Zugangsdatum ein und klicken Sie auf **Erklärung zugegangen**. Der Status wird **Zustimmung ausstehend**, und die Seite zeigt Zustimmungsfrist und Wirksamkeitsdatum.
4. Stimmt der Mieter zu, tragen Sie das Datum ein und klicken auf **Zugestimmt**: Die neue Miete gilt ab dem Wirksamkeitsdatum. Lehnt er ab, klicken Sie auf **Abgelehnt**.

Die Mieter können auch online zustimmen: **Zustimmung per Link einholen** neben der Erhöhung sendet das Erhöhungsverlangen an jeden Mieter; haben alle bestätigt, wird die Zustimmung eingetragen – siehe [Bestätigung per Link](confirmations.md#proof).

Termine: Die Zustimmungsfrist endet mit dem zweiten Monat nach Zugang, wirksam wird die Erhöhung zu Beginn des dritten Monats. Beispiel: Zugang am 10. März 2027 → Zustimmung bis **31. Mai 2027**, wirksam ab **1. Juni 2027**.

Sperrfristen: Eine Erklärung ist frühestens ein Jahr nach dem Wirksamwerden der letzten Erhöhung möglich; die neue Miete wirkt frühestens 15 Monate danach.

**Kappungsgrenze:** Innerhalb von drei Jahren darf die Miete um höchstens 20 % steigen – oder um 15 %, wo eine Landesverordnung gilt (bei der Liegenschaft eingestellt). Beispiel: Miete vor drei Jahren 700,00 €, aktuelle Miete 760,00 €, Grenze 20 %: höchstens 700,00 × 1,20 = 840,00 €, also höchstens **+80,00 €**. Modernisierungserhöhungen zählen nicht mit.

Die Vergleichsmiete selbst prüft die Anwendung nicht; dafür ist die Begründung da.

<!-- requirement 010, decision 32 -->

## Status einer Erhöhung {#status}

| Status                    | Bedeutung                                                   |
| ------------------------- | ----------------------------------------------------------- |
| **Entwurf**               | vorbereitet, noch nicht erklärt                             |
| **Zustimmung ausstehend** | Vergleichsmiete erklärt, Zustimmungsfrist läuft             |
| **Wirksam**               | die neue Miete gilt ab dem Wirksamkeitsdatum                |
| **Abgelehnt**             | der Mieter hat nicht zugestimmt                             |
| **Abgebrochen**           | die Erhöhung wurde aufgegeben; die Miete bleibt unverändert |

Ein Mietvertrag kann immer nur eine offene Erhöhung haben. Zum Ende der Zustimmungsfrist einer erklärten Erhöhung legt die Anwendung eine Aufgabe an.

<!-- decision 51 -->

## Gut zu wissen {#good-to-know}

- Liegt das Wirksamkeitsdatum in der Vergangenheit, bekommen die bereits gestellten Monate Korrekturen im Mieterkonto.
- Modernisierungserhöhungen (§ 559 BGB), die Kostenmiete geförderter Wohnungen und die Mietpreisbremse werden nicht berechnet; eine Modernisierungserhöhung erfassen Sie mit **Miete ändern** und dem Grund **Modernisierung**.
- Gerundet wird kaufmännisch auf den Cent.

<!-- decision 32 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

§ 557a BGB (Staffelmiete), § 557b BGB (Indexmiete), § 558 BGB (Vergleichsmiete und Kappungsgrenze), § 558b BGB (Zustimmung und Wirksamwerden). Eine Mieterhöhung braucht die Textform; die Anwendung erstellt den Brief, Sie verschicken ihn. Diese Hilfe ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Bestätigung per Link](confirmations.md)
- [Mietverträge](leases.md#rent)
- [Liegenschaften und Gebäude](properties.md#capping-limit)
- [Mieterkonto und Sollstellungen](charges.md#corrections)
