# Offene Posten und Mahnwesen

Sie sehen auf einen Blick, welche Mieter mit welchen Beträgen im Rückstand sind. Die Anwendung schlägt Mahnungen vor, Sie prüfen und geben sie frei – nichts wird ohne Freigabe verschickt.

## Wer darf das? {#permissions}

- **Administratoren**, **Objektbetreuer** und **Buchhaltung** erstellen Vorschläge, geben Mahnungen frei, verwerfen und stornieren sie.
- Die **Einstellungen** des Mahnwesens ändern **Administratoren** und **Buchhaltung**.
- Alle anderen sehen die offenen Posten.

<!-- decision 71, requirement 022 -->

## Offene Posten {#open-items}

Öffnen Sie **Buchhaltung** › **Einnahmen** › **Offene Posten und Mahnwesen**. Der Reiter **Offene Posten** listet alle Mietverträge mit fehlenden Sollstellungen: Mieter, Liegenschaft, fehlender Betrag, älteste Fälligkeit, ihr **Alter** und die letzte Mahnstufe. Der höchste fehlende Betrag steht oben.

- Die Chips über der Liste filtern nach **Liegenschaft**, nach Mahn-**Stufe** („Keine Mahnung“ oder die Bezeichnungen Ihrer drei Stufen, für Mietverträge, deren letzte Mahnung diese Stufe hat) und nach **Alter**: bis 30 Tage, 31–60 Tage, 61–90 Tage oder über 90 Tage nach Fälligkeit.
- Klicken Sie auf die Spaltenüberschrift **Überfällig** oder **Alter**, um nach dem fehlenden Betrag oder nach dem Alter zu sortieren, ein weiteres Mal für die andere Richtung.
- Unter der Liste zeigt **Summe je Liegenschaft** für jede Liegenschaft die Mietverträge im Rückstand und ihren fehlenden Betrag, in der letzten Zeile die **Summe**. Die Summen folgen den Filtern, nicht der Seite der Liste.
- Filter und Sortierung stehen in der Adresse der Seite; ein Lesezeichen oder die Zurück-Taste des Browsers führt zur selben Liste.

![Offene Posten](dunning-open-items.png)

Beispiel: Im Lindenhof fehlen bei zwei Mietverträgen 450,00 € und 1.210,50 €, in der Gartenstraße bei einem Mietvertrag 95,00 €. Die Summen zeigen den Lindenhof mit 2 Mietverträgen und 1.660,50 €, die Gartenstraße mit 1 Mietvertrag und 95,00 € und eine Summe von 1.755,50 €. Mit dem Filter **Stufe** auf Ihrer ersten Stufe (zum Beispiel „Zahlungserinnerung“) bleiben nur die Mietverträge, deren letzte Mahnung diese Stufe hatte, und die Summen zeigen nur deren Beträge.

<!-- requirement 214 -->

Eine Sollstellung **fehlt**, wenn sie nach ihrer Fälligkeit plus den Tagen der Einstellung **Miete gilt als fehlend nach (Tagen)** nicht vollständig bezahlt ist (Voreinstellung 3; zum Beispiel fällig am 3. Dezember, fehlend ab 7. Dezember). Dieselbe Regel gilt für die Übersicht, die Auswertungen und das Mieterportal – alle sehen dieselben Beträge. Mahnvorschläge behalten ihre eigenen Karenztage (siehe [Einstellungen](dunning.md#settings)).

**Kündigung prüfen** kennzeichnet Mietverträge, deren Rückstand die Schwellen des § 543 Abs. 2 Nr. 3 BGB erreicht: Mietrückstand aus zwei aufeinanderfolgenden Monaten über einer Monatsmiete oder über einen längeren Zeitraum mindestens zwei Monatsmieten. Das ist ein Hinweis, keine rechtliche Bewertung.

<!-- decisions 31, 221, 231 -->

**Exportieren** speichert die Liste mit Suche, Filtern und Sortierung als Excel oder CSV; siehe [Exportieren](reports.md#export).

## Mahnvorschläge {#proposals}

Jede Nacht – oder wenn Sie auf **Vorschläge erstellen** klicken – legt die Anwendung Mahnentwürfe für Mietverträge an, bei denen

- der überfällige Betrag den **Mindestbetrag** erreicht,
- die älteste überfällige Sollstellung länger als die **Karenztage nach Fälligkeit** fällig ist und
- die Frist der letzten Mahnung abgelaufen ist.

Die Stufe steigt mit jeder Mahnung bis **Stufe 3 (letzte)**. Jeder Mietvertrag hat höchstens einen Entwurf; ein neuer Lauf aktualisiert ihn.

## Mahnungen freigeben {#approve}

![Mahnentwürfe](dunning-drafts.png)

1. Öffnen Sie den Reiter **Entwürfe** und prüfen Sie Sollstellungen, Stufe, Gebühr und Frist jedes Entwurfs.
2. **Freigeben** gibt einen Entwurf frei, oder Sie wählen mehrere aus und klicken auf **Auswahl freigeben**. **Verwerfen** entfernt einen Entwurf, den Sie nicht verschicken wollen.
3. Die Freigabe erstellt das Schreiben als PDF in den Dokumenten des Mietvertrags und die Gebühr als Sollstellung. Laden Sie es mit **Schreiben (PDF)** – oder **Alle Schreiben dieser Seite (PDF)** – herunter und verschicken Sie es per Post oder mit **Per E-Mail senden**.

Hat der Mieter inzwischen bezahlt, wird die Freigabe abgelehnt und der Entwurf verworfen.

**Auswahl freigeben** endet mit der Anzahl der Schreiben je Sprache, zum Beispiel „5 Mahnschreiben freigegeben: 4 auf Deutsch, 1 auf Englisch“; jedes Schreiben steht in der Korrespondenzsprache seiner Empfänger. Muss die Mahnvorlage korrigiert werden, wird die Freigabe abgelehnt, bevor eine Gebühr gebucht wird; korrigieren Sie sie unter [Dokumentvorlagen](templates.md#documents) oder setzen Sie sie zurück. <!-- requirement 217 -->

## Versendete Mahnungen und Storno {#cancel}

Der Reiter **Versendete Mahnungen** listet alle freigegebenen Mahnungen; suchen Sie nach Mieter oder Verwendungszweck, filtern Sie nach Stufe, Liegenschaft und Datum, sortieren Sie nach Datum, Stufe oder Betrag. **Mahnung stornieren** – zum Beispiel nach einer versehentlich verschickten Mahnung – bucht ihre Gebühr mit einer Korrektur zurück; das Schreiben bleibt bei den Dokumenten des Mietvertrags.

Sind alle Sollstellungen der letzten Mahnung bezahlt, ist der Mietvertrag ausgeglichen; neue Rückstände beginnen wieder bei Stufe 1.

## Einstellungen {#settings}

Der Reiter **Einstellungen** legt die drei Stufen fest:

| Einstellung                                                 | Voreinstellung |
| ----------------------------------------------------------- | -------------- |
| Bezeichnung jeder Stufe (zum Beispiel „Zahlungserinnerung“) | –              |
| **Gebühr** je Stufe                                         | 0,00 €         |
| **Zahlungsfrist (Tage)**                                    | 14             |
| **Mindestbetrag**                                           | 10,00 €        |
| **Karenztage nach Fälligkeit**                              | 5              |
| **Miete gilt als fehlend nach (Tagen)**                     | 3              |

Die **Karenztage** entscheiden, wann eine Mahnung vorgeschlagen wird; **Miete gilt als fehlend nach** entscheidet, wann eine Sollstellung in den offenen Posten, der Übersicht und im Mieterportal als fehlend erscheint.

Wohnraummietern dürfen nur die tatsächlichen Kosten einer Mahnung berechnet werden; deshalb ist die Gebühr mit 0,00 € voreingestellt. Verzugszinsen berechnet die Anwendung nicht.

<!-- decision 30 -->

## Gut zu wissen {#good-to-know}

- Mahnungen und ihre E-Mails werden in der Korrespondenzsprache des (ersten) Mieters oder Eigentümers geschrieben; siehe [Sprachen](templates.md#languages).
- Mahnschreiben werden auf Deutsch erstellt und enthalten Ihre Organisation, die Mieter, die Adresse der Einheit, den Verwendungszweck, die überfälligen Sollstellungen, die Gebühr, die Summe, die Frist und das Bankkonto für die Zahlung.
- Mahnschreiben sind Briefe an den Mieter: Beim Versand werden sie im Mieterportal freigegeben.
- Hausgeld von Wohnungseigentümern wird genauso gemahnt. Die Mahnung nennt alle Eigentümer des Hausgeldkontos und geht an jeden Eigentümer – oder nur an den [Empfänger der Post](ownership.md#good-to-know) der Einheit, wenn einer markiert ist. <!-- requirement 215 -->
- Die Mahnung zu einem Hausgeldkonto geht an die Postanschrift des Empfängers der Post, sonst des ersten Eigentümers (nach Namen), der eine hat; nur wenn kein Eigentümer eine Postanschrift hat, geht sie an die Liegenschaft, und der Entwurf zeigt **Keine Postanschrift – der Brief geht an die Liegenschaft**. <!-- decision 613 -->

<!-- requirement 009, decisions 92, 106 -->

- **Benachrichtigungen:** Findet der nächtliche Lauf neue Rückstände, wird der Verantwortliche der Liegenschaft benachrichtigt (sonst alle, die in der Buchhaltung arbeiten). Siehe [Benachrichtigungen](notifications.md#occasions).

## Rechtlicher Hintergrund {#legal}

Die folgenden Regeln gelten für Liegenschaften in Deutschland; für andere Länder siehe [Rechtsordnung](jurisdictions.md#framework).

§ 286 BGB: Der Mieter kommt ohne Mahnung in Verzug, wenn die Miete nicht bis zur Fälligkeit bezahlt ist, weil die Fälligkeit nach dem Kalender bestimmt ist. § 543 Abs. 2 Nr. 3 BGB: Der Vermieter kann fristlos kündigen, wenn der Rückstand die oben genannten Beträge erreicht. Diese Hilfe ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Zahlungen und Bankkonten](payments.md)
- [Mieterkonto und Sollstellungen](charges.md)
