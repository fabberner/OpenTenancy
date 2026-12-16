# Mietverträge

Ein Mietvertrag hält fest, wer welche Einheiten ab wann zu welcher Miete mietet, mit welcher Kaution und wie viele Personen dort wohnen. Sollstellungen, Zahlungen, Mahnwesen, Mieterhöhungen und die Nebenkostenabrechnung bauen darauf auf.

## Wer darf das? {#permissions}

- **Administratoren**, **Objektbetreuer** und **Sachbearbeiter** legen Mietverträge an und ändern Mieter, Miete, Kaution und Übergabeprotokolle.
- Eine Mieterhöhung zu erklären und die Zustimmung des Mieters zu erfassen ist eine Freigabe: nur **Administratoren** und **Objektbetreuer**.
- **Buchhaltung** und **Nur lesen** sehen die Mietverträge. Mietverträge einer archivierten Liegenschaft können nicht geändert werden.

<!-- decisions 19, 71; requirement 022 -->

## Die Liste der Mietverträge {#list}

**Mietverträge** im Menü listet alle Mietverträge mit Mietern, Liegenschaft, Einheiten, Zeitraum, Status und aktueller Miete. Der Reiter **Wiedervermietung** daneben enthält die Inserate freier Einheiten.

![Liste der Mietverträge](leases-list.png)

- Suchen Sie nach Mieter, Liegenschaft, Einheit oder Verwendungszweck; filtern Sie nach **Status** (mehrere gleichzeitig, zum Beispiel „Aktiv“ und „Zukünftig“) und **Liegenschaft**; sortieren Sie nach Mieter, Liegenschaft oder Mietzeit.
- **Mietanpassungen** oben führt zur Übersicht möglicher Mieterhöhungen (siehe [Mietanpassungen](rent-adjustments.md)).

**Exportieren** speichert die Liste mit Suche, Filtern und Sortierung als Excel oder CSV; siehe [Exportieren](reports.md#export).

## Einen Mietvertrag anlegen {#create}

Ein neuer Mietvertrag entsteht in vier Schritten; **Weiter** prüft die Angaben des Schritts, **Zurück** behält alles Eingegebene.

1. **Liegenschaft und Einheiten:** Klicken Sie auf **Neuer Mietvertrag** und wählen Sie die **Liegenschaft** und eine oder mehrere ihrer **Einheiten** – zum Beispiel die Wohnung und einen Stellplatz.

   ![Schritt 1: Liegenschaft und Einheiten](leases-form-units.png)

2. **Zeitraum und Konditionen:** **Beginn** und – bei einem befristeten Vertrag – **Ende**, **Nutzung** (Wohnraum oder Gewerbe), **Mietart** (normale Miete, Indexmiete oder Staffelmiete), **Kündigungsfrist (Monate)**, Fälligkeit der Miete und, falls bekannt, Vertragsdatum, Schlüsselübergabe und Einzug. Bei einer Indexmiete außerdem die Indexbasis (Monat und Wert).

   ![Schritt 2: Zeitraum und Konditionen](leases-form-terms.png)

3. **Mieter, Miete und Kaution:** die **Mieter**, die Miete als **Positionen** (Nettokaltmiete, Betriebskostenvorauszahlung, Heizkostenvorauszahlung, Stellplatz usw.), die **Kaution** und die Zahl der **Personen**. Bei einer Staffelmiete folgen auf die Positionen die **Mietstaffeln**: Mit **Staffel hinzufügen** erfassen Sie jede Staffel mit **Ab** und **Neue Nettokaltmiete** (siehe [Staffelmiete](rent-adjustments.md#stepped)).

   ![Schritt 3: Mieter, Miete und Kaution](leases-form-tenants.png)

4. **Prüfen:** Die Zusammenfassung zeigt Liegenschaft, Einheiten, Zeitraum, Mieter, Miete, Mietstaffeln und Kaution. Kreuzen Sie **Gleich aktivieren** an, um den Vertrag sofort zu starten; sonst wird er als Entwurf gespeichert. Klicken Sie auf **Mietvertrag anlegen**.

   ![Schritt 4: Prüfen](leases-form-check.png)

Lehnt die Anwendung eine Angabe ab – zum Beispiel weil die Einheit im Zeitraum schon vermietet ist –, springt der Assistent zum Schritt mit dem Feld.

<!-- requirement 138, decision 371 -->

![Mietstaffeln einer Staffelmiete](leases-form-steps.png)

Einen Entwurf können Sie später vervollständigen und mit **Aktivieren** auf der Seite des Mietvertrags starten. Nur aktivierte Mietverträge bekommen Sollstellungen und einen Verwendungszweck und zählen für den Leerstand.

## Status {#status}

| Status        | Bedeutung                                  |
| ------------- | ------------------------------------------ |
| **Entwurf**   | noch nicht aktiviert; keine Sollstellungen |
| **Zukünftig** | aktiviert, beginnt nach heute              |
| **Aktiv**     | läuft heute                                |
| **Endet**     | ein Ende in der Zukunft ist eingetragen    |
| **Beendet**   | das Ende ist vorbei                        |

## Die Seite des Mietvertrags {#detail}

![Seite eines Mietvertrags](leases-detail.png)

Über den Reitern sehen Sie immer die Mieter, den Status, die Aktionen und Warnungen (zum Beispiel eine Kaution über der Grenze). Die Seite ist in Bereiche mit ihren Reitern gegliedert:

- **Übersicht** – **Übersicht** (Zeitraum, Ein- und Auszugsdaten, Verwendungszweck, Kaution und Zahl der Personen) und **Mieter und Bürgen**.
- **Finanzen** – **Miete** (Miete mit Verlauf und Mieterhöhungen) und **Mietkonto** (Sollstellungen, Zahlungen, Saldo – nicht bei Entwürfen; siehe [Einnahmen und Ausgaben](charges.md#direction)).
- **Betrieb** – **Zähler und Übergaben**, **Aufgaben**, **Prozesse** (Checklisten wie „Kündigung und Auszug“, siehe [Prozesse](processes.md)).
- **Akte** – **Dokumente** und **Kommunikation**.

Die Namen der Einheiten öffnen ihre eigene Seite mit allen Mietverträgen und Leerstandszeiten der Einheit, siehe [Die Einheitenseite](units.md#unit-page).

Administratoren und Objektbetreuer öffnen die Historie mit **Historie** unter dem Titel.

Der offene Reiter steht in der Adresse: Neu laden behält ihn, und Links von anderen Seiten – zum Beispiel aus dem Mahnwesen – öffnen direkt das **Mietkonto**.

**Weitere Aktionen** › **Termin planen** öffnet einen neuen Termin zum Mietvertrag mit der Anschrift der Liegenschaft und den aktuellen Mietern, siehe [Einen Termin anlegen](calendar.md#create).

<!-- decision 132; requirement 216 -->

## Mieter und Bürgen {#parties}

- **Hinzufügen** im Abschnitt **Mieter und Bürgen** fügt einen Mieter oder Bürgen aus Ihren Kontakten hinzu, auf Wunsch mit Zeitraum (**Von**, **Bis**).
- Zieht einer von mehreren Mietern aus, tragen Sie **Bis** ein, statt die Person zu entfernen; so bleibt der Verlauf vollständig.
- Ein aktiver Mietvertrag braucht mindestens einen Mieter. Ist heute kein Mieter eingetragen, warnt die Seite: „Der Mietvertrag läuft, aber heute ist kein Mieter eingetragen“.

## Miete und Mietänderungen {#rent}

Die Miete besteht aus Positionen (Nettokaltmiete, Vorauszahlungen, Pauschale, Stellplatz, Möblierungs- oder Untermietzuschlag, Sonstiges). Gesamtbetrag und **Nettokaltmiete pro m²** werden zur Information angezeigt.

- **Miete ändern** erfasst eine neue Miete ab einem Datum, mit Grund: Vereinbarung, Modernisierung oder Anpassung der Vorauszahlungen. Die bisherige Miete endet am Vortag.
- Staffeln einer Staffelmiete erfassen Sie mit dem Mietvertrag – beim Anlegen oder mit **Bearbeiten** – und sie erscheinen hier mit dem Grund **Mietstaffel**. Staffeln, die schon gelten, ändern Sie mit **Miete ändern**. <!-- requirement 222, decision 642 -->
- Index- und Vergleichsmieterhöhungen bereiten Sie auf der Seite des Mietvertrags unter **Mieterhöhungen** vor (siehe [Mietanpassungen](rent-adjustments.md)).
- Änderungen für bereits gestellte Monate werden zu Korrekturen im [Mieterkonto](charges.md#corrections).

**Vorauszahlung oder Pauschale?** Bei einer Betriebskosten*vorauszahlung* bekommt der Mieter jedes Jahr eine Nebenkostenabrechnung; mit einer _Pauschale_ sind die Nebenkosten abgegolten, eine Abrechnung gibt es nicht.

<!-- decisions 24, 25, 43 -->

## Fälligkeit der Miete {#rent-due}

Nach dem Gesetz ist die Miete im Voraus fällig, spätestens am dritten Werktag des Monats (§ 556b BGB); bei Liegenschaften außerhalb Deutschlands am Ersten des Monats. Vereinbart der Mietvertrag einen anderen Termin, wählen Sie ihn im Mietvertragsformular unter **Fälligkeit der Miete**:

| Auswahl                        | Beispiel für Dezember 2026 |
| ------------------------------ | -------------------------- |
| **Standard (gesetzlich)**      | 3. Dezember (Deutschland)  |
| **Am … Werktag des Monats**    | 1. Werktag: 1. Dezember    |
| **Am … Tag des Monats** (1–28) | Tag 15: 15. Dezember       |
| **Am letzten Tag des Monats**  | 31. Dezember               |

Werktage sind Montag bis Freitag, in Deutschland ohne die bundesweiten Feiertage. Die Seite des Mietvertrags zeigt die Fälligkeit unter **Fälligkeit der Miete**.

Eine neue Fälligkeit gilt für die Monate, die noch keine Sollstellung haben, und für eine noch nicht fällige, unbezahlte Sollstellung des laufenden Monats. Bereits fällige Monate behalten ihr Datum – Mahnwesen und Kontoverlauf bleiben unverändert.

<!-- decision 220, requirement 066 -->

## Kaution {#deposit}

Der Abschnitt **Kaution** enthält die Art (Barkaution, Sparbuch, Bankbürgschaft, Kautionsversicherung), den Betrag, Bank oder Versicherer, die IBAN des Kautionskontos und wann sie eingegangen (**Erhalten am**) und zurückgezahlt wurde.

- Die vereinbarte Kaution wird im Mieterkonto zu einer Sollstellung der Art Kaution, fällig zum Beginn des Mietvertrags. Eine Barkaution oder ein Sparbuch kann in **Raten** (1–3) gezahlt werden: Die erste ist zum Beginn des Mietvertrags fällig, die weiteren mit der zweiten und dritten Monatsmiete; die letzte Rate übernimmt die restlichen Cent. Bei Wohnraum in Deutschland darf der Mieter in drei Raten zahlen (§ 551 Abs. 2 BGB).
- Ändern Sie später den Betrag oder die Zahl der Raten, ändern sich nur Raten, die noch nicht vollständig bezahlt sind: Eine bezahlte Rate behält ihren Betrag, eine teilweise bezahlte mindestens das Bezahlte, der Rest wird auf die übrigen Raten verteilt. Beispiel: 3 × 680,00 €, Februar bezahlt, März offen; im März auf 2 Raten geändert: Februar bleibt 680,00 €, März wird 1.360,00 €, eine Rate im April gibt es nicht.
- Wird die Kaution unter das bereits Bezahlte gesenkt, wird die zuletzt bezahlte Rate gesenkt und der Unterschied wird Guthaben auf dem Mieterkonto, das die nächsten Sollstellungen bezahlt. Für eine Erstattung nutzen Sie die [Kautionsabrechnung](leases.md#deposit-settlement) oder eine manuell erfasste Zahlung.
- Bankbürgschaften und Kautionsversicherungen sind Urkunden: Sie bekommen keine Sollstellung und gelten nur mit Datum als erhalten.
- Unter den Kautionsdaten sehen Sie **Erhalten**, die **Zinsen** und das **Guthaben**. Mit **Zinsen erfassen** tragen Sie die dem Kautionskonto gutgeschriebenen Zinsen ein, zum Beispiel einmal im Jahr aus dem Kontoauszug.
- Die Kaution ist keine Einnahme; sie erscheint nicht in der [Steuerübersicht](tax-overview.md).
- **Buchhaltung** › **Einnahmen** › **Kautionen** listet alle Kautionen mit Mietvertrag, Art, vereinbartem und erhaltenem Betrag, Zinsen, Guthaben und Status, mit Summen je Liegenschaft, Filtern und Export. Das Guthaben ist dort, was Sie noch verwahren: nichts mehr, sobald eine Kaution zurückgezahlt oder einbehalten ist, der Einbehalt, solange eine Abrechnung ihn hält.

![Übersicht der Kautionen](leases-deposits.png)

<!-- decisions 241, 608; requirements 072, 214 -->

## Kautionsabrechnung {#deposit-settlement}

Nach dem Ende des Mietvertrags oder sobald der Auszug erfasst ist, öffnet **Kaution abrechnen** die Abrechnung in fünf Schritten:

1. **Guthaben:** die erhaltene Kaution einschließlich Zinsen.
2. **Offene Posten:** Die offenen Posten des Mieterkontos sind als Abzug vorgeschlagen; entfernen Sie den Haken oder verringern Sie den Betrag.
3. **Weitere Abzüge:** zum Beispiel ein Schaden, mit Grund und Betrag.
4. **Einbehalt:** ein Betrag für eine noch ausstehende Nebenkostenabrechnung, mit Grund.
5. **Ergebnis:** die Auszahlung = Guthaben − Abzüge − Einbehalt und das Konto der Auszahlung.

**Entwurf speichern** hält die Abrechnung für später fest. **Abschließen** (Buchhaltung, Verwalter und Administratoren) verrechnet die Abzüge mit der Kaution – die offenen Posten sind dann bezahlt und das Mahnwesen endet für sie; weitere Abzüge werden vorher zu Sollstellungen – und erstellt das Schreiben **Kautionsabrechnung** an alle Mieter. Die Auszahlung überweisen Sie selbst; die Anwendung vermerkt sie an der Kaution.

**Beispiel:** 2.040,00 € Kaution plus 3,12 € Zinsen = 2.043,12 €; offene Miete 450,00 € und ein Schaden von 280,00 € werden verrechnet, 300,00 € für die ausstehende Nebenkostenabrechnung einbehalten: Auszahlung 1.013,12 €.

![Kautionsabrechnung, Ergebnis](leases-deposit-settlement.png)

Liegt die Nebenkostenabrechnung vor, verrechnet **Einbehalt freigeben** ihre Nachzahlung und zahlt den Rest aus – im Beispiel bleiben nach einer Nachzahlung von 186,40 € noch 113,60 € zur Auszahlung – und erstellt ein zweites Schreiben. Das geht nur einmal.

- Abzüge über dem Guthaben: Die Auszahlung ist 0 €, der Rest bleibt auf dem Mieterkonto offen und das Mahnwesen greift.
- Bei einer Bankbürgschaft oder Kautionsversicherung hält die Abrechnung fest, wann die Urkunde zurückgegeben wurde oder welcher Anspruch gegen den Bürgen geltend gemacht wurde.
- Das Schreiben nennt § 551 BGB nur für Liegenschaften in Deutschland.

<!-- decision 241, requirement 072 -->

- Bei Wohnraum zeigt eine Kaution über drei Nettokaltmieten die Warnung „Die Kaution übersteigt drei Nettokaltmieten (§ 551 BGB)“. Gespeichert wird sie trotzdem, weil die Anwendung nicht jede Sondervereinbarung kennen kann.

## WBS-Prüfung bei geförderten Wohnungen {#wbs-check}

Eine öffentlich geförderte Wohnung darf nur an einen Haushalt mit Wohnberechtigungsschein (WBS) vermietet werden. Bei Mietverträgen geförderter Wohnungen vergleicht die Anwendung die WBS der Mieter – Dokumente der Kategorie „Wohnberechtigungsschein (WBS)" mit ihren Angaben, siehe [Gültigkeit und Erinnerungen](documents.md#validity) – mit dem Mietvertrag und zeigt über den Reitern eine Warnung, wenn

- kein Mieter einen WBS hat,
- kein WBS zum Vertragsdatum gültig ist (ohne Vertragsdatum: zum Mietbeginn),
- der WBS für weniger Personen gilt, als der Mietvertrag Personen hat, oder
- die Wohnung mehr Zimmer oder mehr Fläche hat, als der WBS erlaubt.

Ein passender WBS eines Mieters genügt. Die Prüfung warnt nur – Sie können den Mietvertrag trotzdem speichern und aktivieren. Ein Warnsymbol in der Liste der Mietverträge kennzeichnet laufende Mietverträge mit Warnungen, und die Anwendung legt die Aufgabe „WBS des Mietvertrags … prüfen" an, fällig zum Vertragsdatum. Mietverträge, die nach dem Ende der Bindung beginnen, werden nicht geprüft.

![Warnung der WBS-Prüfung](leases-wbs-check.png)

<!-- requirement 048, decisions 140, 141 -->

## Freistellung des Wohnungsamts {#exemption}

Hat das Wohnungsamt die Vermietung ohne passenden WBS erlaubt, klicken Sie neben der Warnung auf **Freistellung erfassen** und geben Datum, Begründung und – falls Sie ihn zum Mietvertrag hochgeladen haben – den Bescheid an. Die Warnungen und die Aufgabe verschwinden; der Mietvertrag zeigt stattdessen die Freistellung. **Löschen** bringt die Warnungen zurück.

<!-- decision 142 -->

<!-- decisions 21, 22 -->

## Zahl der Personen {#persons}

Unter **Personen** erfassen Sie, wie viele Menschen ab einem Datum in der Wohnung leben. Die Nebenkostenabrechnung verwendet das für Kosten, die nach Personen umgelegt werden; Änderungen im Jahr werden tageweise berücksichtigt.

<!-- decision 36, decision 39 -->

## Mitbewohner {#occupants}

Der Abschnitt **Mitbewohner und Erlaubnisse** im Reiter mit den Mietern listet die Personen, die in der Wohnung leben, ohne Vertragspartei zu sein – Ehegatte, Partner, Kinder oder andere. Mieter melden sie im Portal als Anfrage; Sie können sie auch mit **Mitbewohner erfassen** eintragen (Vorname, Nachname, Beziehung, Einzugsdatum). Ein Geburtsdatum wird nicht erfasst.

- Ein Einzug erhöht ab diesem Tag die Personenzahl, die der Umlageschlüssel „Personen“ der Nebenkostenabrechnung verwendet; ein Auszug senkt sie ab dem Folgetag.
- Partner, andere Angehörige und andere Personen brauchen die Erlaubnis des Vermieters (§ 540 BGB). Wird eine solche Person eingetragen, schreibt die Anwendung das Schreiben „Erlaubnis zur Aufnahme einer Person“, legt es beim Mietvertrag ab und gibt es für die Mieter frei.

![Mitbewohner und Erlaubnisse](leases-occupants.png)

Beispiel: zwei Mieter; ein Partner zieht am 01.07.2027 ein. Ab dann hat der Vertrag drei Personen, in der Abrechnung 2027 zählen also 2 × 181 + 3 × 184 = 914 Personentage statt 730.

Meldet ein Mieter einen Mitbewohner im Portal, zeigt die Prüfung der Anfrage die Mitbewohner jetzt, „2 Personen seit 01.01.2025“ und „Ab 01.07.2027: 3 Personen“. Bei einem Auszug gilt die Änderung ab dem Folgetag; endet der Mietvertrag vorher, steht dort „Keine Änderung – der Mietvertrag endet vorher“.

<!-- requirement 061, decisions 174, 175; requirement 220 -->

## Untervermietungserlaubnis {#sublease}

Mieter beantragen die Erlaubnis zur Untervermietung im Portal (Umfang, Untermieter, Zeitraum, Grund). Entscheiden dürfen nur Administratoren und Objektbetreuer, weil die Erlaubnis eine Erklärung des Vermieters ist.

1. Solange die Anfrage offen ist, zeigt ihre Seite die Miete des Mietvertrags (aktuelle Miete, gesamt), die Fläche, die Personenzahl und die früheren Untervermietungen. Überschneidet sich eine erteilte Erlaubnis mit dem beantragten Zeitraum, erscheint ein Hinweis, zum Beispiel „Überschneidet sich mit der Erlaubnis für Ana Lima vom 01.03.2027 bis 31.08.2027.“
2. **Genehmigen** schreibt das Schreiben „Erlaubnis zur Untervermietung“ mit den von Ihnen eingetragenen **Auflagen der Erlaubnis**. Ein **Hinweis zum Zuschlag** – zum Beispiel „Untermietzuschlag von 50,00 € monatlich ab dem 01.09.2027 (§ 553 Abs. 2 BGB)“ – steht im Schreiben als eigener Absatz nach den Auflagen und wird bei der Erlaubnis aufgeführt. **Ablehnen** schreibt das Schreiben „Ablehnung der Untervermietung“ mit Ihrem Grund.
3. Beide Schreiben werden beim Mietvertrag abgelegt, für die Mieter freigegeben und unter **Erlaubnisse** aufgeführt. Eine Aufgabe erinnert vor dem Ende einer befristeten Erlaubnis.
4. Ein Zuschlag wird nicht automatisch gebucht. Auf der genehmigten Anfrage öffnet **Untermietzuschlag erfassen** die Mietänderung des Mietvertrags mit der aktuellen Miete, einer Zeile **Untermietzuschlag** ohne Betrag und dem Beginn der Untervermietung; tragen Sie den Betrag ein und speichern Sie. Erst beim Speichern wird etwas gespeichert.

![Untervermietung prüfen](requests-sublease.png)

<!-- decision 176; requirement 220, decisions 630, 631 -->

## Wohnungsgeberbestätigung {#landlord-confirmation}

Innerhalb von zwei Wochen nach dem Einzug bestätigt der Wohnungsgeber den Einzug gegenüber der Meldebehörde (§ 19 BMG). **Wohnungsgeberbestätigung** im Abschnitt **Mitbewohner und Erlaubnisse** – oder die Genehmigung einer Anfrage des Mieters – erstellt sie mit:

- dem Wohnungsgeber: die Eigentümer der Wohnung mit Anschrift, „vertreten durch“ Ihre Organisation;
- Ein- oder Auszug mit Datum und der Anschrift der Wohnung;
- den Namen der Personen, die Sie unter den Mietern und erfassten Mitbewohnern auswählen.

Die Bestätigung wird beim Mietvertrag als **Bestätigung** abgelegt und für die Mieter freigegeben; eine englische Bestätigung erhält zusätzlich die deutsche Fassung für das Amt. Ohne erfassten Eigentümer kann sie nicht erstellt werden. Eine Aufgabe erinnert 14 Tage nach einem Einzugsdatum, wenn noch keine Bestätigung vorliegt.

Bittet ein Mieter im Portal um die Bestätigung eines Einzugs, zeigt die Prüfung die Frist mit den verbleibenden Tagen: Bei einem Einzug am 10.07.2027 steht dort am 19.07.2027 „Bei der Meldebehörde fällig bis 24.07.2027 … – noch 5 Tage“, am 26.07.2027 „– 2 Tage überfällig“ (hervorgehoben). Ein Auszug zeigt keine Frist: Eine Abmeldung ist nur nötig, wenn der Mieter ins Ausland zieht und keine neue Wohnung in Deutschland bezieht (§ 17 Abs. 2 BMG).

<!-- requirement 220, decision 632 -->

<!-- decisions 177, 178 -->

## Den Mietvertrag erstellen {#contract}

Aus den Daten des Mietvertrags erstellt die Anwendung den Vertrag als PDF – auch für Entwürfe und künftige Mietverträge. Die Vorlage richtet sich nach der [Rechtsordnung](jurisdictions.md) der Liegenschaft: Für Deutschland gibt es einen vollständigen Mustervertrag, für Österreich und die Schweiz ein Grundgerüst ohne rechtlich geprüften Text.

1. Öffnen Sie den Mietvertrag und den Reiter **Dokumente**. Klicken Sie im Abschnitt **Mietvertrag** auf **Mietvertrag erstellen**.
2. **Daten prüfen:** Vermieter (die Eigentümer, vertreten durch Ihre Verwaltung), Mieter und Mieträume. Fehlt etwas – zum Beispiel ein Eigentümer oder die Fläche einer Wohnung –, nennt der Assistent es; ergänzen Sie es dort, wo es hingehört.
3. **Klauseln:** Wählen Sie die Wahlklauseln. Befristung, Index- und Staffelmiete ergeben sich aus dem Mietvertrag; bei einem Enddatum wählen Sie den **Grund der Befristung**. **Schönheitsreparaturen durch den Mieter** gibt es nur, wenn die Wohnung renoviert übergeben wird.
4. **Zustand und Schlüssel:** Zustand bei Übergabe, eine Beschreibung, die Ausstattung (aus den Bauteilen der Einheit vorgeschlagen) und die Schlüssel.
5. **Anlagen:** Hausordnung (Dokumentkategorie **Hausordnung**; die aktuelle [Hausordnung der Liegenschaft](properties.md#house-rules) ist vorgewählt), Energieausweis und Übergabeprotokoll, sofern als PDF gespeichert; auf Wunsch eine **englische Übersetzung**.
6. **Vorschau** zeigt das PDF, **Erstellen** speichert es als Dokument des Mietvertrags.

Nach der Unterschrift klicken Sie beim Vertrag auf **Unterschrieben am …**: Das Datum wird das Vertragsdatum des Mietvertrags, wenn es noch keines hat. Laden Sie den unterschriebenen Scan als Dokument hoch. Danach ändern Sie den Vertrag nur noch mit **Nachtrag schreiben**.

![Mietvertrag erstellen](leases-contract-wizard.png)

![Mietvertrag am Mietvertrag](leases-contract-section.png)

- Beträge, Quadratmeterpreis, Kautionsraten und die Grenze der Kleinreparaturen (8 % der Jahresgrundmiete) berechnet die Anwendung; die Vorlage zeigt sie nur.
- Bis zur Unterschrift erstellt jeder neue Lauf eine neue Fassung; die ältere bleibt als Dokument erhalten.
- Den Vertrag erstellen nur Benutzer, die Briefe schreiben und persönliche Daten sehen dürfen (Administratoren, Objektbetreuer, Sachbearbeiter). Gewerbemietverträge erstellt die Anwendung nicht.
- Der mitgelieferte deutsche Vertrag ist ein Muster aus den gesetzlichen Regeln und vermeidet Klauseln, die Gerichte regelmäßig für unwirksam halten. Er ist keine Rechtsberatung – lassen Sie ihn vor dem ersten Einsatz prüfen und passen Sie ihn unter **Einstellungen** › **Vorlagen** › **Dokumentvorlagen** an.

<!-- requirement 065, decisions 208-218 -->

## Einen Mietvertrag beenden {#end}

Bei einer Kündigung erfassen Sie sie aus dem Brief (siehe [Eine Kündigung aus dem Brief erfassen](leases.md#termination)) oder öffnen **Bearbeiten** und tragen das **Ende** ein; nach dem Auszug auch **Auszug** und **Schlüsselrückgabe** (das Auszugsprotokoll trägt beides für Sie ein). Der Status wechselt auf **Endet** und nach dem Ende auf **Beendet**. Die Anwendung legt einen Monat vor dem Ende eine Aufgabe an.

Sind an einen Mietvertrag, der endet oder geendet hat, noch Schlüssel aus dem [Schlüsselverzeichnis](keys.md#issue) ausgegeben, warnt die Seite „An dieses Mietverhältnis, das am … endet, sind noch 3 Schlüssel ausgegeben.“ mit einem Link zu den Schlüsseln im Reiter **Zähler**. Die Warnung verschwindet, sobald die Schlüssel zurückgenommen sind – im Verzeichnis oder mit dem Auszugsprotokoll.

<!-- decision 51; requirement 216 -->

## Eine Kündigung aus dem Brief erfassen {#termination}

Die Kündigung eines Mieters kommt meist als Brief, Scan oder E-Mail. **Kündigung erfassen** im Menü **Weitere Aktionen** des Dokuments (oder im Eingang aus Paperless-ngx) erfasst sie in einem Schritt:

![Eine Kündigung erfassen](leases-termination.png)

1. **Mietvertrag:** vorausgewählt, wenn das Dokument zu einem Mietvertrag gehört oder sein Kontakt genau einen laufenden Mietvertrag hat; sonst suchen Sie ihn.
2. **Eingegangen am:** der Tag, an dem der Brief einging – der Tag des Hochladens oder der Tag, an dem er in Paperless-ngx ankam. Ändern Sie ihn, wenn der Brief früher kam.
3. **Ende des Mietvertrags:** OpenTenancy schlägt das Ende vor und erklärt es, zum Beispiel „Bis zum 3. Werktag des Monats eingegangen (3.12.): Die Frist von 3 Monaten zählt ab diesem Monat – Ende 28.02.2027“. Prüfen Sie es; Sie können es ändern.
4. **Kündigung erfassen** trägt das Ende ein (der Status wird **Endet**), startet den Prozess **Kündigung und Auszug** mit erledigtem ersten Schritt „Kündigung prüfen …“ und legt den Brief beim Mietvertrag ab (ein anderswo gespeicherter Brief wird kopiert).

So wird das Ende vorgeschlagen:

- **Wohnraum:** drei Monate; eine bis zum dritten Werktag eines Monats eingegangene Kündigung zählt für diesen Monat, der Vertrag endet mit Ablauf des übernächsten Monats. Werktage sind Montag bis Samstag ohne Sonntage und bundesweite Feiertage; fällt der dritte Werktag auf einen Samstag, endet die Frist am folgenden Montag. Eine im Vertrag vereinbarte kürzere Frist gilt, eine längere nicht.
- **Gewerbe:** die im Vertrag vereinbarte Frist mit derselben Frist zum Monatsanfang; ohne vereinbarte Frist gibt es keinen Vorschlag.
- **Kein Vorschlag** bei einem befristeten Mietvertrag oder einem Kündigungsverzicht – das Fenster weist darauf hin.
- **Mehrere Mieter:** Eine Kündigung muss von allen erklärt werden – das Fenster erinnert daran.
- **Ein schon eingetragenes Ende** wird nur ersetzt, wenn Sie **Ersetzen** anhaken. Ein laufender Prozess „Kündigung und Auszug“ wird nicht erneut gestartet.

Hier werden nur Kündigungen durch den Mieter erfasst; für eine Kündigung durch den Vermieter schreiben Sie einen Brief.

<!-- requirement 171, decisions 455–458 -->

## Verwendungszweck {#reference}

Beim Aktivieren bekommt ein Mietvertrag einen **Verwendungszweck** wie M-000123. Bitten Sie Ihre Mieter, ihn bei Überweisungen anzugeben: Zahlungseingänge mit diesem Verwendungszweck werden dem Mietvertrag automatisch zugeordnet.

<!-- requirement 006, decision 29 -->

## Gut zu wissen {#good-to-know}

- Eine Einheit kann an jedem Tag nur einen aktiven Mietvertrag haben. Ein überschneidender Vertrag wird mit einer Meldung abgelehnt, die den anderen Vertrag nennt; Entwürfe werden nicht geprüft.
- Ein Entwurf kann jederzeit gelöscht werden. Ein aktivierter Mietvertrag kann nicht mehr gelöscht werden, sobald er Sollstellungen oder Dokumente hat – beenden Sie ihn stattdessen.
- Wird der Beginn geändert, verschieben sich die Anfangsmiete und die erste Personenzahl mit.

<!-- requirement 006 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

- § 551 BGB: Die Kaution bei Wohnraum darf höchstens drei Nettokaltmieten betragen und kann in drei Raten gezahlt werden.
- § 556b BGB: Die Miete ist spätestens am dritten Werktag des Monats fällig.
- § 573c BGB: Die gesetzliche Kündigungsfrist für Mieter von Wohnraum beträgt drei Monate; eine bis zum dritten Werktag eines Monats eingegangene Kündigung zählt für diesen Monat. Eine längere Frist zum Nachteil des Mieters ist unwirksam (§ 573c Abs. 4 BGB). Der Samstag zählt für diese Frist als Werktag (BGH, Urteil vom 27.04.2005, VIII ZR 206/04); fällt das Fristende auf einen Samstag, endet sie am nächsten Werktag (§ 193 BGB).
- § 568 BGB: Die Kündigung bedarf der Schriftform und muss bei mehreren Mietern von allen erklärt werden.
- § 580a BGB: Kündigungsfristen bei Gewerbemietverträgen, soweit der Vertrag nichts anderes vereinbart.
- § 553 Abs. 2 BGB: Ist dem Vermieter die Untervermietung nur bei einer angemessenen Erhöhung der Miete zuzumuten, kann er die Erlaubnis davon abhängig machen, dass der Mieter sich damit einverstanden erklärt.
- Geförderter Wohnraum: § 27 WoFG (bei älteren Förderungen § 4 WoBindG) und die Wohnraumförderungsgesetze der Länder – eine geförderte Wohnung darf nur an einen Haushalt mit gültigem Wohnberechtigungsschein vermietet werden; das Wohnungsamt kann davon freistellen (§ 30 WoFG, § 7 WoBindG).

Diese Hilfe ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Touren der Seiten](getting-started.md#page-tours) – in der Hilfe unter **Touren der Seiten**: diese Seite in wenigen Schritten
- [Kommunikation: Notizen und Verlauf](communication.md)
- [Mieterkonto und Sollstellungen](charges.md)
- [Mietanpassungen](rent-adjustments.md)
- [Übergabeprotokolle](handover-protocols.md)
- [Einheiten – Mietverträge und Leerstand](units.md#unit-leases)
