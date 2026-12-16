# Versammlungen und Beschlüsse

Die Eigentümer entscheiden in Eigentümerversammlungen oder im Umlaufverfahren. Die Anwendung bereitet die Versammlung mit Tagesordnung und Einladung vor, hält Anwesenheit und Abstimmungen fest, berechnet die Ergebnisse, erstellt das Protokoll und führt die Beschlusssammlung.

## Wer darf das? {#permissions}

- **Administratoren**, **Objektbetreuer** und **Sachbearbeiter** planen Versammlungen, laden ein, erfassen Abstimmungen und führen die Beschlusssammlung.
- Einen Beschluss umzusetzen, der einen Wirtschaftsplan aktiviert, eine Abrechnung abschließt, eine Sonderumlage fordert oder einen Schlüssel ändert, braucht zusätzlich das Recht dieser Aktion.

<!-- decisions 71, 111 -->

## Eine Versammlung planen {#plan}

Auf der Seite der Gemeinschaft **Versammlungen** › **Versammlung planen**: Art (ordentlich oder außerordentlich), Datum und Uhrzeit, Ort und **Online-Teilnahme**, falls beschlossen. Dann die **Tagesordnung**:

- je Punkt Titel, Erläuterung, **Beschlussvorschlag** und Art (**Beschluss** oder **Information**);
- die nötige **Mehrheit**: einfach, qualifiziert (§ 21 Abs. 2 WEG) oder Allstimmigkeit;
- auf Wunsch die **Wirkung bei Umsetzung**: Wirtschaftsplan aktivieren, Jahresabrechnung abschließen, Sonderumlage fordern oder Schlüssel ändern.

![Versammlung](weg-meetings-page.png)

## Einladen {#invite}

**Einladung versenden** schickt die Einladung mit Tagesordnung an alle Eigentümer – per E-Mail, wenn der Eigentümer eine Adresse hat, sonst per Post (**Einladung (PDF)** zum Drucken). Liegen weniger als drei Wochen bis zur Versammlung, warnt die Anwendung (§ 24 Abs. 4 WEG), erlaubt den Versand für dringende Fälle aber trotzdem.

Für eine Einheit mit einem [Empfänger der Post](ownership.md#good-to-know) wird nur dieser Eigentümer für die Einheit eingeladen; ein Miteigentümer, dem eine weitere Einheit ohne Empfänger gehört, wird über diese Einheit trotzdem eingeladen. <!-- decision 610 -->

Einladung, Protokoll und Beschlusssammlung sind Dokumentvorlagen; siehe [Dokumentvorlagen](templates.md#documents).

<!-- decision 111 -->

## Während der Versammlung {#meeting}

- **Anwesenheit:** je Einheit **Anwesend**, **Online**, **Vollmacht** (mit der **Bevollmächtigten Person**) oder **Abwesend**. Die Seite zeigt die vertretenen Stimmen und Anteile; eine Beschlussfähigkeit ist nicht nötig.
- **Abstimmungen:** je Tagesordnungspunkt entweder Summen (Ja, Nein, Enthaltungen) oder je Eigentümer. Die Anwendung berechnet das Ergebnis nach dem Stimmprinzip der Gemeinschaft.

**Stimmprinzipien** – Beispiel: Eigentümer A (W1), B (W2 und W3), C (W4); A Ja, B Nein, C Ja.

- **Kopfprinzip** (eine Stimme je Eigentümer, gesetzlicher Regelfall): 2 Ja, 1 Nein → **angenommen**.
- **Wertprinzip** (wenn die Teilungserklärung es bestimmt): Ja 300 + 200 = 500, Nein 250 + 250 = 500 → Gleichstand → **abgelehnt** (eine Mehrheit braucht mehr Ja als Nein).
- **Objektprinzip**: eine Stimme je Einheit.

Enthaltungen zählen nicht. Miteigentümer einer Einheit stimmen gemeinsam; stimmen sie unterschiedlich, ist die Stimme der Einheit ungültig.

<!-- decision 111, requirement 031 -->

## Die Versammlung abschließen {#close}

**Versammlung abschließen** mit **Versammlungsleitung** und Protokollführung, dann **Abschließen und Beschlüsse eintragen**: Jeder Beschlusspunkt – angenommen oder abgelehnt – kommt mit der nächsten Nummer in die Beschlusssammlung, und das **Protokoll (PDF)** wird erstellt. Unterschreiben Sie das Protokoll außerhalb der Anwendung und laden Sie den Scan als **Unterschriebenes Protokoll** hoch.

<!-- decision 112 -->

## Beschlusssammlung {#register}

**Beschlüsse** listet alle Beschlüsse der Gemeinschaft mit Nummer, Datum, Art (Versammlung, Umlauf, Gericht), Wortlaut und Ergebnis; durchsuchbar; **Beschlusssammlung (PDF)** exportiert sie, zum Beispiel für Kaufinteressenten.

- Einträge werden nie gelöscht. **Vermerken** hält fest, dass ein Beschluss angefochten, gerichtlich für ungültig erklärt oder aufgehoben wurde, oder ergänzt einen Vermerk.
- **Umsetzen** führt die Wirkung eines angenommenen Beschlusses aus (zum Beispiel aktiviert es den Wirtschaftsplan).
- **Entscheidung eintragen** erfasst eine Gerichtsentscheidung.

<!-- decision 112 -->

## Umlaufbeschlüsse {#written}

Ohne Versammlung können die Eigentümer schriftlich entscheiden: **Umlaufbeschlüsse** › **Vorschlagen**, dann **An Eigentümer senden**. Erfassen Sie die Zustimmung oder Ablehnung jedes Eigentümers; **Abschließen und eintragen** fasst den Beschluss, wenn alle Eigentümer zugestimmt haben – oder die Mehrheit, wenn ein früherer Beschluss das zulässt (**Mehrheit durch früheren Beschluss zugelassen**).

<!-- decision 113 -->

## Gut zu wissen {#good-to-know}

- Protokolle und Beschlusssammlung enthalten Namen von Eigentümern; im Eigentümerportal sehen sie nur Eigentümer derselben Gemeinschaft.
- Eine abgesagte Versammlung braucht eine neue Einladung.

<!-- decisions 112, 116 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

§ 23 Abs. 3 WEG (Umlaufbeschlüsse), § 24 Abs. 4 WEG (Einladung in Textform mindestens drei Wochen vorher), § 24 Abs. 7 WEG (Beschlusssammlung), § 25 WEG (Mehrheit und Stimmrecht), § 21 Abs. 2 WEG (qualifizierte Mehrheit für bestimmte Maßnahmen). Diese Hilfe ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [WEG-Gemeinschaft](weg-community.md)
- [Wirtschaftsplan und Hausgeld](weg-house-money.md#activate)
- [Jahresabrechnung](weg-annual-statement.md#finalize)
