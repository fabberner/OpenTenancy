# Lastschrift

Mit einem SEPA-Lastschriftmandat ziehen Sie Miete und Hausgeld selbst ein, statt auf Überweisungen zu warten. OpenTenancy erstellt je Monat einen Lastschriftlauf aus den offenen Beträgen, kündigt sie den Zahlungspflichtigen an und erzeugt die Datei (pain.008) für Ihr Online-Banking. Der Kontoauszugsimport erkennt die Einzüge und Rücklastschriften.

## Wer darf das? {#permissions}

- **Administratoren**, **Verwalter** und **Buchhaltung** erfassen Mandate und erstellen Lastschriftläufe.
- Die Gläubiger-ID tragen **Administratoren** und **Buchhaltung** ein.
- Alle anderen sehen Mandate und Läufe; die vollständige IBAN sehen nur Rollen, die personenbezogene Daten sehen oder Zahlungen buchen.

<!-- decisions 71, 515; requirement 181 -->

## Gläubiger-ID {#creditor-id}

Für Lastschriften brauchen Sie eine Gläubiger-Identifikationsnummer der Deutschen Bundesbank (beantragt online unter glaeubiger-id.bundesbank.de).

1. Öffnen Sie **Buchhaltung** › **Einnahmen** › **Lastschriften** und den Reiter **Gläubiger-ID**.
2. Tragen Sie die **Gläubiger-ID der Organisation** ein und klicken Sie auf **Speichern**.
3. Eine Wohnungseigentümergemeinschaft zieht mit ihrer eigenen Gläubiger-ID ein: Tragen Sie sie unter **Bankkonten mit eigener Gläubiger-ID** beim Hausgeldkonto der Gemeinschaft ein.

![Gläubiger-ID](direct-debit-creditor-id.png)

<!-- decision 510 -->

## Mandate {#mandates}

Das Mandat erfassen Sie im Mietvertrag im Reiter **Mietkonto** bzw. auf dem Hausgeldkonto einer Einheit unter **SEPA-Mandate**.

1. Klicken Sie auf **Neues Mandat**, prüfen Sie den **Kontoinhaber** und tragen Sie die **IBAN** ein.
2. Ist das unterschriebene Formular schon da, tragen Sie **Unterschrieben am** ein – das Mandat ist dann **Aktiv**. Sonst bleibt das Feld leer, und das Mandat **wartet auf Unterschrift**.
3. Über das Menü (⋮) laden Sie das **Mandatsformular (PDF)** zum Unterschreiben herunter und laden später mit **Unterschriebenes Formular hochladen** das unterschriebene Formular hoch; es wird beim Mietvertrag bzw. bei der Liegenschaft abgelegt.

![SEPA-Mandate im Mietkonto](direct-debit-mandates.png)

Statt des Papierformulars kann der Mieter ein wartendes Mandat online erteilen: **Mandat online per Link erteilen lassen** im Menü sendet das Formular; der Mieter bestätigt mit Kontoinhaber und IBAN, und das Mandat wird **Aktiv** – siehe [Bestätigung per Link](confirmations.md#proof).

Die **Mandatsreferenz** entsteht aus der Vertragsnummer, z. B. M-000001-01. Je Mietvertrag bzw. Hausgeldkonto gibt es höchstens ein aktives Mandat; nach einem Kontowechsel widerrufen Sie das alte und erfassen ein neues.

<!-- decision 511 -->

## Lastschriftlauf {#runs}

1. **Buchhaltung** › **Einnahmen** › **Lastschriften** › **Neuer Lauf**: Wählen Sie das **Bankkonto**, den **Monat** und das **Einzugsdatum**. Das Einzugsdatum muss ein Bankarbeitstag mindestens zwei Arbeitstage im Voraus sein.
2. OpenTenancy legt je aktivem Mandat eine Position mit den offenen Miet- bzw. Hausgeldbeträgen des Monats an. Rückstände früherer Monate werden nicht eingezogen. Legen Sie den Lauf vor dem Monat an, gibt es dessen Sollstellungen noch nicht: Der Betrag wird dann aus den Mietbestandteilen bzw. dem zuletzt gebuchten Hausgeld geplant, und der Einzug begleicht später die Sollstellungen dieses Monats. Mit **Auch Nachzahlungen aus Nebenkostenabrechnungen einziehen** kommen fällige Abrechnungssalden hinzu.
3. Einzelne Positionen nehmen Sie mit dem Haken **Einziehen** heraus.
4. **Vorabankündigungen senden** schickt jedem Zahlungspflichtigen mit E-Mail-Adresse Betrag, Einzugsdatum, Mandatsreferenz und Gläubiger-ID. Wer keine E-Mail-Adresse hat, wird genannt: Kündigen Sie per Brief an und klicken Sie auf **Als angekündigt markieren**.
5. **Datei erstellen** lädt die Datei herunter. Laden Sie sie im Online-Banking hoch und klicken Sie auf **Als übermittelt markieren**. Danach lässt er sich nicht mehr ändern; **Datei herunterladen** liefert dieselbe Datei erneut.

![Lastschriftlauf](direct-debit-run.png)

<!-- decisions 512–514 -->

## Einzüge und Rücklastschriften {#returns}

Importieren Sie den Kontoauszug wie gewohnt (siehe [Kontoauszüge importieren](payments.md#import)):

- Ein **Einzug** wird über seine Ende-zu-Ende-Referenz erkannt und genau den eingezogenen Beträgen zugeordnet. Bucht die Bank den Lauf als eine Sammelgutschrift, teilt OpenTenancy sie in einen Einzug je Position auf.
- Eine **Rücklastschrift** macht die Beträge wieder offen; die Zahlung erhält den Status **Rücklastschrift**. Die Bankgebühr wird als **Rücklastschriftgebühr** dem Mieter- bzw. Hausgeldkonto belastet. Im Lauf und beim Mandat steht der Rückgabegrund.
- Bei Widerspruch, fehlendem Mandat, erloschenem Konto oder Tod des Zahlungspflichtigen wird das Mandat **ausgesetzt** und nicht mehr eingezogen. Klären Sie den Fall und klicken Sie auf **Wieder aktivieren** oder widerrufen Sie es.

<!-- decision 514 -->

## Gut zu wissen {#good-to-know}

- Die erste Lastschrift eines Mandats wird als **Erstlastschrift**, alle weiteren als **Folgelastschrift** übermittelt.
- Ein Mandat verfällt, wenn es 36 Monate nicht genutzt wurde; OpenTenancy nimmt es dann nicht mehr in Läufe auf.
- Die Vorabankündigung ist erledigt, solange sich der Betrag nicht ändert – nach einer Mieterhöhung oder Vorauszahlungsanpassung kündigen Sie neu an.
- Ein online unterschriebenes Mandat über einen Bestätigungslink folgt in einer späteren Version.

<!-- decision 512 -->

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

Die SEPA-Basislastschrift richtet sich nach dem Regelwerk des European Payments Council (SDD Core Rulebook) und § 675x BGB: Der Zahlungspflichtige kann eine autorisierte Lastschrift innerhalb von acht Wochen ohne Angabe von Gründen zurückgeben, eine nicht autorisierte innerhalb von 13 Monaten. Die Vorabankündigung (Pre-Notification) ist nach dem Regelwerk 14 Kalendertage vor dem Einzug fällig, sofern nichts anderes vereinbart ist. Diese Hilfe ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Bestätigung per Link](confirmations.md)
- [Zahlungen](payments.md)
- [Mieterkonto](charges.md)
- [Mahnwesen](dunning.md)
