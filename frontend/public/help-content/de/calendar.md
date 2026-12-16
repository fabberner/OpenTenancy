# Kalender und Termine

Übergaben, Reparaturtermine, Besichtigungen und Ablesungen sind Termine mit Menschen innerhalb und außerhalb der Verwaltung. OpenTenancy führt sie mit Teilnehmern und Einladungen, zeigt sie im **Kalender** zusammen mit fälligen Aufgaben und Prüfungen und überträgt sie auf Wunsch in Ihre Kalender-App. Mieter wählen angebotene Termine im Portal.

![Kalender](calendar-month.png)

## Wer darf das? {#permissions}

Alle außer Nur-Lesen legen Termine an, ändern und sagen sie ab und bieten Mietern Termine an. Nur-Lesen sieht den Kalender. Jeder Mitarbeiter kann seinen eigenen Kalender abonnieren.

## Der Kalender {#calendar}

**Kalender** im Hauptmenü zeigt einen Monat oder eine Woche. **Meine** zeigt nur Termine, an denen Sie teilnehmen, **Alle** die Termine aller; dazu kommen Ihre fälligen [Aufgaben](tasks.md) und die fälligen [Prüfungen](inspection-plan.md). Der Filter **Liegenschaft** beschränkt auf eine Liegenschaft. Auf dem Telefon erscheinen die Tage mit Einträgen als Liste.

![Der Kalender in der Wochenansicht](calendar-week.png)

Ein Klick auf einen Termin öffnet ihn; Aufgaben und Prüfungen führen zu ihrer Liste.

## Einen Termin anlegen {#create}

![Ein neuer Termin](calendar-dialog.png)

1. **Neuer Termin** im Kalender – oder **Termin planen** an einem [Mietvertrag](leases.md#detail), einer [Einheit](units.md#unit-page), einer [Liegenschaft](properties.md#detail), einer [Prüfung](inspection-plan.md#plan), einem [Übergabeprotokoll](handover-protocols.md#fill-in) oder einem [Ticket](tickets.md) – Titel, Ort und Teilnehmer sind dann schon eingetragen: die Anschrift der Liegenschaft, die aktuellen Mieter eines Mietvertrags oder einer Übergabe, der Handwerker eines Tickets oder einer Prüfung.
2. Geben Sie **Titel**, **Datum**, **Von** und **Bis** (oder **Ganztägig**) und den **Ort** ein.
3. Wählen Sie die **Mitarbeiter** und **Kontakte**, die teilnehmen.
4. **Kontakte per E-Mail mit Kalenderdatei einladen** schickt den Kontakten eine Einladung mit einer `.ics`-Datei, die ihr Kalender übernimmt. Kontakte ohne E-Mail-Adresse werden nach dem Speichern genannt – rufen Sie sie an. Öffnen Sie den Termin wieder, sind sie mit „nicht eingeladen (keine E-Mail)“ gekennzeichnet.

Hat ein teilnehmender Mitarbeiter oder Kontakt zu dieser Zeit schon einen anderen Termin, zeigt der Dialog einen Hinweis wie „Überschneidung: 10:00–11:00 Heizungswartung (Max Muster)“. Speichern können Sie trotzdem – Überschneidungen sind erlaubt.

Mitarbeiter, die teilnehmen, bekommen eine Benachrichtigung. Ändern Sie Zeit oder Ort, bekommen eingeladene Kontakte eine Aktualisierung; **Termin absagen** schickt ihnen eine Absage.

Um alle Mieter des Hauses über einen Termin zu informieren – etwa eine Ablesung –, öffnen Sie ihn und wählen **Mieter informieren**: Ein [Rundschreiben](circulars.md#create) wird mit Datum, Uhrzeiten und Ort vorbereitet.

<!-- decisions 482, 483, 493; requirement 216, decision 615 -->

## Termine anbieten {#offer}

![Termine anbieten](calendar-offer.png)

Statt einen Termin abzustimmen, bieten Sie den Mietern mehrere Zeitfenster an:

1. **Termine anbieten** an einem Ticket, an einer offenen [Anfrage](requests.md#review) eines Mieters, an einem Entwurf eines [Übergabeprotokolls](handover-protocols.md#fill-in) (Menü **Weitere Aktionen**) oder im Mietvertrag (Reiter **Zähler**, Abschnitt **Terminangebote**). Ein Angebot aus einer Anfrage oder einem Übergabeprotokoll bleibt mit ihr bzw. ihm verknüpft.
2. Wählen Sie den **Mietvertrag** (am Ticket), Titel und Ort und legen Sie bis zu 10 **Zeitfenster** an.
3. **Angebot senden**: Die Mieter bekommen eine Benachrichtigung im Portal und wählen einen Termin. Der Termin erscheint dann im Kalender, Sie werden benachrichtigt, und die Mieter bekommen eine Bestätigung mit Kalenderdatei.

Bis 24 Stunden vorher können Mieter den Termin im Portal absagen; das Angebot ist dann wieder offen. **Zurückziehen** beendet ein offenes Angebot.

<!-- decision 486 -->

Besichtigungstermine der [Wiedervermietung](reletting.md#viewings) erscheinen als Termine der Einheit; Bewerber buchen sie über ihren persönlichen Link. <!-- requirement 180 -->

## Kalender abonnieren {#subscribe}

Über das Benutzermenü › **Kalender abonnieren** › **Adresse erzeugen** bekommen Sie eine geheime Adresse. Fügen Sie sie in Outlook („Kalender hinzufügen › Aus dem Internet“), Google Kalender („Per URL hinzufügen“) oder dem Apple-Kalender („Kalenderabonnement“) hinzu. Ihr Kalender zeigt dann Ihre Termine, Ihre fälligen Aufgaben, die Eigentümerversammlungen und die Prüfungen, für die Sie zuständig sind – drei Monate zurück und zwölf Monate voraus.

- Die Adresse wird nur einmal angezeigt. **Adresse erneuern** erzeugt eine neue, die alte funktioniert dann nicht mehr; **Abo entfernen** beendet das Abo.
- Das Abo ist nur zum Lesen; Änderungen in Ihrer Kalender-App kommen nicht zurück.
- Kalender-Apps aktualisieren Abos in eigenen Abständen, Google teils nur einmal am Tag.

<!-- decisions 484, 487; ADR-052 -->

## Gut zu wissen {#good-to-know}

- Die Einträge des Abos nennen Anlass und Objekt, keine Namen von Mietern. Den Titel eines Termins schreiben Sie selbst – lassen Sie Namen dort am besten weg.
- Zeiten gelten in deutscher Zeit (Europe/Berlin), auch über die Zeitumstellung.
- Termine ohne Teilnehmer erscheinen nur unter **Alle**.
- Wenn Sie eine Liegenschaft, Einheit, einen Mietvertrag, eine Prüfung oder den Entwurf eines Übergabeprotokolls löschen, werden die anstehenden Termine abgesagt: Die Rückfrage nennt ihre Anzahl, eingeladene Kontakte bekommen eine Absage und teilnehmende Mitarbeiter eine Benachrichtigung. Vergangene Termine bleiben als Verlauf. Offene Angebote eines gelöschten Übergabeprotokolls werden zurückgezogen.

<!-- decision 485, requirement 177 -->
<!-- requirement 216, decision 614 -->

## Rechtlicher Hintergrund {#legal}

Die Adresse des Abos ist ein Zugang zu Terminen mit Anschriften der Objekte. Geben Sie sie nicht weiter; wer sie kennt, braucht kein Passwort. Personenbezogene Daten von Mietern stehen deshalb nicht im Abo (Art. 5 Abs. 1 lit. c DSGVO, Datenminimierung). Das ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Tickets](tickets.md)
- [Aufgaben](tasks.md)
- [Prüfplan](inspection-plan.md)
- [Benachrichtigungen](notifications.md)
- [Rundschreiben](circulars.md)
