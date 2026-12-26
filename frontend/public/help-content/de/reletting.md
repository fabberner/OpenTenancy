# Wiedervermietung

Wird eine Wohnung frei oder hat der Mieter gekündigt, führt OpenTenancy Sie von der Anzeige bis zum Mietvertrag: ein Inserat mit Exposé und Anzeigentext, eine öffentliche Seite, über die sich Interessenten bewerben, Besichtigungstermine, die sie selbst buchen, die Selbstauskunft in datenschutzgerechten Stufen und schließlich der ausgewählte Bewerber als Vertragsentwurf. Die Daten nicht ausgewählter Bewerber werden automatisch gelöscht.

![Ein Inserat mit Besichtigungen und Bewerbern](reletting-listing.png)

## Wer darf das? {#permissions}

Administratoren, Verwalter und Sachbearbeiter bereiten Inserate vor und betreuen die Bewerber. Die Selbstauskunft und die Nachweise der Bewerber sehen nur Rollen mit Zugriff auf personenbezogene Daten (Administratoren, Verwalter, Sachbearbeiter). Bewerber brauchen kein Konto: Sie nutzen den persönlichen Link ihrer Bewerbung.

## Ein Inserat vorbereiten {#listing}

![Ein Inserat vorbereiten](reletting-dialog.png)

1. Öffnen Sie die Einheit und wählen Sie **Inserat vorbereiten**. Eine Einheit mit laufendem Mietvertrag ohne Ende kann nicht inseriert werden; bei einem gekündigten Vertrag wird das Inserat ab dem Tag nach Vertragsende vorgeschlagen.
2. Prüfen Sie **Titel**, **Frei ab**, **Nettokaltmiete**, die Vorauszahlungen und die **Kaution** – sie stammen aus dem letzten Mietvertrag der Einheit.
3. Schreiben Sie eine **Beschreibung** und die **Ausstattung**, ein Merkmal je Zeile.
4. Wählen Sie unter **Bilder** die Bilder der Einheit oder Liegenschaft in der Reihenfolge, in der das Inserat sie zeigt.
5. Tragen Sie die Angaben zum **Energieausweis** ein. Anzeigen müssen sie enthalten; solange eine fehlt, zeigt OpenTenancy eine Warnung. Die Angaben des neuesten Inserats im selben Gebäude werden vorgeschlagen.
6. **Speichern** öffnet das Inserat. Alle Inserate finden Sie unter **Mietverträge** › **Wiedervermietung** in der Navigation.

<!-- decision 500 -->

## Veröffentlichen {#publish}

- **Exposé** erstellt ein PDF mit Bildern, Eckdaten, Beschreibung, Ausstattung, Energieangaben und Ihrem Kontakt.
- **Anzeigentext** (unter **Weitere Aktionen**) zeigt einen schlichten Text mit den Pflichtangaben zum Energieausweis und dem Link zum Kopieren in Anzeigenportale.
- **Online veröffentlichen** erstellt eine öffentliche Seite mit dem Inserat und einem Anfrageformular; der Link wird kopiert. Unter **Weitere Aktionen** kopiert **Link kopieren** ihn erneut, **Stoppen** beendet ihn – der Link antwortet dann „Diese Wohnung ist nicht mehr verfügbar“.

Die öffentliche Seite ist nur erreichbar, wenn Ihre Installation aus dem Internet erreichbar ist. Eine Installation nur im Heim- oder Büronetz (z. B. auf einem NAS ohne Internetzugang) nutzt weiterhin Exposé und Anzeigentext.

<!-- decision 501, ADR-054 -->

## Anfragen {#enquiries}

![Die öffentliche Inseratsseite](reletting-public.png)

Auf der öffentlichen Seite geben Interessenten Name, E-Mail, optional Telefon, eine gewünschte Besichtigungszeit und eine Nachricht ein und stimmen dem Datenschutzhinweis zu. Sie erhalten eine E-Mail mit ihrem persönlichen Link. Bei einer zweiten Anfrage mit derselben E-Mail wird der persönliche Link erneut gesendet; die erste Anfrage bleibt unverändert. Ein verstecktes Feld und eine Grenze je Verbindung halten automatische Spam-Anfragen fern, ohne externe Dienste.

Bewerber, die anrufen oder schreiben, erfassen Sie mit **Bewerber erfassen**; sie erhalten den Link per E-Mail, oder Sie geben ihn mit **Persönlichen Link kopieren** weiter.

<!-- decision 502 -->

## Besichtigungen {#viewings}

**Besichtigung anbieten** legt einen Termin für einen Bewerber oder eine Gruppenbesichtigung mit mehreren Plätzen an. Markieren Sie Bewerber und wählen Sie **Zur Besichtigung einladen**: Sie erhalten eine E-Mail und wählen auf ihrer Seite einen Termin – Gruppentermine, bis sie voll sind. Die Termine erscheinen in Ihrem [Kalender](calendar.md). Nach der Besichtigung markieren Sie den Bewerber als **Besichtigt**.

<!-- decision 503 -->

## Selbstauskunft in Stufen {#stages}

![Die Seite des Bewerbers](reletting-application.png)

Gefragt wird in jeder Stufe nur, was nötig ist:

1. **Anfrage:** Name, Kontakt, gewünschte Besichtigungszeit.
2. **Nach der Besichtigung:** **Selbstauskunft anfordern** fragt einziehende Personen, Nettohaushaltseinkommen im Monat, Art der Beschäftigung, Haustiere und – nur bei geförderten Wohnungen – den Wohnberechtigungsschein (WBS).
3. **Nur der ausgewählte Bewerber:** Nach **In die engere Wahl** fragt **Unterlagen anfordern** Einkommensnachweise, eine Bonitätsauskunft und eine Mietschuldenfreiheitsbescheinigung als Upload ab (PDF, JPEG, PNG, je höchstens 10 MB).

Fragen nach Herkunft, Religion, Gesundheit, Schwangerschaft, Familienplanung, Mitgliedschaft im Mieterverein oder Familienstand werden nicht gestellt.

<!-- decision 502 -->

## Auswahl und Absagen {#select}

**Auswählen** im Menü eines Bewerbers legt einen Kontakt für den Bewerber (und für weitere Mieter, die Sie ergänzen) und einen **Vertragsentwurf** für die Einheit an, beginnend mit „Frei ab“, mit Mieten und Kaution des Inserats. Die Nachweise wandern zum neuen Kontakt. Das Inserat ist dann **Vermietet**. Prüfen Sie den Vertragsentwurf und aktivieren Sie ihn wie gewohnt ([Mietverträge](leases.md)).

**Absagen senden** schickt allen anderen offenen Bewerbern die Vorlage **Absage an Bewerber** – ohne Gründe. Die Vorlage ändern Sie unter [Vorlagen](templates.md).

<!-- decision 504 -->

## Löschung {#deletion}

Die Daten nicht ausgewählter Bewerber – Angaben, Selbstauskunft, Uploads und ihre E-Mails – werden sechs Monate nach der Aktivierung des Vertragsentwurfs automatisch gelöscht, oder sechs Monate nachdem ein Inserat ohne Vermietung zurückgezogen wurde. Bewerber, die ihre Bewerbung auf ihrer Seite zurückziehen, werden nach 30 Tagen gelöscht. Der Änderungsverlauf behält keine Namen oder Angaben von Bewerbern.

<!-- decision 505 -->

## Gut zu wissen {#good-to-know}

- Ein vermietetes oder zurückgezogenes Inserat kann nicht mehr geändert werden.
- Der Link der öffentlichen Seite und die persönlichen Links sind geheim; wer einen Link hat, sieht nur dieses Inserat oder diese Bewerbung.
- Ohne den geheimen Schlüssel der Installation lassen sich Links nicht erneut anzeigen; veröffentlichen Sie dann erneut.
- Portalexporte (OpenImmo, ImmoScout24) und Bonitätsprüfungen über einen Anbieter sind nicht enthalten.

<!-- requirement 180 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

Wohnungsanzeigen müssen die Art des Energieausweises, den Energiebedarf oder -verbrauch, den wesentlichen Energieträger, das Baujahr und die Effizienzklasse angeben (§ 87 GEG). Selbstauskünfte dürfen nur erfragen, was für die Vermietungsentscheidung nötig ist; die Datenschutzaufsichtsbehörden (Orientierungshilfe der DSK zur Selbstauskunft) empfehlen das oben beschriebene Vorgehen in Stufen. Das Allgemeine Gleichbehandlungsgesetz (AGG) verbietet Benachteiligungen bei der Mieterauswahl. Keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Einheiten](units.md)
- [Mietverträge](leases.md)
- [Kalender und Termine](calendar.md)
- [Vorlagen](templates.md)
