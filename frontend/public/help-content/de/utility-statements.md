# Nebenkostenabrechnungen

Einmal im Jahr bekommt jeder Mieter mit Vorauszahlungen eine Abrechnung der Nebenkosten: Die Kosten der Liegenschaft werden nach den vereinbarten Schlüsseln verteilt, der Anteil des Mieters wird mit den Vorauszahlungen verglichen, und es ergibt sich eine Nachzahlung oder ein Guthaben. Die Anwendung berechnet die Abrechnungen, erstellt die Schreiben, bucht die Salden und überwacht die Frist.

## Wer darf das? {#permissions}

- **Administratoren**, **Objektbetreuer**, **Sachbearbeiter** und **Buchhaltung** legen Abrechnungsläufe an, berechnen und prüfen sie, tragen Messdienstbeträge ein und erstellen die Schreiben.
- Einen Lauf abschließen, den Versand erfassen, eine neue Vorauszahlung übernehmen und eine Abrechnung korrigieren sind Freigaben: **Administratoren**, **Objektbetreuer** und **Buchhaltung**.

<!-- decision 71, requirement 022 -->

## Bevor Sie beginnen {#prerequisites}

- Alle [Rechnungen](bills.md) des Zeitraums sind mit Kostenart und Leistungszeitraum erfasst.
- Die [Umlageregeln](cost-types.md#rules) der Liegenschaft sind eingerichtet.
- [Zählerstände](meters.md) liegen für Beginn und Ende des Zeitraums und für Mieterwechsel vor.
- Die Zahl der [Personen](leases.md#persons) ist erfasst, wenn eine Kostenart nach Personen verteilt wird.
- Heizung: entweder die [Beträge vom Messdienst](external-cost-shares.md) oder die [Heizkostenberechnung](heating-costs.md).

## Einen Lauf anlegen und berechnen {#run}

**Buchhaltung** › **Abrechnungen** › **Nebenkostenabrechnungen** › **Neuer Abrechnungslauf**: Wählen Sie die Liegenschaft und den Zeitraum – einen beliebigen Zeitraum von höchstens zwölf Monaten, meist das vergangene Kalenderjahr – und klicken Sie auf **Starten**. Der Lauf öffnet sich als Ablauf in sechs Schritten; die Leiste oben zeigt jeden Schritt mit seinem Stand (erledigt, mit Hinweisen, neu berechnen), auf dem Telefon **Schritt 3 von 6 · Kosten und Schlüssel** mit einem Menü. **Weiter** führt zum nächsten Schritt, und der Lauf merkt sich, wie weit er gekommen ist; erledigte Schritte bleiben anklickbar. Die Liste der Läufe zeigt bei jedem Entwurf den Schritt („Schritt 4 von 6“).

### Schritt 1: Liegenschaft und Zeitraum {#step-1}

![Schritt 1: Liegenschaft und Zeitraum](utility-statements-step-1.png)

Liegenschaft und Zeitraum des Laufs. Sie lassen sich nicht ändern; sind sie falsch, löschen Sie den Lauf und legen Sie einen neuen an.

### Schritt 2: Vollständigkeit {#step-2}

![Schritt 2: Vollständigkeit](utility-statements-step-2.png)

Vor dem Berechnen prüft der Schritt den Lauf und listet in fünf Gruppen, was fehlt oder auffällt, jeweils mit dem Weg zur Behebung:

| Gruppe                      | Was geprüft wird                                                                                                                                                                                                                                                                                                                                                                                    | Behebung                                                                                                                                                                                                           |
| --------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| **Rechnungen je Kostenart** | eine Kostenart mit Rechnungen im Vorjahreszeitraum, aber keiner jetzt (Fehler); eine Summe, die sich um mehr als die Schwelle der [Plausibilitätsprüfungen](utility-statements.md#check) verändert hat, im Standard 20 % (Warnung); mögliche doppelte Rechnungen (Warnung); ein laufender [Vertrag](service-contracts.md#bills) ohne Rechnung im Zeitraum (Warnung); kein vorheriger Lauf (Hinweis) | **Rechnungen öffnen**                                                                                                                                                                                              |
| **Zählerstände**            | Einheiten ohne Zählerstände (Fehler); fehlende Stände am Anfang, am Ende, bei einem Mieterwechsel oder Zählertausch – mehr als 7 Tage vom nächsten Stand entfernt (Fehler, mit Zähler und Datum); innerhalb von 7 Tagen nach Tagen geschätzt (Warnung)                                                                                                                                              | **Zählerstand erfassen** öffnet die Stände des Zählers mit vorausgefülltem Datum; **Zählerstände bei Mietern anfragen** bittet die Mieter über das Portal um die Stände zum Ende des Zeitraums, fällig in 14 Tagen |
| **Personen**                | Mietverträge ohne Personenzahl, wenn eine Kostenart nach Personen verteilt wird (Fehler)                                                                                                                                                                                                                                                                                                            | **Personen erfassen** am Mietvertrag                                                                                                                                                                               |
| **Heizung**                 | Heizkosten ohne Messdienstbeträge oder Heizungseinstellung (Fehler); fehlender Brennstoffbestand zu Beginn oder Ende des Zeitraums bei Öl oder Pellets (Fehler); Beträge, die nicht zur Rechnung passen, oder fehlende Zähler (Warnung)                                                                                                                                                             | **Messdienstbeträge eintragen** (Schritt 3); für den Brennstoffbestand **Heizung öffnen** der Liegenschaft                                                                                                         |
| **Flächen und Schlüssel**   | Einheiten ohne Fläche oder Miteigentumsanteil (Fehler); Schlüssel ohne Grundlage (Warnung)                                                                                                                                                                                                                                                                                                          | **Öffnen** der Einheit oder Liegenschaft                                                                                                                                                                           |

Fehler müssen behoben werden – die Prüfung läuft bei jedem Aufruf neu – oder akzeptiert: **Mit Notiz akzeptieren** fragt, warum die Abrechnung trotzdem berechnet werden kann; die Notiz erscheint in Schritt 4 unter **Vor dem Berechnen akzeptiert** und im Verlauf des Laufs. **Weiter** ist möglich, sobald kein Fehler mehr offen ist; Warnungen und Hinweise dürfen bleiben.

Ein akzeptierter fehlender Zählerstand wird wie bisher nach Tagen aus den nächsten Ständen geschätzt; bei einem akzeptierten fehlenden Brennstoffbestand werden die Brennstoffrechnungen des Zeitraums als Verbrauch verwendet (siehe [Heizkosten](heating-costs.md#costs)). Auch das Abschließen – ebenso als Massenlauf – verlangt eine Prüfung ohne offene Fehler.

<!-- requirement 148, decision 388; requirement 213, decisions 603, 604 -->

### Schritt 3: Kosten und Schlüssel {#step-3}

![Schritt 3: Kosten und Schlüssel](utility-statements-step-3.png)

Die Rechnungen je Kostenart mit ihrem Anteil im Zeitraum und ihrem Umlageschlüssel, darunter die [Beträge vom Messdienst](external-cost-shares.md).

### Schritt 4: Berechnen und prüfen {#step-4}

![Schritt 4: Berechnen und prüfen](utility-statements-step-4.png)

**Berechnen** erstellt eine Abrechnung für jeden Mietvertrag mit Vorauszahlungen im Zeitraum und den Anteil des Eigentümers für Leerstand. Darunter stehen die Schritte der Heizkostenberechnung, die Hinweise – zum Beispiel fehlende Zählerstände, fehlende Personenzahlen oder Rechnungen ohne Schlüssel – und die [Plausibilitätsprüfungen](utility-statements.md#check). Beheben Sie sie und berechnen Sie erneut; ändern sich Kosten oder Anteile nach dem Berechnen, zeigt der Schritt **neu berechnen**.

### Schritt 5: Schreiben und Vorschau {#step-5}

![Schritt 5: Schreiben und Vorschau](utility-statements-step-5.png)

Je Mietvertrag eine Abrechnung mit Kosten, Vorauszahlungen und Saldo; eine Zeile öffnet die Abrechnung, ihr Schreiben und die [neue Vorauszahlung](utility-statements.md#prepayment).

### Schritt 6: Versenden {#step-6}

![Schritt 6: Versenden](utility-statements-step-6.png)

**Abschließen** schreibt den Lauf fest, danach versenden Sie die Abrechnungen – siehe [Abrechnungen, Schreiben und Versand](utility-statements.md#send). Anschließend sind alle Schritte nur noch lesbar.

<!-- decisions 42, 43, 387; requirements 015, 147 -->

Die Liste der Läufe lässt sich nach Liegenschaft durchsuchen, nach Liegenschaft, Jahr und Status (Entwurf, abgeschlossen) filtern und nach Liegenschaft, Zeitraum oder Frist sortieren.

## So wird eine Abrechnung berechnet {#calculation}

Für jede Kostenart gilt: Anteil des Mietvertrags = Kosten × Grundlage des Mietvertrags ÷ Gesamtgrundlage, je Zeile auf den Cent gerundet. Grundlagen sind Fläche × Tage, Personentage, Einheiten × Tage, Miteigentumsanteil × Tage, Verbrauch oder die direkt eingetragenen Beträge.

**Beispiel** – drei Wohnungen, Kalenderjahr 2027: A 60 m², 2 Personen; B 90 m², 3 Personen; C 50 m², 1 Person, Mieter bis 30. Juni (181 Tage), danach leer (184 Tage).

- **Grundsteuer 1.200,00 € nach Fläche (200 m²):** A 360,00 €, B 540,00 €, C 300,00 € – davon der Mieter 300,00 × 181 ÷ 365 = **148,77 €**, der Eigentümer für Leerstand **151,23 €**.
- **Wasser 900,00 € nach Personen:** A 2 × 365 = 730, B 3 × 365 = 1.095, C Mieter 181, C leer 1 × 184 = 184 Personentage (eine leere Einheit zählt mit einer Person), zusammen 2.190. A 300,00 €, B 450,00 €, C Mieter 900 × 181 ÷ 2.190 = **74,38 €**, Eigentümer **75,62 €**.
- **Abrechnung von C:** Grundsteuer 148,77 + Wasser 74,38 + Heizung laut Messdienst 402,75 = **625,90 €** Kosten; Vorauszahlungen 6 × 60,00 € = **360,00 €**; Nachzahlung **265,90 €**.

Vorauszahlungen sind die Vorauszahlungs-Sollstellungen des Zeitraums – wie gestellt, nicht wie bezahlt; nicht bezahlte Vorauszahlungen bleiben im Mieterkonto offen.

**Gemischter Schlüssel** – eine Wohnung mit 72 von 420 m² und 2 von 14 Personen das ganze Jahr (730 von 5.110 Personentagen), Wasser 3.285,00 € zu 50 % nach Fläche und zu 50 % nach Personen:

- Flächenteil 1.642,50 × 72 ÷ 420 = **281,57 €**, Personenteil 1.642,50 × 730 ÷ 5.110 = **234,64 €**, zusammen **516,21 €**. Jeder Teil steht als eigene Zeile in der Abrechnung, siehe [Gemischter Schlüssel](cost-types.md#mixed-key).

**Positionen:** Die Abrechnung fasst Kostenarten zu [Abrechnungspositionen](cost-types.md#positions) zusammen, zum Beispiel Wasserversorgung 1.825,00 € und Entwässerung 1.460,00 € zu „Wasser und Abwasser“. Jede Kostenart wird für sich gerundet (260,71 € + 208,57 €), die Position zeigt die Summe **469,28 €**.

<!-- decisions 39, 40, 46, 242, 243; requirements 015, 074 -->

## Plausibilität prüfen {#check}

Nach **Berechnen** zeigt Schritt 4 unter den Hinweisen zur Vollständigkeit die Gruppe **Plausibilität**: Werte, die auffallen und einen zweiten Blick verdienen. Es sind nur Hinweise; der Lauf lässt sich trotzdem abschließen.

![Plausibilitätshinweise in Schritt 4](utility-statements-check.png)

| Prüfung                     | Hinweis, wenn … (Voreinstellung)                                                                                                         |
| --------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------- |
| **Kostenart zum Vorjahr**   | die Kosten einer Kostenart mehr als 25 % über oder unter dem Vorjahr liegen                                                              |
| **Kostenart fehlt**         | eine Kostenart im Vorjahr Rechnungen hatte, in diesem Zeitraum aber keine                                                                |
| **Doppelte Rechnung**       | zwei Rechnungen desselben Lieferanten denselben Betrag haben und höchstens 7 Tage auseinanderliegen oder dieselbe Rechnungsnummer tragen |
| **Mietvertrag zum Vorjahr** | die Kosten eines Mietvertrags mehr als 30 % vom Vorjahr abweichen (nur bei zwölf Monaten in beiden Jahren)                               |
| **Vorauszahlungen**         | die Vorauszahlungen weniger als 70 % oder mehr als 130 % der Kosten decken                                                               |
| **Verbrauch**               | der Verbrauch je m² einer Einheit mehr als das 2-Fache oder weniger als das 0,3-Fache des Durchschnitts der Liegenschaft beträgt         |
| **Personen**                | eine vermietete Wohnung 0 Personen hat, während eine Kostenart nach Personen verteilt wird                                               |

- **Vorjahr** ist der letzte abgeschlossene Lauf der Liegenschaft, dessen Zeitraum zwölf Monate (± 31 Tage) früher endet. Ohne ihn entfallen die Vergleiche mit dem Vorjahr; ein Hinweis sagt das.
- Verglichen wird je Kostenart, nicht je Position; eine umbenannte Kostenart bleibt dieselbe.
- **Als geprüft markieren** hält mit einer optionalen Notiz fest, dass der Hinweis in Ordnung ist. Er bleibt sichtbar, mit Ihrem Namen und Datum; die Notiz steht im Änderungsprotokoll. **Zurücknehmen** hebt das auf.
- **Einstellungen:** **Einstellungen** › **Listen** › **Kostenarten für Nebenkostenabrechnungen**, Reiter **Prüfungen**. Dort schalten **Administratoren** und **Buchhalter** einzelne Prüfungen ab und ändern die Schwellen, auch ab welcher Veränderung das [Schreiben](utility-statements.md#letter) das Vorjahr markiert (3 %).

![Einstellungen der Prüfungen](utility-statements-check-settings.png)

<!-- decision 245; requirement 076 -->

## Abrechnungen, Schreiben und Versand {#send}

1. **Abschließen** schreibt den Lauf fest; danach lässt er sich nicht mehr berechnen.
2. Schritt 6 **Versenden** zeigt jede Abrechnung mit Kosten, Vorauszahlungen und Saldo. **Schreiben (PDF)** oder **Alle Schreiben (PDF)** erstellt die Schreiben; sie werden bei den Mietverträgen gespeichert.
3. Verschicken Sie das Schreiben und klicken Sie auf **Versand erfassen** mit dem Datum – oder auf **Per E-Mail senden**, das den heutigen Tag als Versanddatum erfasst.

Wenn der Versand erfasst ist,

- wird eine **Nachzahlung** zur Sollstellung, fällig 30 Tage später;
- wird ein **Guthaben** zu einer negativen Sollstellung. Das Schreiben kündigt die Überweisung auf das Konto des Mieters an; überweisen Sie das Guthaben und erfassen Sie die Zahlung. Ohne Überweisung wird es mit den nächsten Mieten verrechnet;
- wird die Abrechnung im Mieterportal freigegeben.

Kommt die E-Mail nicht an, zeigt die Abrechnung **E-Mail nicht zugestellt**. Verschicken Sie das Schreiben dann per Post und wählen Sie im Menü der Abrechnung **Per Post verschickt** – oder senden Sie die E-Mail mit korrigierter Adresse noch einmal. Versanddatum und Sollstellung bleiben unverändert.

<!-- decisions 44, 92; requirement 016 -->

### Das Schreiben {#letter}

Das Schreiben stellt das Ergebnis an den Anfang und lässt sich mit dem Taschenrechner nachprüfen. Es hat bis zu vier Seiten:

1. **Ergebnis:** Nachzahlung (bitte bis 30 Tage nach dem Datum des Schreibens überweisen) oder Guthaben (wird auf das Konto des Mieters überwiesen; fehlt die IBAN, bittet das Schreiben um die Bankverbindung), daneben Kosten, Vorauszahlungen und die Kosten des Vorjahres. Ein Satz nennt die Veränderung zum Vorjahr und die Position mit der größten Veränderung in Euro. Darunter stehen die Zahlungsdaten und die neue Vorauszahlung mit bisherigem und neuem Betrag.
2. **Betriebskosten:** eine Zeile je [Abrechnungsposition](cost-types.md#positions) mit Kosten des Hauses, Anteilen des Hauses, Anteilen des Mieters, seinem Betrag und dem Vorjahr; Veränderungen ab 3 % sind markiert (einstellbar, siehe [Plausibilität prüfen](utility-statements.md#check)). Darunter steht in einem Satz je Schlüssel, was die Verteilung bedeutet, und die Daten des Mieters (Fläche, Personen, Mietzeit).
3. **Heizung und Warmwasser** (nur mit Heizkosten): Kosten der Heizanlage, Anteil des Warmwassers, die Rechnung für Heizung und Warmwasser als Formel „Kosten ÷ alle Anteile × Ihre Anteile“, die CO₂-Aufteilung und die Zähler des Mieters. Rechnet ein Messdienst ab, steht hier sein Betrag mit dem Hinweis auf seine beigefügte Abrechnung.
4. **Steuerbescheinigung und Erklärungen:** die Arbeitskosten nach § 35a EStG getrennt in haushaltsnahe Dienstleistungen (Reinigung, Garten, Hauswart, Straßenreinigung, Wäschepflege) und Handwerkerleistungen (alle übrigen), danach Erklärungen zu Zeitraum, Vorauszahlungen, Belegeinsicht und der Einwendungsfrist sowie die Ansprechperson der Liegenschaft und – wenn der Mieter es nutzt – das Mieterportal.

![Seite 1: Ergebnis](utility-statements-letter-1.png)

![Seite 2: Betriebskosten](utility-statements-letter-2.png)

![Seite 3: Heizung und Warmwasser](utility-statements-letter-3.png)

![Seite 4: Steuerbescheinigung und Erklärungen](utility-statements-letter-4.png)

- Die Bilder zeigen ein erfundenes Beispiel: eine Wohnung mit 72 von 420 m², zwei Personen, das ganze Jahr.
- Außerhalb Deutschlands entfallen die Steuerbescheinigung, die Hinweise auf die Heizkostenverordnung und die Einwendungsfrist.
- Hat Ihre Organisation die Vorlage des Schreibens geändert, bleibt ihre Fassung; die Vorlagenliste zeigt dann eine neuere mitgelieferte Fassung an, siehe [Vorlagen](templates.md#documents).

<!-- decision 244; requirement 075 -->

## Neue Vorauszahlung {#prepayment}

Jede Abrechnung schlägt eine neue monatliche Vorauszahlung vor: Kosten ÷ 12, auf volle Euro aufgerundet. **Vorauszahlung übernehmen** legt eine neue Miete ab dem übernächsten Monat nach dem Versand an.

Spätere Mieten mit den bisherigen Vorauszahlungen – zum Beispiel im Voraus erfasste Staffeln einer Staffelmiete – übernehmen die neuen Vorauszahlungen ebenfalls; eine spätere Miete mit eigenen Vorauszahlungen behält diese. <!-- requirement 222, decision 641 -->

<!-- decision 45 -->

## Korrekturen {#correction}

Eine versandte Abrechnung wird nie geändert. **Korrigieren** berechnet sie mit den aktuellen Rechnungen und Beträgen als neue Fassung mit neuem Schreiben; die Differenz zur ersten Fassung wird eine Korrektur-Sollstellung.

<!-- decision 47 -->

## Fristen {#deadlines}

**Abrechnungsfristen** listet jede Liegenschaft mit dem letzten abgelaufenen Zeitraum, der Frist – zwölf Monate nach Ende des Zeitraums – und wie viele Abrechnungen versandt sind. Drei Monate vor der Frist wechselt der Status auf **Frist naht**, und die Anwendung legt eine Aufgabe an.

Abrechnungen, deren E-Mail nicht zugestellt wurde, zählen nicht als versandt: Die Frist bleibt offen, bis die E-Mail verschickt ist oder Sie **Per Post verschickt** erfassen. Entscheidend ist, wann die Abrechnung beim Mieter ankommt. <!-- requirement 209, decision 592 -->

Wird die Abrechnung eines Wohnraummietvertrags nach der Frist versandt, kann eine Nachzahlung nicht mehr gefordert werden: Es entsteht keine Sollstellung, und die Abrechnung zeigt „Nach Fristablauf versandt“. Guthaben werden trotzdem ausgezahlt. Bei Gewerbe ist es nur ein Hinweis.

Beispiel: Zeitraum 2027 → Frist 31. Dezember 2028. Versand am 2. Januar 2029 mit einer Nachzahlung von 265,90 € → keine Sollstellung.

<!-- decision 48 -->

## Gut zu wissen {#good-to-know}

- Abrechnungen und ihre E-Mails werden in der Korrespondenzsprache des (ersten) Mieters geschrieben; siehe [Sprachen](templates.md#languages).
- Pauschalen werden nicht abgerechnet: Mietverträge mit Betriebskostenpauschale und ohne Vorauszahlungen bekommen keine Abrechnung.
- Gerundet wird je Zeile; die Summe ist die Summe der Zeilen; Rundungsdifferenzen werden nicht umverteilt.
- Der Leerstandsanteil des Eigentümers erscheint als „Eigentümeranteil (Leerstand)“ und in der Eigentümerabrechnung.
- Abrechnungen für viele Liegenschaften auf einmal lassen sich als Massenlauf vorbereiten.

<!-- decisions 43, 46, 88 -->

- **Benachrichtigungen:** Vier Wochen vor der Frist einer Abrechnung wird der Verantwortliche der Liegenschaft erinnert (sonst alle, die Abrechnungen erstellen). Siehe [Benachrichtigungen](notifications.md#occasions).
- **Erklärung für Mieter:** Schreiben an Mieter mit Portalzugang enthalten einen Satz mit dem Link zur Portalhilfe, die die Abrechnung Schritt für Schritt erklärt (Entscheidung 389).

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

§ 556 Abs. 3 BGB: Die Abrechnung muss dem Mieter spätestens zwölf Monate nach Ende des Abrechnungszeitraums zugehen; danach sind Nachforderungen ausgeschlossen, es sei denn, der Vermieter hat die Verspätung nicht zu vertreten. § 560 Abs. 4 BGB: Nach einer Abrechnung können beide Seiten die Vorauszahlungen auf eine angemessene Höhe anpassen. § 35a EStG: Mieter können Arbeitskosten haushaltsnaher Dienstleistungen absetzen. Diese Hilfe ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Touren der Seiten](getting-started.md#page-tours) – in der Hilfe unter **Touren der Seiten**: diese Seite in wenigen Schritten
- [Rechnungen](bills.md)
- [Heizkosten](heating-costs.md)
- [Mieterkonto und Sollstellungen](charges.md)
