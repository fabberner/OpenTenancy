# Suche

Das Suchfeld oben auf jeder Seite findet Liegenschaften, Mietobjekte, Kontakte, Mietverträge, Tickets, Anfragen und Dokumente – von überall aus, ohne vorher die Liste zu öffnen. Geben Sie einen Teil eines Namens, einer Adresse oder einer Nummer ein und öffnen Sie den Datensatz per Klick oder Tastatur.

## Wer darf das? {#permissions}

Alle Mitarbeitenden. Sie finden nur, was Ihre Rolle ohnehin sehen darf: E-Mail-Adressen, Telefonnummern und IBANs von Kontakten werden nur für Rollen durchsucht, die personenbezogene Daten sehen (Administrator, Objektbetreuer, Sachbearbeiter). Die Aktionen unter den Treffern erscheinen nur, wenn Ihre Rolle sie ausführen darf.

<!-- requirement 141, decisions 376, 379 -->

## Schritt für Schritt {#steps}

![Die Suche mit Treffern für „lind“](search-panel.png)

1. Klicken Sie oben auf das Feld **Liegenschaften, Kontakte, Verträge suchen …** oder drücken Sie die Taste **/**.
2. Geben Sie mindestens zwei Zeichen ein. Nach einer kurzen Pause erscheinen die Treffer, nach Art gruppiert, höchstens fünf je Gruppe, rechts die Zahl aller Treffer. Der passende Teil ist unterstrichen. Ein Dokument, das über seinen Text gefunden wurde, zeigt die Fundstelle mit den gefundenen Wörtern.
3. Öffnen Sie einen Treffer per Klick. Mit der Tastatur: **↑** und **↓** wählen aus, **Enter** öffnet, **Strg+Enter** (Mac: **⌘+Enter**) öffnet in einem neuen Tab, **Esc** schließt die Suche.
4. Die Chips unter dem Feld beschränken die Suche auf eine Art, zum Beispiel **Kontakte**.
5. Unter den Treffern bieten **Aktionen** an, was zum besten Treffer passt: **Neues Ticket für …** bei einer Liegenschaft, **Brief an … schreiben** bei einem Kontakt oder Mietvertrag.

![Ein über seinen Text gefundenes Dokument mit Fundstelle](search-full-text.png)

Bei leerem Feld zeigt die Suche die Datensätze, die Sie **zuletzt geöffnet** haben – die letzten acht.

## Alle Treffer {#results}

![Alle Treffer für „lind“](search-results.png)

**Alle … Treffer anzeigen** unten in der Suche öffnet die Seite **Suche** mit allen Treffern: zehn je Art, weitere mit **… weitere anzeigen** (bis 50 je Art; darüber hinaus grenzen Sie die Suche ein). Die Chips oben beschränken die Seite auf eine Art.

## Auf dem Telefon {#phone}

![Die Suche auf einem Telefon](search-phone.png)

Auf dem Telefon öffnet die Lupe oben rechts die Suche über den ganzen Bildschirm. <!-- decision 507 --> Der Pfeil oben links schließt sie wieder.

## Gut zu wissen {#good-to-know}

- **Groß- und Kleinschreibung und Akzente spielen keine Rolle:** „strasse“ findet „Lindenstraße“, „muller“ findet „Müller“.
- **Was durchsucht wird:** Liegenschaften nach Name, Straße, Ort und Postleitzahl; Mietobjekte nach Name und Liegenschaft; Kontakte nach Name und Firma (mit personenbezogenen Daten auch E-Mail, Telefon und IBAN); Mietverträge nach Nummer, Mietern und Liegenschaft; Tickets nach Nummer („T-000012“ oder „12“) und Titel; Anfragen nach Absender und Liegenschaft; Dokumente nach Titel, Dateiname und dem Text darin (siehe [Volltextsuche](documents.md#full-text)); Dokumente von Kontakten nur mit personenbezogenen Daten.
- **Reihenfolge:** Treffer, die mit dem Eingegebenen beginnen, stehen vorn; archivierte Liegenschaften, beendete Mietverträge und erledigte Tickets stehen am Ende und sind gekennzeichnet.
- **Zuletzt geöffnet** wird nur in diesem Browser gespeichert, getrennt je Benutzer; nicht auf dem Server, und es wandert nicht mit auf ein anderes Gerät.

<!-- decisions 377, 378 -->

## Rechtlicher Hintergrund {#legal}

Die Suche zeigt nichts, was Ihre Rolle nicht auch auf den Seiten selbst sehen könnte; persönliche Kontaktdaten werden nur mit der Berechtigung durchsucht, sie zu sehen (Art. 5 Abs. 1 lit. c DSGVO, Datenminimierung). Die Liste der zuletzt geöffneten Datensätze bleibt in Ihrem Browser und lässt sich durch Löschen der Websitedaten entfernen. Keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Erste Schritte](getting-started.md)
- [Benutzer und Rollen](users-and-roles.md)
- [Auf Telefon und Tablet](phone-and-tablet.md#staff)
