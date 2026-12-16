# Kommunikation

Halten Sie Anrufe, E-Mails und Gespräche als **Notizen** bei einer Liegenschaft, Einheit, einem Kontakt oder Mietvertrag fest. Der Reiter **Kommunikation** dieser Seiten zeigt einen Verlauf mit den Notizen, den Briefen, den E-Mails und den ans Portal gesendeten Dokumenten.

## Wer darf das? {#permissions}

- **Administratoren**, **Objektbetreuer** und **Sachbearbeiter** sehen die Kommunikation und erfassen, ändern und löschen Notizen.
- **Buchhalter** und **Nur-Lese-Benutzer** sehen weder den Reiter noch die Notizen: Notizen handeln von Personen.
- Mieter und Eigentümer sehen Notizen nie in ihrem Portal.

<!-- decision 268 -->

## Eine Notiz erfassen {#note}

1. Öffnen Sie den Reiter **Kommunikation** eines Kontakts, Mietvertrags, einer Einheit oder Liegenschaft und klicken Sie auf **Neue Notiz**.
2. Wählen Sie die **Art** – **Anruf**, **E-Mail**, **Gespräch** oder **Sonstiges** – und bei Anrufen und E-Mails die Richtung **eingehend** oder **ausgehend**.
3. Prüfen Sie **Datum** und **Uhrzeit** (vorgegeben: jetzt), geben Sie den **Betreff** und auf Wunsch den **Text** ein.
4. Unter **Betrifft** ist das Objekt der Seite schon gewählt. Darunter bietet der Dialog verwandte Objekte an, zum Beispiel den Mietvertrag und die Liegenschaft eines Mieters – ein Klick fügt sie hinzu. **Kontakt hinzufügen** und **Liegenschaft hinzufügen** ergänzen weitere Objekte.
5. Ist danach etwas zu erledigen, haken Sie **Neue Folgeaufgabe** an und geben Titel und Fälligkeit ein; die Aufgabe erscheint unter **Aufgaben**.
6. Klicken Sie auf **Speichern**.

![Der Dialog „Neue Notiz“](communication-note.png)

Ein Klick auf den Betreff öffnet eine Notiz zum Ändern; der Papierkorb löscht sie.

<!-- requirement 093, decision 279 -->

## Eine E-Mail übernehmen {#eml}

Speichern Sie die E-Mail in Ihrem E-Mail-Programm als `.eml`-Datei (in den meisten Programmen: auf den Desktop ziehen oder „Speichern unter“). Ziehen Sie die Datei dann auf das Feld oben in **Neue Notiz** oder klicken Sie auf **E-Mail-Datei wählen**.

- Betreff, Datum, Absender, Empfänger und Text werden ausgefüllt; die Art wird **E-Mail**, eingehend.
- Kontakte mit der E-Mail-Adresse des Absenders werden unter **Betrifft** angeboten. Hat kein Kontakt sie, sagt der Dialog es und bietet **Neuer Kontakt** an: Das Kontaktformular öffnet sich mit Namen und Adresse des Absenders, und der neue Kontakt ist für die Notiz gewählt.
- Ist die E-Mail schon in der Korrespondenz, sagt der Dialog es und bietet **Eintrag öffnen** an, das die vorhandene Notiz zeigt.
- Beim Speichern werden die `.eml`-Datei und ihre Anhänge als Dokumente der Kategorie **Korrespondenz** beim ersten Objekt der Notiz abgelegt.
- Anhänge, deren Dateityp nicht gespeichert werden kann (zum Beispiel Programme), bleiben weg; der Dialog nennt sie.

<!-- decision 278; requirement 218, decision 621 -->

## Der Verlauf {#timeline}

Der Reiter **Kommunikation** listet das Neueste zuerst, nach Monaten gruppiert:

- **Notizen** mit Art, Richtung und Verfasser – auch aus dem [Posteingang](email.md#take-over) übernommene E-Mails,
- **Briefe** mit ihrem Versandweg; ein Klick öffnet das PDF,
- **E-Mails** der Anwendung (zum Beispiel Abrechnungen oder Mahnungen) mit ihrem Versandstatus,
- **Sendungen** ans Portal mit der Zahl der Empfänger, die sie gelesen haben; ein Klick öffnet die Sendung.

Die Chips über der Liste filtern nach Typ, das Suchfeld findet Betreff und Text. Eine Liegenschaft zeigt auch die Kommunikation ihrer Einheiten und Mietverträge, eine Einheit die ihrer Mietverträge und ein Kontakt die seiner Mietverträge – **Nur dieses Objekt** zeigt nur das direkt Erfasste.

![Der Verlauf eines Kontakts](communication-timeline.png)

<!-- requirement 093 -->

## Notizen auf der Übersicht {#notes-card}

Die Übersicht einer Liegenschaft, Einheit, eines Kontakts und Mietvertrags zeigt die Karte **Notizen**: angeheftete Notizen zuerst, dann die drei neuesten anderen. **Notiz hinzufügen** erfasst eine Notiz zum Objekt; **Alle Notizen** führt zum Reiter Kommunikation.

**Anheften** (Pin-Symbol) hält eine wichtige Notiz oben auf der Karte – etwa, wo der Ersatzschlüssel liegt. Angeheftet wird je Objekt: Eine Notiz zu einer Liegenschaft und einer Einheit lässt sich nur an der Liegenschaft anheften. Höchstens fünf Notizen sind je Objekt angeheftet; lösen Sie eine, um eine andere anzuheften. Auch der Verlauf bietet **Anheften** und **Lösen** für die Notizen des Objekts selbst. In den Listen der Liegenschaften und Kontakte zeigt ein Pin-Symbol, dass ein Datensatz angeheftete Notizen hat – mit der ersten angehefteten Notiz (der zuletzt angehefteten: Betreff und Anfang des Textes, dazu „(+ n weitere)“) für Benutzer, die Notizen lesen dürfen, sonst nur ihre Anzahl. <!-- requirement 221, decision 636 -->

![Notizen-Karte auf der Übersicht](communication-notes-card.png)

<!-- requirement 125, decision 357 -->

## Gut zu wissen {#good-to-know}

- **Eine Notiz, mehrere Objekte:** Ein Anruf eines Mieters wegen der Heizung des Hauses kann zugleich den Mieter, den Mietvertrag und die Liegenschaft betreffen; er wird einmal gespeichert und erscheint bei allen.
- **Einen Kontakt löschen:** Seine Notizen werden mit ihm gelöscht. Notizen, die auch eine Liegenschaft, Einheit oder einen Mietvertrag betreffen, bleiben dort ohne Verknüpfung zum Kontakt – außer Sie wählen beim Löschen **Notizen auch löschen**. Ihr Text kann die Person weiter nennen.
- **Keine Postfach-Anbindung:** Die Anwendung liest Ihr Postfach nicht; übernehmen Sie E-Mails als `.eml`-Datei.
- **Änderungen werden protokolliert:** Die Änderungshistorie hält fest, wer eine Notiz wann geändert hat, ohne ihre Texte.

<!-- decisions 268, 277 -->

## Rechtlicher Hintergrund {#legal}

_Dies ist keine Rechtsberatung._ Notizen über Personen sind personenbezogene Daten (Art. 4 DSGVO). Halten Sie nur fest, was Sie für die Verwaltung brauchen (Datenminimierung, Art. 5 DSGVO), und löschen Sie Notizen, die nicht mehr gebraucht werden. Mieter haben ein Recht auf Auskunft über die zu ihnen gespeicherten Daten (Art. 15 DSGVO); dazu gehören auch Notizen.

## Verwandte Kapitel {#related}

- [Briefe und E-Mails](letters.md)
- [Dokumente ans Portal senden](documents.md#dispatch)
- [Kontakte](contacts.md)
- [Aufgaben](tasks.md)
