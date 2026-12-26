# Dokumente

Verträge, Rechnungen, Pläne, Fotos, Schreiben – jedes Dokument wird bei dem Datensatz gespeichert, zu dem es gehört: einer Liegenschaft oder Einheit, einem Mietvertrag, einem Kontakt oder einem Ticket. **Dokumente** im Menü listet alle Dokumente Ihrer Organisation an einer Stelle.

## Wer darf das? {#permissions}

- **Administratoren**, **Objektbetreuer** und **Sachbearbeiter** laden Dokumente hoch, ändern und löschen sie.
- Alle sehen die Dokumente von Liegenschaften, Einheiten, Mietverträgen und Tickets. Dateien von Notizen der Korrespondenz und Briefe mit Zugangscode sehen nur Rollen mit Zugriff auf Personendaten, gleich wo sie abgelegt sind.
- Dokumente von Kontakten (zum Beispiel Ausweiskopien) sehen nur Administratoren, Objektbetreuer und Sachbearbeiter.

<!-- decisions 10, 16, 71; requirement 005 -->

## Dokumente hochladen {#upload}

1. Öffnen Sie den Datensatz, zum Beispiel die Liegenschaft, und scrollen Sie zum Abschnitt **Dokumente**.
2. Klicken Sie auf **Hochladen** und ziehen Sie die Dateien in den Dialog oder wählen Sie sie aus.
3. Wählen Sie die **Kategorie** (Rechnung, Foto, Plan, Vertrag, Schreiben, Abrechnung, Protokoll, Bescheinigung, Energieausweis, Versicherungspolice, Wohnberechtigungsschein (WBS) – nur bei Kontakten –, Sonstiges) und bei Dokumenten mit Ablaufdatum **Gültig bis**, und – bei Dokumenten einer Liegenschaft – ob das Dokument zur ganzen Liegenschaft oder zu einer Einheit gehört.
4. Auf Wunsch geben Sie eine **Beschreibung** und ein Datum ein, bis zu dem das Dokument aufbewahrt werden muss (**Aufbewahren bis**). Klicken Sie auf **Hochladen**.

![Dokumente hochladen](documents-upload.png)

Erlaubt sind PDF, JPEG, PNG, WebP, HEIC, DOCX und XLSX bis 20 MB pro Datei. Die Anwendung prüft den Inhalt der Datei: Eine Datei, deren Inhalt nicht zur Endung passt, wird abgelehnt. Dokumente der Kategorie „Foto" müssen JPEG-, PNG- oder WebP-Bilder sein: Sie werden als Bilder mit Vorschaubild und ohne Metadaten gespeichert und erscheinen bei den [Bildern](properties.md#pictures) der Liegenschaft.

<!-- requirement 049 -->

## Dateien hineinziehen {#drop}

Ziehen Sie eine oder mehrere Dateien einfach aus dem Explorer oder Finder auf die Anwendung. Während Sie ziehen, zeigt eine Fläche **Zum Ablegen loslassen**. Danach fragt ein Fenster, wohin die Dateien gehören:

![Dateien ablegen](documents-drop.png)

- **Ablegen bei:** Auf der Seite einer Liegenschaft, Einheit, eines Mietvertrags oder Kontakts ist dieser schon gewählt; sonst wählen Sie die Liegenschaft und bei Bedarf die Einheit.
- **Als Dokument ablegen** öffnet das gewohnte Fenster zum Hochladen mit den Dateien; dort wählen Sie Kategorie, Beschreibung und Aufbewahrung.
- **Als Rechnung erfassen** (bei einer Datei und einer Liegenschaft) öffnet das Fenster für eine neue Rechnung mit der Datei als Beleg; siehe [Rechnungen](bills.md).
- **Tabellen** (Excel oder CSV) bietet das Fenster zusätzlich zum Import an: als [ganze Liegenschaft](importing-data.md#workbook) oder als Liegenschaften und Einheiten.

Auf dem Telefon gibt es kein Hineinziehen; dort laden Sie Dateien mit den Knöpfen hoch. In geöffneten Fenstern gilt deren eigene Ablagefläche.

<!-- requirement 157, decision 412 -->

## Aus Paperless-ngx {#paperless}

Hat Ihre Organisation Paperless-ngx verbunden, erscheinen dort für OpenTenancy markierte Dokumente im **Dokumenteneingang** (Reiter **Eingang** unter **Dokumente**) und werden von dort bei einer Liegenschaft, Einheit, einem Kontakt oder Mietvertrag abgelegt. In der Liste zeigen sie **In Paperless öffnen**. Siehe [Der Dokumenteneingang](paperless.md#inbox). Umgekehrt senden Sie Dokumente mit **An Paperless-ngx senden** an Paperless-ngx; siehe [Dokumente an Paperless-ngx senden](paperless.md#export).

<!-- requirement 164 -->

## Öffnen und bearbeiten {#open}

- Klicken Sie auf den Dateinamen: PDFs und Bilder öffnen sich in einem neuen Browser-Tab, andere Dateien werden heruntergeladen.
- Der Stift (**Bearbeiten**) ändert Kategorie, Beschreibung, Gültigkeit und Aufbewahrung; der Papierkorb (**Löschen**) entfernt das Dokument nach einer Rückfrage.
- Der Abschnitt lässt sich nach Kategorie filtern und nach Name oder Datum sortieren.

![Dokumente einer Liegenschaft](documents-section.png)

## Alle Dokumente {#list}

**Dokumente** im Menü zeigt alle Dokumente Ihrer Organisation, die neuesten zuerst. Mit einer Verbindung zu Paperless-ngx hat die Seite zwei Reiter: **Alle Dokumente** und **Eingang** (siehe [Der Dokumenteneingang](paperless.md#inbox)).

![Liste der Dokumente](documents-list.png)

- Suchen Sie nach Dateiname oder Beschreibung; filtern Sie nach Kategorie, Liegenschaft und **Hochgeladen** (Zeitraum). Der Filter nach Liegenschaft findet auch die Dokumente ihrer Einheiten, Mietverträge und Tickets.
- **Gehört zu** führt zum Datensatz des Dokuments. Neue Dokumente laden Sie dort hoch.

## Volltextsuche {#full-text}

OpenTenancy liest den Text jedes gespeicherten Dokuments. So finden die [Suche](search.md#steps) und die Liste **Alle Dokumente** ein Dokument auch über seinen Inhalt – „Wasserschaden Keller“ findet den Bericht des Handwerkers, auch wenn die Datei `Scan_0042.pdf` heißt.

![Der erkannte Text eines Dokuments](documents-text.png)

- **Was gelesen wird:** PDFs mit Text (Briefe und Abrechnungen aus OpenTenancy, digitale Rechnungen, Dokumente aus Paperless-ngx) sofort; Scans und Fotos von Briefen (PDF ohne Text, JPEG, PNG, WebP) über die Texterkennung, sofern Ihre Installation sie hat. Bilder der Galerie, HEIC-Fotos, Word, Excel und E-Mails werden nicht gelesen.
- **Wie lange es dauert:** Der Text eines PDFs ist etwa eine Minute nach dem Hochladen durchsuchbar; die Texterkennung braucht einige Sekunden pro Seite. Das Dokument zeigt so lange **Text wird gelesen …** oder **Text wird erkannt …**.
- **Den Text ansehen:** Der Stift (**Bearbeiten**) eines Dokuments zeigt **Erkannter Text**; klappen Sie ihn auf, um den Text zu lesen oder mit **Kopieren** zu übernehmen.
- **Wenn es nicht klappt:** Das Dokument zeigt **Text nicht erkannt**. Öffnen Sie es mit dem Stift und wählen Sie unter **Erkannter Text** **Erneut versuchen**. Das Dokument selbst können Sie wie gewohnt nutzen.
- **Fortschritt:** Administratoren sehen unter **Einstellungen** › **Organisation** › **Volltextsuche**, wie viele Dokumente gelesen sind, zum Beispiel direkt nach einem Update.

<!-- requirement 167, decisions 440–445 -->

## Tickets und Rechnungen aus Dokumenten {#actions}

Ein Brief bedeutet oft Arbeit: eine Mängelanzeige, ein Angebot eines Handwerkers, eine per E-Mail erhaltene Rechnung. Das Menü **Weitere Aktionen** (drei Punkte) in der Zeile eines Dokuments macht daraus einen Datensatz:

![Die Aktionen eines Dokuments](documents-actions.png)

- **Neues Ticket** öffnet ein neues Ticket mit der Beschreibung (sonst dem Dateinamen) als Titel, der Liegenschaft und Einheit des Dokuments, dem Melder (dem Kontakt des Dokuments oder dem Mieter seines Mietvertrags) und dem Anfang seines Textes als Beschreibung. Wählen Sie die Priorität, prüfen Sie und speichern Sie. Das Dokument bleibt, wo es ist, und steht zusätzlich beim Ticket. Gehört es schon zu einem Ticket, steht das im Fenster.
- **Als Rechnung erfassen** öffnet eine neue Rechnung mit dem Dokument als Beleg – es wird keine Kopie gespeichert. Bei einem Dokument eines Kontakts wird der Kontakt als Lieferant vorgeschlagen. Ein Dokument mit der Kennzeichnung **E-Rechnung** (XRechnung oder ZUGFeRD) füllt die neue Rechnung mit den Werten der E-Rechnung, siehe [E-Rechnungen](bills.md#e-invoices).
- **Kündigung erfassen** erfasst die Kündigung eines Mieters: Vertragsende, Prozess und Ablage beim Mietvertrag. Siehe [Eine Kündigung aus dem Brief erfassen](leases.md#termination).
- **An Paperless-ngx senden**, siehe [Dokumente an Paperless-ngx senden](paperless.md#export).

Ein Dokument eines Tickets bietet kein **Neues Ticket** an. Ein Dokument, das schon zu einer Rechnung gehört, zeigt statt **Als Rechnung erfassen** den Eintrag **Gehört zu Rechnung …** und öffnet diese Rechnung; wird die Rechnung storniert, gibt es wieder **Als Rechnung erfassen**.

<!-- requirement 170, decision 627 -->

Wer was sieht: **Neues Ticket** Administratoren, Objektbetreuer und Sachbearbeiter; **Als Rechnung erfassen** Administratoren, Objektbetreuer und Buchhaltung. Dieselben Aktionen gibt es in der Liste **Alle Dokumente** und für Dokumente aus Paperless-ngx im Eingang.

<!-- requirement 170, decisions 453–454 -->

## Gültigkeit und Erinnerungen {#validity}

Jedes Dokument kann ein Datum **Gültig bis** haben; die Listen zeigen es unter der Kategorie, rot, sobald es überschritten ist.

- **Energieausweise** und **Versicherungspolicen** einer Liegenschaft, Einheit oder eines Mietvertrags: Eine Aufgabe „… läuft ab – erneuern“ ist 60 Tage vor Ablauf fällig und erscheint 30 Tage früher bei den Aufgaben der zuständigen Kollegin bzw. des zuständigen Kollegen der Liegenschaft.
- **Protokolle** sammelt Übergabeprotokolle und Protokolle von Eigentümerversammlungen – auch solche, die vor dieser Kategorie entstanden.

<!-- decisions 137, 138 -->

## Wohnberechtigungsschein (WBS) {#wbs}

Ein WBS wird beim **Kontakt** des Mieters hochgeladen, Kategorie **Wohnberechtigungsschein (WBS)**. Das Ausweis-Symbol in seiner Zeile öffnet **WBS-Angaben**: ausstellende Stelle, ausgestellt am, gültig bis, Haushaltsgröße, zulässige Räume und/oder Wohnfläche sowie Art bzw. Einkommensgrenze (zum Beispiel „WBS 140“). Die Gültigkeit der Angaben ist zugleich die Gültigkeit des Dokuments. Ein WBS braucht keine Erinnerung zur Erneuerung – er muss nur bei Abschluss des Mietvertrags gültig sein.

Die Angaben lassen Rückschlüsse auf persönliche Verhältnisse zu: Nur **Administratoren**, **Objektbetreuer** und **Sachbearbeiter** sehen und ändern sie, das Änderungsprotokoll maskiert Haushaltsgröße, Größe und Art, und im Portal erscheinen sie nie.

Rechtlicher Hintergrund: Geförderte Wohnungen dürfen nur an Inhaber eines gültigen WBS vermietet werden (§ 4 WoBindG und die Wohnraumförderungsgesetze der Länder); Energieausweise gelten zehn Jahre (§ 80 GEG). Diese Hilfe ist keine Rechtsberatung.

<!-- decision 139 -->

## Aufbewahrung {#retention}

Manche Dokumente müssen eine bestimmte Zeit aufbewahrt werden, zum Beispiel Rechnungen aus steuerlichen Gründen. Tragen Sie das Ende der Aufbewahrung bei **Aufbewahren bis** ein:

- Bis zu diesem Datum kann das Dokument nicht gelöscht werden.
- Das Datum lässt sich verlängern, aber nicht verkürzen.

<!-- requirement 005 -->

## Für das Portal freigeben {#portal}

Dokumente lassen sich für Mieter und Eigentümer in ihrem Portal freigeben. Dokumente, die die Anwendung für einen Mieter erstellt (Briefe, Abrechnungen, Protokolle), werden beim Versand automatisch freigegeben; hochgeladene Dokumente nur, wenn Sie sie freigeben. Details folgen im Kapitel über die Portale.

Ein PDF eines Mietvertrags oder Kontakts lässt sich auch zur Bestätigung senden; die bestätigte Fassung mit Nachweisseite wird in der Kategorie **Bestätigung** abgelegt – siehe [Bestätigung per Link](confirmations.md).

<!-- decision 92 -->

## Dokumente ans Portal senden {#dispatch}

Eine **Sendung** schickt ein oder mehrere Dokumente mit einer Kurznotiz an ausgewählte Mieter oder Eigentümer. Jeder Empfänger findet sie im Portal unter **Dokumente** › **Von Ihrer Verwaltung**, und Sie sehen, wer sie geöffnet hat.

**Wer darf das?** Administratoren, Objektbetreuer und Sachbearbeiter senden Sendungen und ziehen sie zurück. Alle sehen die Liste; die Namen der Empfänger und ihre Lesezeiten sehen nur Benutzer, die personenbezogene Daten sehen dürfen.

**Schritt für Schritt:**

1. Haken Sie die Dokumente in der Dokumentliste einer Liegenschaft, Einheit, eines Mietvertrags oder Kontakts an und klicken Sie auf **Ans Portal senden** – oder klicken Sie unter **Kommunikation** › **Sendungen** auf **Neue Sendung**.
2. Wählen Sie die Empfänger; Sie können kombinieren:
   - **Alle aktuellen Mieter der Liegenschaft**, auf Wunsch **Nur die Mieter dieser Einheiten**,
   - **Alle aktuellen Eigentümer der Liegenschaft**,
   - **Die Mieter dieses Mietvertrags** (wenn Sie bei einem Mietvertrag beginnen),
   - einzelne Mieter oder Eigentümer über **Mieter oder Eigentümer hinzufügen**.

   Der Dialog listet die Empfänger und markiert, wer noch keinen Portalzugang oder keine E-Mail-Adresse hat.

3. Fügen Sie bei Bedarf über **Dateien hochladen** weitere Dateien hinzu. Sie werden beim Mietvertrag, bei der Liegenschaft oder beim einzelnen Empfänger gespeichert und sind im Portal nur über diese Sendung sichtbar.
4. Geben Sie den **Betreff** ein, auf Wunsch eine **Kurznotiz**, und wählen Sie **Schlagworte**.
5. Klicken Sie auf **Senden**.

![Der Dialog „Dokumente ans Portal senden“](documents-dispatch.png)

**Kommunikation** › **Sendungen** im Menü listet alle Sendungen mit Datum, Betreff, Schlagworten und wie viele Empfänger sie gelesen haben. Filtern Sie nach Liegenschaft, Schlagwort, Status, Zeitraum oder **Nicht von allen gelesen**.

![Die Liste der Sendungen](documents-dispatches.png)

Ein Klick auf eine Sendung zeigt ihre Dokumente und pro Empfänger den E-Mail-Hinweis und den Zeitpunkt des ersten Öffnens. **Zurückziehen** nimmt die Sendung sofort aus dem Portal; sie bleibt in der Liste als **Zurückgezogen**.

![Eine Sendung mit der Lesezeit pro Empfänger](documents-dispatch-details.png)

Fragen zu einer Sendung kommen als Anfragen: Unter einer geöffneten Sendung bietet das Portal **Anfrage senden** an, das eine **Sonstige Anfrage** mit Betreff und Datum der Sendung beginnt. Siehe [Anfragen](requests.md#review).

<!-- requirement 092, decisions 267, 273-276, 629 -->

## Dokumente per E-Mail senden {#email}

**Per E-Mail senden** in der Zeile eines Dokuments verschickt es als Anhang aus einem verbundenen Postfach und legt die E-Mail in der Korrespondenz ab. Siehe [Per E-Mail aus einem Postfach senden](letters.md#send-email).

<!-- requirement 160 -->

## Gut zu wissen {#good-to-know}

- **Die Empfänger stehen beim Senden fest:** „alle Mieter“ sind die Mieter der Mietverträge, die an diesem Tag laufen. Wer später einzieht, sieht die Sendung nicht; Empfänger ohne Portalzugang sehen sie, sobald sie sich registrieren.
- **Jeder Empfänger sieht nur seine eigene Sendung** und nie, wer sie sonst noch bekommen hat. Ein Dokument, das an einen Mieter geht, bleibt für die anderen Mieter des Hauses unsichtbar, auch wenn es zur Liegenschaft gehört.
- **Der E-Mail-Hinweis nennt nichts:** Er sagt nur, dass im Portal etwas Neues liegt – kein Betreff, keine Notiz, kein Anhang. Wer im Profil die Hinweise zu Dokumenten abgeschaltet hat, bekommt keine E-Mail.
- **Keine Antwort in der Sendung:** Mieter und Eigentümer mit Fragen senden im Portal ein Anliegen.

<!-- decisions 274, 276, 95 -->

- Eine Liegenschaft, Einheit oder ein Kontakt mit Dokumenten kann nicht gelöscht werden; löschen Sie zuerst die Dokumente. So verschwinden aufbewahrungspflichtige Dokumente nicht mit ihrem Datensatz.
- Dateinamen enthalten oft Namen von Personen; die Anwendung schreibt sie nie in Protokolldateien.
- Die Dateien liegen im Dokumentenspeicher Ihrer Installation, nicht in der Datenbank.

<!-- requirement 005, ADR-004 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

_Dies ist keine Rechtsberatung._ „Gelesen“ heißt, dass der Empfänger die Sendung oder eines ihrer Dokumente im Portal geöffnet hat. Das ist kein Nachweis, dass eine Erklärung dem Empfänger im rechtlichen Sinn zugegangen ist (§ 130 BGB). Für Kündigungen, Mieterhöhungen und andere Erklärungen, deren Zugang Sie beweisen müssen, nutzen Sie einen Brief mit Zustellnachweis.

<!-- decision 273 -->

## Verwandte Kapitel {#related}

- [Bestätigung per Link](confirmations.md)
- [Liegenschaften und Gebäude](properties.md)
- [Kontakte](contacts.md)
- [Briefe und E-Mails](letters.md)
