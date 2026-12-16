# Rechnungen

Rechnungen von Versorgern und Handwerkern sind die Grundlage der Nebenkostenabrechnung und der Eigentümerabrechnungen. Sie erfassen sie einmal mit Kostenart und Leistungszeitraum; die Anwendung verteilt sie auf die richtigen Abrechnungszeiträume.

## Wer darf das? {#permissions}

**Administratoren**, **Objektbetreuer** und **Buchhaltung** erfassen, ändern und stornieren Rechnungen; alle anderen sehen sie.

<!-- decision 71, requirement 022 -->

## Die Liste der Rechnungen {#list}

**Buchhaltung** › **Ausgaben** › **Rechnungen** listet die Rechnungen mit Rechnungsdatum, Lieferant, Liegenschaft, Kostenart, Leistungszeitraum, Brutto- und umlagefähigem Betrag und Zahlung. Filtern Sie nach Liegenschaft, Kostenart, Jahr und Status – die Liste beginnt mit dem Status „Erfasst“, stornierte Rechnungen erscheinen erst, wenn Sie diesen Filter entfernen oder ändern; suchen Sie nach Lieferant, Rechnungsnummer oder Beschreibung; sortieren Sie nach Rechnungsdatum, Lieferant oder Bruttobetrag.

![Rechnungen](bills-list.png)

**Exportieren** speichert die Liste mit Suche, Filtern und Sortierung als Excel oder CSV; siehe [Exportieren](reports.md#export).

## Eine Rechnung erfassen {#create}

1. Klicken Sie auf **Rechnung erfassen**.
2. Wählen Sie die **Liegenschaft** und – wenn die Rechnung nur ein Gebäude oder eine Einheit betrifft – **Gebäude oder Einheit**.
3. Wählen Sie den **Lieferanten** (einen Kontakt) und die **Kostenart** – die Liste ist nach [Ausgabengruppe](cost-types.md#expense-groups) gegliedert; geben Sie **Rechnungsnummer**, **Rechnungsdatum** und den **Leistungszeitraum** ein.
4. Geben Sie den **Bruttobetrag** und den **umlagefähigen** Teil ein. Bei umlegbaren Kostenarten ist er mit dem Bruttobetrag vorbelegt, sonst mit 0. Bei Reparaturen, Verwaltung und anderen Kosten des Vermieters bleibt er 0 und ist nicht änderbar.
5. Geben Sie die **Arbeitskosten** für haushaltsnahe Dienstleistungen ein, wenn die Rechnung sie ausweist.
6. **Beleg anhängen** fügt das PDF der Rechnung hinzu. **Speichern**.

![Rechnung erfassen](bills-form.png)

Bei Brennstoffrechnungen (Gas, Öl, Pellets) geben Sie außerdem Energie, Brennstoffmenge, CO₂-Emissionen und CO₂-Kosten laut Rechnung ein; die Heizkostenberechnung braucht sie. Eine Handwerkerrechnung lässt sich mit ihrem **Ticket** verknüpfen.

## Aus Paperless-ngx {#paperless}

Mit einer Verbindung zu Paperless-ngx erfassen Sie Rechnungen aus dem Dokumenteneingang mit **Als Rechnung erfassen**: Rechnungsnummer, Betrag, Datum und Lieferant kommen aus Paperless-ngx, Liegenschaft und Kostenart aus der letzten Rechnung des Lieferanten. Siehe [Rechnungen erfassen](paperless.md#bills). Eine solche Rechnung bietet **In Paperless öffnen** in ihrem Fenster und im Menü ihrer Zeile, solange die Verbindung besteht.

<!-- requirement 165 -->

## Aus einem gespeicherten Dokument {#from-document}

Eine Rechnung, die schon in OpenTenancy gespeichert ist – hochgeladen, per E-Mail erhalten oder aus Paperless-ngx abgelegt –, wird mit **Als Rechnung erfassen** im Menü des Dokuments zur Rechnung. Das Dokument wird ohne Kopie zum Beleg der Rechnung; die Werte geben Sie ein. Siehe [Tickets und Rechnungen aus Dokumenten](documents.md#actions).

## Aus einer hineingezogenen Rechnung {#drop}

Ziehen Sie das PDF oder die E-Rechnung aus dem Explorer oder Finder auf die Anwendung und wählen Sie im folgenden Fenster **Als Rechnung erfassen** (bei einer Datei und einer Liegenschaft). Das Fenster für eine neue Rechnung öffnet sich mit der Datei als Beleg; geben Sie die Werte ein oder prüfen Sie sie und klicken Sie auf **Speichern**. Auf dem Telefon gibt es kein Hineinziehen; dort erfassen Sie die Rechnung mit **Rechnung erfassen** und hängen die Datei an. Siehe [Dateien hineinziehen](documents.md#drop).

<!-- requirement 157, decision 412 -->

## E-Rechnungen {#e-invoices}

XRechnungen und ZUGFeRD-Rechnungen werden eingelesen statt abgetippt:

1. Klicken Sie in **Buchhaltung** › **Ausgaben** › **Rechnungen** auf **E-Rechnung einlesen** und wählen Sie die XML-Datei oder das PDF mit der eingebetteten Rechnung.
2. Das Fenster **Rechnung erfassen** öffnet sich mit der Rechnung über den Feldern: Verkäufer, Rechnungsnummer, Summen, Leistungsort, Zahlungsbedingungen und – eingeklappt – die Rechnungspositionen.
3. Aus der Rechnung übernommen werden **Rechnungsnummer**, **Rechnungsdatum**, **Leistungszeitraum**, **Bruttobetrag** und die **Arbeitskosten** der Positionen, die der Verkäufer als Arbeitslohn kennzeichnet (Stunden oder Bezeichnungen wie „Monteurstunde“).
4. Vorgeschlagen werden der **Lieferant** über seine USt-IdNr., seine IBAN oder seinen Namen; die **Liegenschaft** über den Leistungsort, die Ticketnummer in der Käufer- oder Bestellreferenz (z. B. `T-000123`) oder die letzte Rechnung des Lieferanten; **Kostenart** und umlagefähiger Anteil aus dem [Vertrag](service-contracts.md) des Lieferanten für die Liegenschaft oder seiner letzten Rechnung. Vorschläge sind mit **Vorgeschlagen** gekennzeichnet, gelesene Werte mit **Aus der E-Rechnung**.
5. Prüfen Sie die Werte und klicken Sie auf **Speichern**. Die Datei wird an die Rechnung gehängt.

![Rechnung aus einer E-Rechnung](bills-e-invoice.png)

Ist der Verkäufer noch nicht in Ihren Kontakten, legt **Neuer Dienstleister** ihn mit Name, USt-IdNr., Anschrift und IBAN aus der Rechnung an (für Benutzer, die Kontakte ändern dürfen). Die USt-IdNr. eines Lieferanten ohne Nummer wird mit seiner ersten E-Rechnung gemerkt, sodass die nächste Rechnung ihn direkt findet.

E-Rechnungen werden außerdem aus einem E-Mail-Anhang mit der Kennzeichnung **E-Rechnung** im [Posteingang](email.md#e-invoices), aus dem [Paperless-ngx-Eingang](paperless.md#bills) und aus einem gespeicherten Dokument mit **Als Rechnung erfassen** zur Rechnung.

<!-- requirement 182, decisions 516–518 -->

### Prüfungen {#e-invoice-checks}

Das Fenster warnt – speichern bleibt möglich:

- Pflichtangaben nach § 14 UStG fehlen (z. B. USt-IdNr. oder Steuernummer des Verkäufers, Name des Käufers),
- die Positionen ergeben nicht die Nettosumme, die Umsatzsteuer weicht von Steuersatz × Nettobetrag ab oder netto plus Umsatzsteuer weicht vom Bruttobetrag ab,
- das Fälligkeitsdatum ist überschritten,
- eine Rechnung dieses Lieferanten mit dieser Rechnungsnummer ist bereits erfasst,
- die Rechnung ist nicht in Euro (der Betrag wird nicht übernommen) oder eine Gutschrift.

<!-- decision 519 -->

## Leistungszeitraum {#service-period}

Eine Rechnung wird tagesgenau nach ihrem **Leistungszeitraum** verteilt: Nur der Teil im Abrechnungszeitraum zählt.

Beispiel: Gebäudeversicherung 1.460,00 € für 1. Juli 2026 – 30. Juni 2027 (365 Tage). Für die Abrechnung 2027 zählen 181 Tage: 1.460,00 × 181 ÷ 365 = **724,00 €**; der Rest gehört zu 2026.

Ohne Leistungszeitraum zählt die ganze Rechnung in dem Zeitraum, in dem ihr Rechnungsdatum liegt.

<!-- decision 38 -->

## Eine Rechnung bezahlen {#payment}

**Zahlung verknüpfen** zeigt importierte Ausgangszahlungen mit dem Rechnungsbetrag oder der IBAN des Lieferanten. Verknüpfen Sie die richtige; die Rechnung zeigt dann **Bezahlt am**.

<!-- decision 49 -->

## Eine Rechnung stornieren {#void}

Eine falsche Rechnung wird nicht gelöscht, sondern **storniert**: Sie bleibt sichtbar und zählt nicht mehr in Abrechnungen. Rechnungen, die eine abgeschlossene Abrechnung verwendet, lassen sich nicht mehr ändern; stornieren und neu erfassen Sie sie nur zusammen mit einer Korrektur der Abrechnung.

## Einnahmen und Ausgaben {#direction}

Rechnungen sind Ausgaben: Die Liste zeigt den Bruttobetrag mit Minuszeichen, einem Pfeil nach außen und roter Schrift, zum Beispiel „− 350,00 €“. Auch die Zahlungen einer Rechnung sind Ausgaben. Eine stornierte Rechnung zeigt ihren Betrag ohne Richtung. Siehe [Einnahmen und Ausgaben](payments.md#direction).

![Rechnungen mit ihren Beträgen als Ausgaben](bills-list.png)

<!-- requirement 122, decision 360 -->

## Gut zu wissen {#good-to-know}

- Hat eine andere Rechnung desselben Lieferanten dieselbe Rechnungsnummer, warnt das Formular – Lieferanten nummerieren unterschiedlich, deshalb nur eine Warnung.
- Die Arbeitskosten für haushaltsnahe Dienstleistungen (§ 35a EStG) werden wie die Kosten verteilt und in der Abrechnung des Mieters ausgewiesen, damit er sie in der Steuererklärung angeben kann.
- WEG: Eine per Beschluss aus der Rücklage bezahlte Rechnung wird als **Aus Rücklage bezahlt** gekennzeichnet.
- Eine Rechnung zeigt die mit ihr verknüpften **Bildergruppen**, zum Beispiel die Bilder der Arbeiten, die sie bezahlt; siehe [Bildergruppen](properties.md#picture-groups).
- Erhaltungsaufwand lässt sich mit **Steuerlich verteilen** steuerlich auf 2–5 Jahre verteilen; siehe [Erhaltungsaufwand verteilen](tax-overview.md#spread).
- Eine reine XML-E-Rechnung bleibt das Original der Rechnung. OpenTenancy legt eine lesbare PDF-Ansicht daneben ab und verknüpft sie als Beleg der Rechnung; beide stehen in den Dokumenten der Liegenschaft mit der Kennzeichnung **E-Rechnung**. Ein ZUGFeRD-PDF ist selbst lesbar und bleibt das einzige Dokument.
- Arbeitskosten werden aus einer E-Rechnung nur übernommen, wenn der Verkäufer die Positionen eindeutig kennzeichnet; sonst geben Sie sie wie bisher ein.
- Eine Gutschrift wird nicht als neue Rechnung erfasst: Korrigieren Sie die ursprüngliche Rechnung, z. B. indem Sie den Betrag mindern.
- Es gibt nur Grundprüfungen, keine vollständige XRechnung-Validierung. Das Versenden von E-Rechnungen gehört nicht zu OpenTenancy.

<!-- decision 5, requirement 012, decisions 519–521 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

Seit dem 1. Januar 2025 müssen alle Unternehmen in Deutschland – auch Vermieter, die umsatzsteuerpflichtig vermieten, und Hausverwaltungen – elektronische Rechnungen empfangen können (§ 14 UStG in der Fassung des Wachstumschancengesetzes). Eine E-Rechnung ist eine strukturierte Datei im Format der europäischen Norm EN 16931, etwa XRechnung oder ZUGFeRD ab Profil EN 16931; ein einfaches PDF ist keine E-Rechnung. Bis Ende 2026 (für kleinere Unternehmen bis Ende 2027) dürfen Absender noch Papier- oder PDF-Rechnungen stellen. Die E-Rechnung ist in ihrer ursprünglichen Form für die Aufbewahrungsfrist aufzubewahren; deshalb bleibt die XML-Datei das Original. Keine Rechtsberatung.

<!-- requirement 182 -->

## Verwandte Kapitel {#related}

- [Kostenarten und Umlage](cost-types.md)
- [Nebenkostenabrechnungen](utility-statements.md)
- [Zahlungen und Bankkonten](payments.md#outgoing)
