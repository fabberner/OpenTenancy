# Neuigkeiten

Neue Funktionen und spürbare Änderungen der Anwendung – die neuesten zuerst. Fehlerkorrekturen stehen hier nicht.

<!-- requirement 202, decision 579: the state of development up to 12 December 2026 is summarised as the first version -->

## 16. Dezember 2026 {#2026-12-16-site-inspections-offline}

- **Objektbegehungen ohne Netz – auch nachdem die App geschlossen war:** Ist die Installation nicht erreichbar, listet **Keine Verbindung zu Ihrer Installation** die **Objektbegehungen auf diesem Gerät**; tippen Sie auf eine, um sie fortzusetzen. Das geht in der installierten Web-App und in den Apps für Android, iPhone und iPad – die Apps für iPhone und iPad behalten dafür eine Kopie der Seite der Objektbegehung. Siehe [Ohne Netz](site-inspection.md#offline).
- **Desktop-App: Hilfe, wenn die Datenbank nicht startet:** Die Meldung nennt die Protokolldatei, **Protokolldatei zeigen** zeigt sie in ihrem Ordner, und **Sicherung zurückspielen …** holt die Daten einer Sicherung zurück. Ein Datenordner auf einem Netzlaufwerk wird beim Einrichten abgelehnt. Siehe [Wenn die App nicht startet](desktop-local.md#start-failed).

<!-- requirement 223 -->

## 16. Dezember 2026 {#2026-12-16-request-review}

- **Anfragen auf ihrer Seite entscheiden:** Die Prüfung einer Anfrage zeigt, was Sie brauchen – das Zählerfoto in voller Größe mit den früheren Ständen, Mitbewohner und Personenzahl, Miete und frühere Erlaubnisse bei einer Untervermietung, die Frist einer Wohnungsgeberbestätigung, eine schon bekannte Bankverbindung. Siehe [Eine Anfrage prüfen](requests.md#review) und [Zählerstände von Mietern](meters.md#tenant-readings).
- **Ungewöhnliche Korrekturen werden bestätigt:** Ein korrigierter Zählerstand wird schon beim Tippen geprüft, und ein ungewöhnlicher wird vor dem Speichern bestätigt. Siehe [Zählerstände von Mietern](meters.md#tenant-readings).
- **Untermietzuschlag:** Ein Hinweis zum Zuschlag steht im Erlaubnisschreiben, und **Untermietzuschlag erfassen** öffnet die Mietänderung mit dem Zuschlag. Siehe [Untervermietungserlaubnis](leases.md#sublease).

<!-- requirement 220 -->

## 16. Dezember 2026 {#2026-12-16-rent-steps-and-setup}

- **Mietstaffeln im Fenster des Mietvertrags:** Bei einer Staffelmiete erfassen Sie die Staffeln mit Datum und neuer Nettokaltmiete beim Anlegen des Mietvertrags oder mit **Bearbeiten**; sie werden ab ihrem Datum gestellt, und eine zu frühe Staffel wird in ihrer Zeile markiert. Eine spätere Anpassung der Vorauszahlungen gilt auch für im Voraus erfasste Staffeln. Siehe [Staffelmiete](rent-adjustments.md#stepped) und [Einen Mietvertrag anlegen](leases.md#create).
- **Übersichtlichere Einrichtung:** Die Karte in der Übersicht zeigt, wie weit die Einrichtung ist, zum Beispiel „Einrichtung: 2 von 4 Schritten erledigt“, und **Ausblenden** schließt sie ab. Im Schritt Vorlagen lässt sich jede Standardvorlage ausschalten, und der Schritt E-Mail verbindet ein gemeinsames Postfach. Siehe [Die Schritte](setup.md#steps) und [Später weitermachen](setup.md#later).
- **Die Prüfung der Arbeitsmappe nennt vorhandene Kontakte:** Vor dem Import listet sie die vorhandenen Kontakte, die die Arbeitsmappe verwendet, mit Blatt und Zeile. Siehe [Eine ganze Liegenschaft importieren](importing-data.md#workbook).

<!-- requirement 222 -->

## 16. Dezember 2026 {#2026-12-16-lists-and-filters}

- **Mehr Filter in Listen:** Das Änderungsprotokoll filtert nach **Benutzer** und findet einen Datensatz über seine ID; Tickets – Liste und Board –, Prozesse und der Prüfplan filtern nach der zuständigen Person, mit **Ich** zuerst; versendete Briefe filtern nach dem **Status** ihrer E-Mail; Kontakte und Dienstleisterverträge nach **Gewerk**, Verträge auch nach **Dienstleister**; der Prüfplan nach **Art**. Die Filter stehen in der Adresse, neu laden behält sie. Siehe [Das Änderungsprotokoll](audit-log.md#list), [Die Liste der Tickets](tickets.md#list), [Versendete Briefe und E-Mails](letters.md#sent), [Die Prozessübersicht](processes.md#overview), [Die Liste der Kontakte](contacts.md#list), [Die Liste der Verträge](service-contracts.md#list) und [Der Prüfplan](inspection-plan.md#plan).
- **Erklärungen auf einen Blick:** Zeigen Sie auf einen Status – oder tippen Sie ihn an –, um zu sehen, was er bedeutet; ein gekürzter Text erscheint vollständig; ein ausgegrauter Knopf sagt, warum er noch nicht geht. Siehe [Status und Hinweise](getting-started.md#status) und [Listen](getting-started.md#lists).
- **Gesichter und Notizen in Listen:** Änderungsprotokoll und Tickets zeigen das Profilbild des Benutzers; das Pin-Symbol in den Listen der Liegenschaften und Kontakte zeigt Benutzern, die Notizen lesen dürfen, die zuletzt angeheftete Notiz. Siehe [Notizen auf der Übersicht](communication.md#notes-card).

<!-- requirement 221 -->

## 16. Dezember 2026 {#2026-12-16-documents-and-pictures}

- **Dokumente und Bilder:** Ein Dokument, das zu einer Rechnung gehört, zeigt in seinem Menü **Gehört zu Rechnung …** und öffnet diese Rechnung, und ein Dokument eines Tickets bietet kein **Neues Ticket** mehr an. Siehe [Tickets und Rechnungen aus Dokumenten](documents.md#actions).
- **Fotos des Tickets in einer Bildergruppe:** Eine mit einem Ticket verknüpfte Gruppe zeigt die Fotos des Tickets unter **Aus dem Ticket**. Siehe [Bildergruppen](properties.md#picture-groups).
- **Eine Frage zu einem Dokument wird direkt zur Anfrage:** Im Portal beginnt **Anfrage senden** unter einem Dokument der Verwaltung eine **Sonstige Anfrage**, die es nennt. Siehe [Dokumente ans Portal senden](documents.md#dispatch).

<!-- requirement 219 -->

## 15. Dezember 2026 {#2026-12-15-visits-and-keys}

- **Termine dort, wo Sie arbeiten:** **Termin planen** an einem Mietvertrag, einer Einheit, einer Liegenschaft, einer Prüfung oder dem Entwurf eines Übergabeprotokolls trägt Titel, Ort und Teilnehmer ein; **Termine anbieten** gibt es auch an einer offenen Anfrage eines Mieters und am Entwurf eines Übergabeprotokolls. Siehe [Einen Termin anlegen](calendar.md#create) und [Termine anbieten](calendar.md#offer).
- **Überschneidungen und fehlende Einladungen:** Der Termindialog weist darauf hin, wenn ein Teilnehmer zu dieser Zeit schon einen Termin hat, und kennzeichnet Kontakte, die mangels E-Mail-Adresse nicht eingeladen werden konnten. Siehe [Einen Termin anlegen](calendar.md#create).
- **Löschen sagt Termine ab:** Wer eine Liegenschaft, Einheit, einen Mietvertrag, eine Prüfung oder den Entwurf eines Übergabeprotokolls löscht, sagt die anstehenden Termine ab, und die Teilnehmer erfahren es; die Rückfrage nennt ihre Anzahl. Siehe [Gut zu wissen](calendar.md#good-to-know).
- **Schlüssel beim Auszug:** Die Seite des Mietvertrags warnt vor Schlüsseln, die noch an ein endendes Mietverhältnis ausgegeben sind, und „Kündigung und Auszug“ hat den Schritt „Alle Schlüssel aus dem Schlüsselbuch zurücknehmen“, der sich mit dem letzten Schlüssel selbst abhakt. Siehe [Einen Mietvertrag beenden](leases.md#end) und [Schlüssel – gut zu wissen](keys.md#good-to-know).
- **Schlüsselverzeichnis mit Orten und Zählern:** Jede Schließstelle bekommt ein Gebäude oder eine Einheit als Ort, **Schlüssel hinzufügen** legt mehrere Schlüssel auf einmal an, und jede Schlüsselart zählt ihre vorrätigen, ausgegebenen und verlorenen Schlüssel. Siehe [Das Verzeichnis anlegen](keys.md#register).

<!-- requirement 216 -->

## 15. Dezember 2026 {#2026-12-15-templates-and-bulk-runs}

- **Briefbild-Vorschau mit echtem Schreiben:** Das Briefbild zeigt neben dem Beispielbrief ein freigegebenes Mahnschreiben oder eine Nebenkostenabrechnung im Briefbild, das Sie gerade ändern. Siehe [Briefbild](templates.md#layout).
- **Briefe je Sprache:** Massenläufe, Serienbriefe und die Freigabe mehrerer Mahnungen nennen, wie viele Briefe auf Deutsch und auf Englisch hinausgingen. Siehe [Einen Massenlauf ausführen](bulk-runs.md#run).
- **Deutsches Recht außerhalb Deutschlands:** Massenläufe für Abrechnungsschreiben, Serienbriefe und Rundschreiben warnen, wenn ihre Briefe für Liegenschaften in Österreich, der Schweiz oder einem anderen Land auf deutsches Recht verweisen. Siehe [Rechtsordnung](jurisdictions.md#framework).
- **Eine fehlerhafte Vorlage hält früh an:** Massenläufe halten vor dem ersten Brief und Mahnungsfreigaben vor der Gebühr an, wenn eine Vorlage korrigiert werden muss, und die Meldung nennt die Vorlage. Vorschauen von Vorlagen brechen nach 10 Sekunden ab. Siehe [Dokumentvorlagen](templates.md#documents).

<!-- requirement 217 -->

## 15. Dezember 2026 {#2026-12-15-statements-and-taxes}

- **Eigentümerabrechnung nennt, was fehlt:** Die Hinweise führen jede nicht zugeordnete Zahlung auf den Bankkonten der Liegenschaft und jede unbezahlte Rechnung auf, mit einem Link zu den Zahlungen oder Rechnungen. Siehe [Eine Abrechnung anlegen](owner-statements.md#create).
- **AfA im Jahr eines Verkaufs:** Die Steuerübersicht teilt die AfA nach den Monaten, in denen jeder Eigentümer die Liegenschaft hielt; ein Käufer erfährt, dass sein eigener Kauf nicht berechnet wird. Siehe [Verkauf im Laufe des Jahres](tax-overview.md#sale).
- **Fehlende Zählerstände und Brennstoffbestände halten die Nebenkostenabrechnung an:** Ein Stand mehr als 7 Tage von Auszug, Beginn oder Ende des Zeitraums oder Zählertausch entfernt und ein fehlender Brennstoffbestand bei Öl oder Pellets sind in Schritt 2 Fehler, bis sie erfasst oder mit einer Notiz akzeptiert sind. Siehe [Schritt 2: Vollständigkeit](utility-statements.md#step-2).

<!-- requirement 213 -->

## 15. Dezember 2026 {#2026-12-15-payments-loans-reports}

- **Offene Posten mit Filtern und Summen:** Filtern Sie die offenen Posten nach Liegenschaft, Mahnstufe und Alter, sortieren Sie sie nach fehlendem Betrag oder Alter und sehen Sie unter der Liste die Summe je Liegenschaft. Siehe [Offene Posten](dunning.md#open-items).
- **CSV-Zuordnung testen:** Im Dialog des Bankkontos zeigt **Mit einer Datei testen** die ersten Zeilen einer CSV-Datei so, wie sie importiert würden, und nennt die Spalten, die nicht gefunden werden – importiert wird nichts. Siehe [Bankkonten](payments.md#bank-accounts).
- **Zahlung aufteilen:** Eine Überweisung für mehrere Mietverträge oder Hausgeldkonten – zum Beispiel Wohnung und Garage – wird in Teile aufgeteilt, und jeder Teil bezahlt seinen Mietvertrag. Siehe [Zahlung aufteilen](payments.md#split).
- **Warnung beim Darlehen:** Ein Annuitätendarlehen zeigt, was am Ende der Zinsbindung noch offen ist, und sagt es, wenn die Rate die Zinsen nicht mehr deckt. Siehe [Tilgungsplan](loans.md#plan).
- **Vergleich mit Vorjahren:** Die Auswertungen vergleichen die Monatsdiagramme mit einem, zwei oder drei Jahren früher, als gestrichelte Linien. Siehe [Filter und Zeitraum](reports.md#filter).

<!-- requirement 214 -->

## 15. Dezember 2026 {#2026-12-15-owners-and-weg}

- **Erinnerung, wenn der Wirtschaftsplan für das nächste Jahr fehlt:** Gilt der aktive Wirtschaftsplan einer Eigentümergemeinschaft nicht fort, erhält die zuständige Person im Dezember eine Aufgabe; sie erledigt sich selbst, sobald der nächste Wirtschaftsplan aktiviert ist. Siehe [Den Wirtschaftsplan aktivieren](weg-house-money.md#activate).
- **Ein Eigentümer einer Einheit als Empfänger der Post:** Miteigentümer können einen von ihnen benennen; Mahnungen des Hausgelds, Einzelabrechnungen und Einladungen zur Versammlung gehen dann nur an diesen Eigentümer. Mahnungen zu Hausgeldkonten gehen an die Postanschrift des Eigentümers statt an die der Liegenschaft. Siehe [Gut zu wissen](ownership.md#good-to-know).
- **Saldo und nächste Versammlung auf der Startseite des Eigentümerportals:** Eigentümer sehen den Saldo jedes Hausgeldkontos und die nächste Eigentümerversammlung, zu der eingeladen ist, mit ihrer Einladung. Siehe [Portalzugang für Mieter und Eigentümer](portals-staff.md).

<!-- requirement 215 -->

## 15. Dezember 2026 {#2026-12-15-mail-and-correspondence}

- **Filter der Korrespondenz:** Briefe und E-Mails der Korrespondenz filtern nach **Liegenschaft**, **Kontakt** und **Zeitraum**. Siehe [Versendete Briefe und E-Mails](letters.md#sent).
- **Mehrere E-Mails auf einmal:** Wählen Sie E-Mails im Posteingang aus und übernehmen Sie sie nacheinander, mit **Überspringen**; ein Absender ohne Kontakt wird mit **Neuer Kontakt** zu einem, und eine schon übernommene E-Mail bietet **Eintrag öffnen** an. Siehe [E-Mail in die Korrespondenz übernehmen](email.md#take-over).
- **Weiterleiten und verschieben:** **Weiterleiten** schickt eine E-Mail des Posteingangs mit ihren Anhängen weiter; **Verschieben nach …** legt sie in einen anderen Ordner des Mailservers. Siehe [Antworten und weiterleiten](email.md#reply) und [E-Mails lesen](email.md#inbox).
- **E-Mails der Anwendung über ein gemeinsames Postfach:** Administratoren wählen unter **Einstellungen** › **Organisation** › **E-Mail**, ob Benachrichtigungen, Einladungen und Dokumente über den Server der Installation oder ein gemeinsames Postfach hinausgehen. Siehe [E-Mail](organization-settings.md#email).
- **Rechnungen aus Paperless-ngx:** Das Rechnungsfenster nennt die einzurichtenden benutzerdefinierten Felder, wenn ein Wert fehlt, und eine erfasste Rechnung bietet **In Paperless öffnen** an. Siehe [Rechnungen erfassen](paperless.md#bills).

<!-- requirement 218 -->

## 14. Dezember 2026 {#2026-12-14-your-street}

- **Eine Straße, während die Desktop-App startet:** Statt einer Liste technischer Schritte sehen Sie eine Straße, die zur Tageszeit passt – mit Sonnenaufgang, einem Einzug oder Lichtern, die angehen. Die Anmeldeseite der Desktop-App zeigt dieselbe Straße bei Tag oder Nacht. Siehe [Starten und Beenden](desktop-local.md#start-and-quit).

<!-- requirement 212 -->

## 14. Dezember 2026 {#2026-12-14-working-connections}

- **Hinweise, wenn etwas stillsteht oder abläuft:** Administratoren sehen auf der Übersicht, wenn gespeicherte Passwörter nicht mehr lesbar sind oder Paperless-ngx oder die Texterkennung nicht antwortet. Sie erhalten außerdem eine Benachrichtigung, wenn eine Online-Bestätigung ohne Antwort abläuft und wenn Eigentümerberichte oder Verbrauchsinformationen per Post verschickt werden müssen. Siehe [Technische Probleme](installation-and-operation.md#operating-problems) und [Benachrichtigungen](notifications.md#occasions).

<!-- requirement 211 -->

## 14. Dezember 2026 {#2026-12-14-what-an-export-misses}

- **Exporte und Importe sagen, was fehlt:** Die Liste nennt Dokumente ohne Datei und Datensätze, die ein Import nicht übernehmen konnte. Schlägt ein Export oder Import fehl, erhalten Sie eine Benachrichtigung, auch wenn Sie die Seite schon verlassen haben. Siehe [Daten exportieren und importieren](organization-settings.md#data).

<!-- requirement 210 -->

## 14. Dezember 2026 {#2026-12-14-undelivered-emails}

- **Nicht zugestellte E-Mails fallen auf:** Die Anwendung versucht den Versand etwa einen Tag lang und sagt Ihnen dann Bescheid. Eine Nebenkostenabrechnung, deren E-Mail nicht ankam, zeigt es an, und ihre Frist bleibt offen, bis die E-Mail verschickt ist oder Sie **Per Post verschickt** erfassen. Siehe [Wenn eine E-Mail nicht zugestellt wird](letters.md#undelivered) und [Fristen](utility-statements.md#deadlines).

<!-- requirement 209 -->

## 14. Dezember 2026 {#2026-12-14-missed-jobs}

- **Nächtliche Läufe werden nachgeholt:** Mieten, Mahnvorschläge, Aufgaben, Fristhinweise und Monatsberichte entstehen auch dann, wenn die Anwendung nachts aus war – gleich beim nächsten Start. Klappt ein Lauf wiederholt nicht, sehen Administratoren auf der Übersicht, was nicht funktioniert. Siehe [Nächtliche Läufe und technische Probleme](installation-and-operation.md#operating-problems).

<!-- requirement 208 -->

## 14. Dezember 2026 {#2026-12-14-backup-warnings}

- **Warnung bei fehlgeschlagener Sicherung (Desktop-App):** Hat die Sicherung beim Beenden nicht geklappt, sagt die App es beim nächsten Start mit Datum und Grund und bietet an, sofort zu sichern. Siehe [Warnungen zur Sicherung](desktop-local.md#backup-warnings).

<!-- requirement 207 -->

## 13. Dezember 2026 {#2026-12-13-automatic-export}

- **Automatischer Export in einen Ordner:** Administratoren lassen alle Daten täglich, wöchentlich oder monatlich als ZIP-Datei in einen Ordner schreiben, zum Beispiel in einen Cloud-Speicher – auf Wunsch mit Passwort verschlüsselt und ohne Dokumente. Schlägt ein Export fehl, erhalten sie eine Benachrichtigung. Siehe [Automatischer Export in einen Ordner](organization-settings.md#automatic-export).

<!-- requirement 206 -->

## 12. Dezember 2026 – Erste Version (2026.12.0-alpha.13) {#2026-12-12-initial-release}

Mit dieser Version startet OpenTenancy in die Testphase. Sie fasst zusammen, was die Anwendung heute kann; jedes Kapitel der Hilfe beschreibt die Funktionen Schritt für Schritt. OpenTenancy ist freie Software unter der GNU Affero General Public License 3.0 (AGPL-3.0); **Ihr Menü** › **Über** verlinkt den Quelltext der laufenden Version.

**Liegenschaften und Stammdaten**

- Liegenschaften, Gebäude und Einheiten (Wohnungen, Gewerbe, Stellplätze) mit Flächen, Ausstattung, Bildern und Dokumenten – als Liste oder als Bildkacheln.
- Eigentümer mit Anteilen und Eigentümerwechsel; Mieter, Eigentümer und Dienstleister mit Import und Export (CSV, Excel).
- Eine ganze Liegenschaft aus einer Excel-Arbeitsmappe importieren; alle Daten als ZIP exportieren und in eine andere Installation übernehmen.
- Geförderter Wohnraum mit WBS-Prüfung, Hausordnung je Liegenschaft mit Fassungen.
- Globale Suche und Volltextsuche im Inhalt aller Dokumente, mit Texterkennung für Scans und Fotos.

**Mietverträge und Zahlungen**

- Mietverträge mit Laufzeit, Miete, Vorauszahlung und Kaution; der Vertrag als Dokument aus Vorlagen.
- Sollstellungen automatisch, Kontoauszüge (CSV, CAMT.053) mit automatischer Zuordnung, SEPA-Lastschrift mit Mandaten und Rücklastschriften.
- Offene Posten, Mahnungen mit Freigabe, Mieterhöhungen (Staffel, Index, Vergleichsmiete) mit Fristprüfung und Kautionsverwaltung.
- Kündigungen mit vorgeschlagenem Vertragsende, Wiedervermietung mit Exposé, Inseratsseite, Besichtigungen und Selbstauskunft.

**Nebenkosten- und Heizkostenabrechnung**

- Geführt in sechs Schritten, mit Vollständigkeits- und Plausibilitätsprüfung vor dem Berechnen.
- Umlageschlüssel nach Fläche, Personen, Verbrauch, Einheiten oder gemischt; Heizkosten nach HeizkostenV aus eigenen Zählerständen oder vom Messdienst.
- E-Rechnungen (XRechnung, ZUGFeRD) einlesen; monatliche Verbrauchsinformation nach § 6a HeizkostenV.
- Ein verständliches Schreiben mit Rechenweg je Position und § 35a EStG, Versand und Überwachung der 12-Monats-Frist.

**WEG-Verwaltung**

- Wirtschaftsplan und Hausgeld je Einheit, Jahresabrechnung und Vermögensbericht.
- Eigentümerversammlungen mit Einladung, Protokoll und Beschlusssammlung.

**Betrieb und Organisation**

- Aufgaben und Wiedervorlagen aus Fristen, Kanban-Boards, Prozessvorlagen für wiederkehrende Abläufe.
- Tickets mit Handwerkerauftrag und Handwerkerlink ohne Konto; Dienstleister mit Verträgen und Kündigungserinnerung.
- Prüfplan für die Verkehrssicherung, Objektbegehung auf Smartphone oder Tablet, Schlüsselverzeichnis, Übergabeprotokolle.
- Kalender mit Einladungen und Kalender-Abo; Bestätigung per Link mit Unterschrift am Smartphone.
- Übersicht mit Kennzahlen, Benachrichtigungen mit Glocke und E-Mail.

**Briefe, E-Mails und Dokumente**

- Vorlagen-Editor mit Platzhaltern, Briefkopf und Logo; Korrespondenzsprache je Kontakt.
- Serienbriefe und Rundschreiben; Postfächer (IMAP/SMTP, Microsoft 365, Google) mit Posteingang und Versand.
- Ein Kommunikationsverlauf je Mieter, Vertrag und Objekt; aus einem Brief mit einem Klick ein Ticket oder eine Rechnung.
- Optional mit Paperless-ngx verbunden: Dokumenteneingang, Rechnungen aus Paperless, Dokumente zurück an Paperless.

**Auswertungen und Finanzen**

- Auswertungen mit Diagrammen und Export, Darlehen mit Tilgungsplan, Steuerübersicht mit AfA.
- Eigentümerabrechnungen, DATEV-Export und ein monatlicher Eigentümerbericht.

**Portale und Apps**

- Portal für Mieter: Dokumente und Abrechnungen, Schäden melden, Zählerstände mit Foto, Anfragen und Termine.
- Portal für Eigentümer: Zahlen, Dokumente und die Entwicklung ihrer Einheiten.
- Apps für Android, iPhone und iPad sowie die Verwaltung auf dem Smartphone mit Listen als Karten und Fotos direkt aus der Kamera.

**Installation, Sicherheit und Datenschutz**

- Installationspaket für NAS und Server mit Setup, laufender verschlüsselter Sicherung, monatlichem Wiederherstellungstest und Updates mit Rückweg.
- Desktop-App für Windows, macOS und Linux – als Fenster für Ihre Installation oder ganz auf einem Rechner ohne Server; auf dem Mac auch mit Homebrew.
- Rollen und Berechtigungen, Änderungsverlauf und Audit-Log, Zwei-Faktor-Anmeldung und automatische Abmeldung.
- Mandantentrennung in der Datenbank, Protokolle ohne personenbezogene Daten, keine externen Schriften.
- Einrichtungsassistent, Hilfe und Oberfläche auf Deutsch und Englisch, Touren, heller und dunkler Modus und sechs Farbschemata.
