# Bestätigung per Link

Übergabeprotokolle, Schlüsselquittungen, Hausordnungen oder die Zustimmung zu einer Mieterhöhung müssen nicht mehr auf Papier hinaus und unterschrieben zurückkommen. Senden Sie das Dokument zur Bestätigung: Jeder Empfänger öffnet einen persönlichen Link (oder das Portal), liest das Dokument, gibt seinen Namen ein, setzt einen Haken und kann mit dem Finger unterschreiben. OpenTenancy legt das bestätigte PDF mit einer Nachweisseite ab.

## Wer darf das? {#permissions}

Wer das Dokument erstellen darf, darf es auch zur Bestätigung senden:

- Übergabeprotokolle, Schlüsselquittungen und Hausordnungen: **Administratoren**, **Verwalter** und **Sachbearbeiter**,
- Zustimmung zur Mieterhöhung und jedes andere Dokument: alle, die Briefe schreiben dürfen,
- SEPA-Mandate: **Administratoren**, **Verwalter** und **Buchhalter**.

Alle sehen die Bestätigungen eines Mietvertrags oder Kontakts. Empfänger brauchen keine Anmeldung. Links kopieren kann nur, wer zur Bestätigung senden darf; Dokumente von Kontakten senden nur Administratoren, Objektbetreuer und Sachbearbeiter.

<!-- requirement 185 -->

## Dokument zur Bestätigung senden {#send}

1. Öffnen Sie das Mietvertrag (oder den Kontakt) und den Reiter **Dokumente**. Die Karte **Bestätigungen per Link** listet alles bisher Gesendete.
2. Klicken Sie auf **Zur Bestätigung senden** und wählen Sie, **Was bestätigt wird**:
   - **Übergabeprotokoll**, **Schlüsselquittung** oder **Dokument**: Wählen Sie das PDF des Mietvertrags oder Kontakts. Mietverträge werden nicht angeboten, siehe [Rechtlicher Hintergrund](confirmations.md#legal), <!-- requirement 185, decision 628 -->
   - **Hausordnung**: Die aktuelle Hausordnung der Liegenschaft wird gesendet,
   - **Zustimmung zur Mieterhöhung**: Wählen Sie das Erhöhungsverlangen und die erklärte Mieterhöhung,
   - **SEPA-Lastschriftmandat**: Wählen Sie das wartende Mandat; sein Formular wird gesendet.
3. Haken Sie die **Empfänger** an. Die aktuellen Mieter sind vorausgewählt; jeder Empfänger bestätigt einzeln. Ein SEPA-Mandat geht nur an den Kontoinhaber.
4. Schreiben Sie bei Bedarf eine **Nachricht** und klicken Sie auf **Senden**.

![Zur Bestätigung senden](confirmations-dialog.png)

Abkürzungen: Das Symbol **Per Link zur Bestätigung senden** neben einem abgeschlossenen Übergabeprotokoll, **Zustimmung per Link einholen** neben einer erklärten Erhöhung auf die Vergleichsmiete und **Mandat online per Link erteilen lassen** im Menü eines wartenden Mandats öffnen denselben Dialog mit allem vorausgewählt.

Empfänger mit E-Mail-Adresse bekommen den Link per E-Mail. Für Empfänger ohne E-Mail-Adresse klicken Sie auf **Link kopieren** und geben ihn weiter, z. B. per SMS. Empfänger mit Portalzugang finden das Dokument auch im Portal unter **Bestätigungen**.

<!-- decisions 531, 532, 535 -->

## Was der Empfänger sieht {#recipient}

Die Seite des Links zeigt das Dokument, die Nachricht und den zu bestätigenden Text, z. B. „Ich bestätige, dass das Übergabeprotokoll … die Übergabe richtig wiedergibt.“ Der Empfänger gibt seinen vollständigen Namen ein, hakt **Ich bestätige den obigen Text.** an, kann mit dem Finger unterschreiben und klickt auf **Bestätigen** – oder auf **Ablehnen** mit Grund. Bei einem SEPA-Mandat fragt die Seite zusätzlich nach **Kontoinhaber** und **IBAN**.

![Die Seite des Links auf dem Handy](confirmations-page.png)

<!-- decision 532 -->

## Das bestätigte PDF und seine Nachweisseite {#proof}

Wenn ein Empfänger bestätigt, hängt OpenTenancy eine Nachweisseite an das Dokument an und legt es beim Mietvertrag oder Kontakt ab (Kategorie **Bestätigung**, auch im Portal freigegeben). Die Nachweisseite zeigt:

- Art und Titel des Dokuments und seinen SHA-256-Wert – er kennzeichnet das bestätigte Dokument unverändert,
- den Empfänger, den eingegebenen Namen und die Unterschrift, falls gegeben,
- den Zeitpunkt der Bestätigung (Europe/Berlin) und des Links,
- die auf das Netz gekürzte IP-Adresse (z. B. 192.0.2.0/24) und das Gerät (z. B. Chrome / Android),
- bei einem SEPA-Mandat Kontoinhaber und IBAN.

Das Originaldokument bleibt unverändert.

Was danach passiert:

- **Zustimmung zur Mieterhöhung**: Sobald alle Empfänger bestätigt haben, wird die Zustimmung mit dem Datum der letzten Bestätigung an der Mieterhöhung eingetragen; die neue Miete gilt ab dem Wirkungsdatum.
- **SEPA-Mandat**: Das Mandat wird aktiv, mit dem Bestätigungsdatum als Unterschriftsdatum, Kontoinhaber und IBAN wie eingegeben und dem bestätigten Formular als Dokument.

<!-- decision 533 -->

## Nachverfolgen {#follow-up}

Die Karte zeigt den Status je Empfänger: **Gesendet**, **Geöffnet**, **Bestätigt**, **Abgelehnt** (mit Grund), **Abgelaufen** oder **Zurückgezogen**. **Bestätigtes PDF öffnen** zeigt das Ergebnis.

![Bestätigungen eines Mietvertrags](confirmations-section.png)

- Links gelten 14 Tage. Nach 7 Tagen bekommen Empfänger, denen der Link per E-Mail ging, eine Erinnerung.
- Läuft ein Link ohne Antwort ab, erhalten Sie eine [Benachrichtigung](notifications.md#occasions). Senden Sie dann einen neuen Link, oder holen Sie die Unterschrift auf Papier ein. <!-- requirement 211, decision 598 -->
- **Neuen Link senden** schickt einem Empfänger einen neuen Link; der alte funktioniert nicht mehr und die 14 Tage beginnen neu.
- **Zurückziehen** beendet alle offenen Links einer Anfrage; bereits erteilte Bestätigungen bleiben. Die Seite zeigt das Dokument dann nicht mehr.

<!-- decision 534 -->

## Gut zu wissen {#good-to-know}

- Ein Link ist persönlich: Wer ihn hat, kann das Dokument sehen und antworten, bis er abläuft. Empfänger sollten ihn nicht weiterleiten.
- Wurde das Dokument nach dem Senden geändert, erlauben die offenen Links keine Antwort mehr; senden Sie es erneut.
- Jeder Mieter bestätigt einzeln; eine Mieterhöhung gilt erst als zugestimmt, wenn alle gewählten Mieter bestätigt haben.
- Mietverträge werden nicht zur Bestätigung angeboten (siehe rechtlicher Hintergrund).
- Gesendet wird die aktuelle Fassung der Hausordnung der Liegenschaft; eine neue Fassung braucht eine neue Anfrage.

<!-- requirement 185, decisions 531–535 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

Die Bestätigung per Link ist eine einfache elektronische Bestätigung mit Nachweisseite, keine qualifizierte elektronische Signatur. Sie erfüllt die Textform (§ 126b BGB), die für die Zustimmung zur Mieterhöhung (§ 558b BGB) und für die Kenntnisnahme von Protokollen und Hausordnungen genügt. Ein SEPA-Mandat kann elektronisch erteilt werden, wenn der Zahlungsempfänger es nachweisen kann; bewahren Sie das bestätigte Formular auf. Befristete Mietverträge über mehr als ein Jahr brauchen die Schriftform (§ 550 BGB): Unterschreiben Sie sie auf Papier oder mit einer qualifizierten elektronischen Signatur. Keine Rechtsberatung.

<!-- decision 531 -->

## Verwandte Kapitel {#related}

- [Übergabeprotokolle](handover-protocols.md)
- [Schlüssel](keys.md)
- [Mietanpassungen](rent-adjustments.md)
- [Lastschrift](direct-debit.md)
- [Dokumente](documents.md)
