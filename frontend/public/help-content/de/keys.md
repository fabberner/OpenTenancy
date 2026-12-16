# Schlüssel

Wer welchen Schlüssel hat, ist eine Frage der Sicherheit und der Haftung: Ein verlorener Schlüssel einer Schließanlage kann bedeuten, dass viele Zylinder getauscht werden müssen. Das Schlüsselverzeichnis führt je Liegenschaft Schließanlagen, Schlüsselarten und nummerierte Schlüssel mit Ausgabe, Rückgabe und Verlust.

![Schlüsselverzeichnis](keys-register.png)

## Wer darf das? {#permissions}

**Administratoren**, **Objektbetreuer** und **Sachbearbeiter** führen das Verzeichnis, geben Schlüssel aus und nehmen sie zurück. Alle anderen Rollen sehen es. Mieter sehen im Portal ihre eigenen Schlüssel.

<!-- decisions 478, 481 -->

## Das Verzeichnis anlegen {#register}

1. Öffnen Sie den Reiter **Schlüssel** der Liegenschaft.
2. **Schließanlage erfassen**: Bezeichnung, Hersteller, Anlagennummer und wo die **Sicherungskarte** liegt, die man für Nachschlüssel braucht.
3. **Schlüsselart hinzufügen**: Bezeichnung (z. B. „Wohnung 3 – Gruppenschlüssel“), **Art**, die Schließanlage und die **Schließstellen**, die der Schlüssel öffnet: **Schließstelle hinzufügen** ergänzt eine Zeile mit der Bezeichnung der **Schließstelle**, z. B. „Haustür“, „Wohnung 3“, „Keller 3“, und dem **Ort** – einem Gebäude oder einer Einheit der Liegenschaft oder „–“. **Anzahl Schlüssel** legt gleich nummerierte Schlüssel an (1, 2, …).
4. **Schlüssel hinzufügen** an einer Schlüsselart fragt nach der **Anzahl Schlüssel** (1 bis 50) und legt sie mit den nächsten Nummern an.

Die Kopfzeile jeder Schlüsselart zählt ihre Schlüssel, zum Beispiel „2 vorrätig · 1 ausgegeben · 1 verloren“; die Schließstellen stehen mit ihrem Ort dabei: „Schließt: Haustür (Haus A), Wohnung 3 (W3), Keller 3“.

Schlüssel ohne Schließanlage – etwa Briefkastenschlüssel – legen Sie mit **Keine Schließanlage** an.

## Ausgeben und zurücknehmen {#issue}

1. Haken Sie die Schlüssel an. Vorrätige Schlüssel lassen sich **Ausgeben**, ausgegebene **Zurücknehmen**.
2. Wählen Sie beim Ausgeben, an wen: einen **Mietvertrag**, einen **Kontakt** (z. B. einen Dienstleister), einen **Mitarbeiter** oder eine **andere Person**.
3. **Schlüsselquittung erstellen** schreibt ein PDF mit den Schlüsseln, das die Person auf dem Gerät unterschreibt – oder später auf dem Ausdruck. Die Quittung wird beim Mietvertrag (im Portal sichtbar), beim Kontakt oder bei der Liegenschaft abgelegt.

Der Mietvertrag und der Kontakt zeigen die Schlüssel, die sie haben; der **Verlauf** des Reiters zeigt alle Buchungen.

Statt auf Papier zu unterschreiben, kann der Empfänger die Quittung online bestätigen: Senden Sie sie mit **Schlüsselquittung** über [Bestätigung per Link](confirmations.md#send).

<!-- decision 479 -->

## Mit dem Übergabeprotokoll {#handover}

Im [Übergabeprotokoll](handover-protocols.md#fill-in) haken Sie unter **Schlüssel** die Schlüssel aus dem Verzeichnis an: beim Einzug vorrätige Schlüssel, beim Auszug die Schlüssel des Mietvertrags. Mit dem Abschluss des Protokolls werden sie ausgegeben bzw. zurückgenommen. Fehlen beim Auszug Schlüssel, zeigt das Protokoll eine Warnung; diese Schlüssel bleiben beim Mietvertrag ausgegeben.

## Verlust {#loss}

**Verlust melden** an einem Schlüssel fragt nach einer Notiz – zum Beispiel, wer die Kosten trägt – und zeigt danach die **betroffenen Schließstellen**: die Schließstellen der Schlüsselart, bei einem **Generalschlüssel** alle Schließstellen der Schließanlage. **Ticket „Zylinder tauschen“** legt ein [Ticket](tickets.md) mit diesen Schließstellen an. Ein wiedergefundener Schlüssel kommt mit **Wiedergefunden** zurück in den Vorrat.

<!-- decision 480 -->

## Gut zu wissen {#good-to-know}

- Eine Schlüsselart mit ausgegebenen Schlüsseln lässt sich nicht löschen.
- Ältere Übergabeprotokolle behalten ihre Schlüsselanzahlen; die Anzahl-Zeilen gibt es weiterhin für Schlüssel außerhalb des Verzeichnisses.
- Endet ein Mietvertrag oder hat er geendet und sind noch Schlüssel aus dem Verzeichnis an ihn ausgegeben, warnt die [Seite des Mietvertrags](leases.md#end) mit einem Link zu den Schlüsseln.
- Der Prozess „Kündigung und Auszug“ hat den Schritt „Alle Schlüssel aus dem Schlüsselbuch zurücknehmen“: Er listet die noch an das Mietverhältnis ausgegebenen Schlüssel und hakt sich selbst ab, wenn der letzte zurückgegeben ist – im Verzeichnis oder mit dem Auszugsprotokoll. Ohne Schlüsselverzeichnis überspringen Sie ihn; siehe [Schritte, die sich selbst abhaken](processes.md#automatic).

<!-- requirement 176 -->
<!-- requirement 216, decision 616 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

Ob ein Mieter einen verlorenen Schlüssel und den Austausch einer Schließanlage bezahlen muss, hängt vom Mietvertrag und vom Einzelfall ab (Sicherheitsrisiko, Verschulden). Das Verzeichnis hält die Kosten nur als Notiz fest. Das ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Bestätigung per Link](confirmations.md)
- [Übergabeprotokolle](handover-protocols.md)
- [Tickets](tickets.md)
