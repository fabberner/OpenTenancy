# Auf Telefon und Tablet

OpenTenancy funktioniert im Browser jedes Telefons und Tablets. Wenn Sie es dort oft nutzen, legen Sie es auf den **Home-Bildschirm**: Es öffnet sich dann wie eine App in einem eigenen Fenster ohne Adressleiste des Browsers und startet schneller. Auf einem Computer geht das ebenso mit Chrome oder Edge.

## Wer darf das? {#permissions}

Alle, die sich anmelden können – Mitarbeitende ebenso wie Mieter und Eigentümer im Portal. Das Installieren ist eine Funktion des Browsers und braucht keine Berechtigung.

<!-- requirement 117, decisions 345, 346 -->

## iPhone und iPad {#ios}

![Die Schritte in OpenTenancy auf einem iPhone](phone-and-tablet-install-hint.png)

1. Öffnen Sie OpenTenancy in Safari (oder einem anderen Browser) und melden Sie sich an.
2. Tippen Sie in der Leiste des Browsers auf **Teilen** (das Quadrat mit dem Pfeil nach oben).
3. Wählen Sie **Zum Home-Bildschirm** und tippen Sie auf **Hinzufügen**.

Bis Sie es einmal getan haben, zeigt Ihr Menü oben rechts (Ihr Name) **Zum Home-Bildschirm** mit diesen Schritten; **Verstanden** blendet den Eintrag aus.

## Android {#android}

1. Öffnen Sie OpenTenancy in Chrome und melden Sie sich an.
2. Chrome bietet unten **App installieren** an, oder im Menü (die drei Punkte) › **Zum Startbildschirm hinzufügen** › **Installieren**.

Langes Drücken auf das Symbol zeigt die Verknüpfungen **Aufgaben** und **Tickets**.

## Computer {#desktop}

Klicken Sie in Chrome oder Edge auf das Installationssymbol am rechten Ende der Adressleiste, oder wählen Sie im Menü des Browsers **OpenTenancy installieren**. Die App hat dann ein eigenes Fenster und einen Eintrag im Startmenü oder Dock. Wenn Sie eine App für mehrere Installationen oder eine ohne Server möchten, nutzen Sie stattdessen [die Desktop-App](installation-and-operation.md#desktop).

## Im Verwaltungsbereich auf dem Telefon arbeiten {#staff}

![Die Aufgaben als Karten auf einem Telefon](phone-and-tablet-tasks.png)

Der Verwaltungsbereich passt sich dem Telefon an, damit die Arbeit unterwegs schnell geht: die Übersicht, Aufgaben, Tickets und Anfragen, das Nachschlagen von Liegenschaften, Einheiten, Verträgen und Kontakten, Fotos und Zählerstände.

- **Listen als Karten:** Liegenschaften, Kontakte, Verträge, Aufgaben, Tickets, Anfragen und Dokumente zeigen jeden Eintrag als Karte mit Namen und den wichtigsten Angaben. Tippen Sie auf eine Karte, um sie zu öffnen. Andere Tabellen, etwa Abrechnungen oder Auswertungen, behalten ihre Spalten; wischen Sie in der Tabelle zur Seite – die Seite selbst verschiebt sich nie.
- **Suchen:** Die Lupe oben rechts öffnet die [Suche](search.md) über den ganzen Bildschirm. <!-- decision 507 -->
- **Menü:** Die Schaltfläche mit den drei Strichen oben links öffnet das Hauptmenü. Ihr Name und die Sprache liegen hinter den Symbolen oben rechts.
- **Formulare** füllen den Bildschirm; **Speichern** und **Abbrechen** bleiben unten.
- **Anrufen und schreiben:** Tippen Sie bei einem Kontakt auf die Telefonnummer, um anzurufen, oder auf die E-Mail-Adresse, um zu schreiben. Auf einem Telefon öffnet die Kartenschaltfläche neben einer Adresse diese in der Karten-App.
- **Fotos:** Bei den Bildern einer Liegenschaft oder Einheit öffnet **Foto aufnehmen** direkt die Kamera; Übergabeprotokolle nehmen Fotos je Raum ebenso auf.

Abrechnungen, der DATEV-Export, Auswertungen und Vorlagen sind Schreibtischarbeit; sie funktionieren auf dem Telefon, gehen am Computer aber leichter.

<!-- requirement 118, decision 347 -->

## Die Apps {#apps}

![Die Startseite der App mit zwei Installationen](phone-and-tablet-app.png)

Neben dem Home-Bildschirm gibt es Apps für Android und – mit der Veröffentlichung im App Store – für iPhone und iPad. Sie sind ein Fenster für Ihre Installationen, wie die Desktop-App:

1. Installieren Sie die App. Für Android liegt die APK-Datei jeder Version von OpenTenancy bei; Ihre Administration gibt sie Ihnen.
2. Geben Sie unter **Adresse** die Adresse Ihrer Installation ein, oder tippen Sie auf **QR-Code scannen** und richten Sie die Kamera auf den Code der Seite **/device-setup** Ihrer Installation.
3. Tippen Sie auf **Hinzufügen**. Die App prüft die Adresse und öffnet die Installation; melden Sie sich an wie im Browser.

Die App merkt sich die Liste der Installationen; tippen Sie auf eine, um sie zu öffnen. **Entfernen** löscht sie aus der Liste. Zurück zur Liste: auf der ersten Seite einer Installation die Zurück-Taste (Android) oder vom linken Rand wischen (iPhone, iPad). Links zu anderen Websites öffnen sich im Browser des Geräts.

Dateien wie Abrechnungen, Briefe, Dokumente und Exporte öffnen sich auf dem Gerät: PDFs und Bilder in der Vorschau, aus der Sie sie teilen oder sichern können, alle anderen Dateien – CSV, Excel, ZIP – im Teilen-Menü, etwa mit **In Dateien sichern**. Dateien über 50 MB laden Sie nur im Browser herunter.

Sagt die App, dass die Installation nicht antwortet, vertraut das Gerät ihrem Zertifikat noch nicht: Richten Sie es zuerst ein, wie unter [Telefone und Tablets im lokalen Netz](installation-and-operation.md#devices) beschrieben.

<!-- requirement 120, decisions 350–353 -->

## Neue Versionen {#updates}

Wenn Ihre Installation eine neue Version hat, sagt eine dunkle Leiste oben **Eine neue Version von OpenTenancy ist bereit.** Klicken Sie auf **Neu laden**, wenn es Ihnen passt; von selbst lädt nichts neu, ein offenes Formular behält also Ihre Eingaben. Die App prüft bei jedem Start und alle 6 Stunden.

## Ohne Verbindung {#offline}

Ohne Netz oder wenn der Server nicht erreichbar ist, zeigt die App **Keine Verbindung zu Ihrer Installation**. Prüfen Sie die Verbindung des Geräts und tippen Sie auf **Erneut versuchen**. Arbeiten ohne Verbindung ist nicht möglich: Ihre Daten bleiben auf dem Server. Einzige Ausnahme ist eine auf das Gerät geladene [Objektbegehung](site-inspection.md#offline): Sie öffnet sich und erfasst Ergebnisse und Fotos ohne Netz. Sind Begehungen auf dem Gerät, listet die Seite sie unter **Objektbegehungen auf diesem Gerät** auf, auch nachdem die App geschlossen war. <!-- requirement 179, requirement 223 -->

## Gut zu wissen {#good-to-know}

- **Was auf dem Gerät bleibt:** nur das Programm selbst – Skripte, Stile, Symbole und Übersetzungen; in den Apps für iPhone und iPad außerdem je Installation eine Kopie der Seite der Objektbegehung (Programmcode, keine Daten), die mit der Installation entfernt wird. Daten, Dokumente und Fotos werden nicht auf dem Gerät gespeichert – außer einer auf das Gerät geladenen [Objektbegehung](site-inspection.md#offline), bis sie gesendet ist –, sondern jedes Mal vom Server geladen.
- **Mehrere Installationen:** Eine App gehört zur Adresse ihrer Installation. Eine zweite Installation ist eine zweite App auf dem Home-Bildschirm; auf iPhone und iPad können Sie beim Hinzufügen ihren Namen ändern.
- **Zertifikat:** Browser installieren nur von Adressen mit einem vertrauenswürdigen Zertifikat (HTTPS). Eine Installation im lokalen Netz mit eigenem Zertifikat (Modus „lan“) braucht dieses Zertifikat zuerst auf dem Gerät; bis dahin zeigt der Browser die Seiten, bietet aber keine Installation an. Wie das geht, zeigt die Seite **/device-setup** der Installation, siehe [Telefone und Tablets im lokalen Netz](installation-and-operation.md#devices).
- **Desktop-App:** Die Desktop-App von OpenTenancy lädt das Programm selbst und braucht nichts davon.
- **Dateien in den Apps:** Eine geöffnete Datei bleibt im Zwischenspeicher der App, bis die App neu startet; eine gesicherte oder geteilte Datei liegt dort, wo Sie sie abgelegt haben.

## Rechtlicher Hintergrund {#legal}

Die Web-App speichert keine personenbezogenen Daten auf dem Gerät; geht ein Gerät verloren oder wird es weitergegeben, ist dort also nichts zu löschen. Die Apps behalten eine geöffnete Datei nur bis zu ihrem nächsten Start; Dateien, die Sie selbst sichern oder teilen, bleiben dort, wo Sie sie abgelegt haben – löschen Sie sie dort, wenn Sie sie nicht mehr brauchen. Melden Sie sich ab und entfernen Sie die App wie jede andere vom Home-Bildschirm. Dies ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Erste Schritte](getting-started.md#login)
- [Installation und Betrieb](installation-and-operation.md#updates)
- [Portale für Mieter und Eigentümer](portals-staff.md)
