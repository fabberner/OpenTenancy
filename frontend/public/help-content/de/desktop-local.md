# Desktop-App auf diesem Computer

Mit der Desktop-App **OpenTenancy** arbeiten Sie ganz auf einem Computer: ohne Server, ohne Internet und ohne jemanden, der eine Installation betreut. Die App bringt ihre eigene Datenbank mit und legt Dokumente in einem Ordner Ihrer Wahl ab. Sie ist für private Vermieter gedacht, die ihre Häuser selbst verwalten, allein oder mit wenigen Personen am selben Computer.

Bei dieser Arbeitsweise gibt es **kein Portal** für Mieter und Eigentümer: Briefe, Abrechnungen und Mahnungen gehen als PDF per Post oder per E-Mail über Ihr eigenes E-Mail-Konto. Brauchen Sie das Portal oder mehrere Computer, nutzen Sie eine Installation auf einem Server oder NAS (siehe [Installation und Betrieb](installation-and-operation.md#desktop)).

## Wer darf das? {#permissions}

Wer die App installiert, richtet sie ein und wird ihr erster **Administrator**. Administratoren legen weitere Benutzer mit ihren Rollen an, wie bei einer Server-Installation (siehe [Benutzer und Rollen](users-and-roles.md)). Jeder Benutzer kann sein eigenes Passwort ändern. Nur Administratoren sehen **Benutzer und Rollen**.

<!-- decisions 272, 291, requirement 100 -->

## Der erste Start {#first-start}

![Die Startseite mit dem Formular für die Arbeit auf diesem Computer](desktop-local-setup.png)

1. Installieren Sie die App wie in [Die Desktop-App](installation-and-operation.md#desktop) beschrieben und starten Sie sie.
2. Klicken Sie unter **Auf diesem Computer arbeiten** auf **Einrichten**.
3. Geben Sie den **Namen Ihrer Verwaltung**, **Ihren Namen**, Ihre **E-Mail-Adresse (Ihr Anmeldename)** und zweimal ein **Passwort (mindestens 10 Zeichen)** ein.
4. Behalten Sie den vorgeschlagenen **Ordner für die Daten** (in Ihren Dokumenten) oder wählen Sie einen anderen auf diesem Computer. Netzlaufwerke und freigegebene Ordner gehen nicht; die App lehnt sie ab.
5. Klicken Sie auf **Einrichten**. Der erste Start dauert etwa eine halbe Minute: Die App bereitet ihre Programme vor, legt die Datenbank an und startet die Anwendung.
6. Melden Sie sich mit Ihrer E-Mail-Adresse und Ihrem Passwort an. Die Tour zeigt Ihnen alles Wichtige.

Die Installation steht jetzt unter ihrem Namen in der Liste der Startseite, gekennzeichnet mit **Auf diesem Computer**. Installationen auf Servern können in derselben Liste stehen.

## Starten und Beenden {#start-and-quit}

![Die App startet: In der Straße zieht gerade jemand ein](desktop-local-starting.png)

- Bei jedem Start der App starten Datenbank und Anwendung im Hintergrund, meist in etwa zehn Sekunden; danach erscheint die Anmeldeseite.
- Solange sehen Sie eine Straße, in der je nach Tageszeit etwas anderes geschieht: Morgens geht die Sonne auf, tagsüber zieht jemand ein, abends und nachts gehen die Lichter an. Welcher Schritt gerade läuft, steht über den Häusern. Haben Sie in Ihrem Betriebssystem **weniger Bewegung** eingestellt, bleibt das Bild ruhig.
- Die Anmeldeseite ist tagsüber hell und nach Sonnenuntergang dunkel. Die App berechnet das aus dem Datum und fragt Ihren Standort nicht ab. <!-- requirement 212, decision 600 -->
- **Auf diesem Computer angemeldet bleiben** auf der Anmeldeseite hält Sie 30 Tage angemeldet. Lassen Sie es an einem Computer, den andere nutzen, aus.
- **Beenden** Sie die App wie gewohnt (auf dem Mac mit Cmd+Q). Die App fährt die Datenbank sauber herunter und sichert, wenn eine Sicherung eingerichtet ist – höchstens einmal am Tag.
- Ist die App abgestürzt, repariert sich die Datenbank beim nächsten Start selbst.

Was die Anwendung sonst nachts erledigt, etwa Mieten berechnen und an Fristen erinnern, holt sie nach dem Start nach. Siehe [Nächtliche Läufe und technische Probleme](installation-and-operation.md#operating-problems). <!-- requirement 208 -->

## Benutzer und Passwörter {#users}

- Administratoren legen Benutzer unter **Einstellungen** › **Benutzer und Zugänge** mit **Neuer Benutzer** an: E-Mail-Adresse, Name, Rollen und ein erstes Passwort. Nennen Sie dem Benutzer das Passwort; er meldet sich an diesem Computer mit seiner E-Mail-Adresse an.
- **Neues Passwort setzen** (das Passwortsymbol in der Zeile eines Benutzers) gibt einem Benutzer ein neues Passwort, etwa wenn er seines vergessen hat. Es gibt auch einen Benutzer wieder frei, der fünfmal ein falsches Passwort eingegeben hat; sonst ist die Anmeldung für fünf Minuten gesperrt.
- Jeder Benutzer ändert sein eigenes Passwort unter **Ihr Menü** › **Passwort ändern**.

## Sicherung {#backup}

Ohne Sicherung sind Ihre Daten verloren, wenn der Computer ausfällt oder gestohlen wird. Die App warnt deshalb bei jedem Start, wenn etwas nicht stimmt (siehe [Warnungen zur Sicherung](desktop-local.md#backup-warnings)).

![Die Einstellungen der Sicherung](desktop-local-backup.png)

1. Wählen Sie im Menü **OpenTenancy** › **Sicherung …**.
2. Wählen Sie den **Ordner für die Sicherungen** – am besten auf einem USB-Laufwerk oder einem anderen Gerät, nicht auf derselben Festplatte.
3. Geben Sie zweimal ein **Sicherungspasswort (mindestens 10 Zeichen)** ein und klicken Sie auf **Sicherung einrichten**. Bewahren Sie das Passwort getrennt vom Computer auf: Ohne es lässt sich keine Sicherung zurückspielen, auch nicht durch uns.
4. **Jetzt sichern** sichert sofort; die App startet dafür neu.

Ab dann sichert die App beim Beenden, höchstens einmal am Tag. Jede Sicherung ist eine verschlüsselte Datei mit der Datenbank und allen Dokumenten; die letzten 30 bleiben erhalten.

## Warnungen zur Sicherung {#backup-warnings}

Beim Start meldet die App,

- dass keine Sicherung eingerichtet ist oder seit der Einrichtung noch keine stattgefunden hat,
- dass die letzte Sicherung **fehlgeschlagen** ist – mit Datum, Grund und dem Zeitpunkt der letzten gelungenen Sicherung,
- dass der Sicherungsordner nicht erreichbar ist, zum Beispiel weil das USB-Laufwerk fehlt,
- dass die letzte Sicherung älter als 7 Tage ist.

Beheben Sie die Ursache, und klicken Sie auf **Jetzt sichern**; mit **Später** warnt die App beim nächsten Start wieder. Nach einem Fehler versucht sie es auch beim nächsten Beenden erneut. Als fehlgeschlagen gilt auch eine Sicherung, während der der Computer ausgeschaltet wurde: Warten Sie nach dem Beenden einen Moment, bevor Sie ihn herunterfahren oder das Laufwerk abziehen.

Scheitern **Jetzt sichern** oder **Zurückspielen**, sagt die App es, sobald sie wieder gestartet ist. Nach einem gescheiterten Zurückspielen arbeiten Sie mit den heutigen Daten weiter.

<!-- requirement 207, decision 587 -->

## Eine Sicherung zurückspielen {#restore}

1. Wählen Sie im Menü **OpenTenancy** › **Sicherung …**. Die Liste zeigt die Sicherungen im Sicherungsordner.
2. Geben Sie neben der Sicherung das Sicherungspasswort ein und klicken Sie auf **Zurückspielen**.
3. Bestätigen Sie. Die App startet mit den Daten von damals neu.

Alles, was nach der Sicherung eingegeben wurde, geht verloren. Die heutigen Daten bleiben bis zum nächsten Zurückspielen im Ordner `before-restore` des Datenordners. Eine Sicherung lässt sich auch auf einem anderen Computer zurückspielen: Richten Sie die App dort mit einem beliebigen Datenordner ein, richten Sie die Sicherung mit dem Ordner der Sicherungen ein und spielen Sie zurück.

## Wenn die App nicht startet {#start-failed}

Startet die Anwendung nicht, sagt die App das und nennt ihre Protokolldatei, zum Beispiel `logs/postgres.log` oder `logs/backend.log` im Datenordner. **Protokolldatei zeigen** öffnet den Ordner mit der Datei; schicken Sie sie an die Person, die Ihnen hilft – sie enthält keine Passwörter.

Ist die **Datenbank** nicht gestartet, zum Beispiel weil Dateien im Datenordner beschädigt sind, bietet die Meldung zusätzlich eine Sicherung an:

1. Klicken Sie auf **Sicherung zurückspielen …**. Das Fenster der Sicherung öffnet sich.
2. Wurde die Sicherung auf diesem Computer nicht eingerichtet (zum Beispiel nach dem Umzug auf einen neuen), geben Sie den **Ordner für die Sicherungen** und zweimal das Sicherungspasswort ein und klicken Sie auf **Sicherung einrichten**; die Liste der Sicherungen erscheint.
3. Geben Sie neben einer Sicherung das Sicherungspasswort ein, klicken Sie auf **Zurückspielen** und bestätigen Sie.
4. Die App startet mit den Daten von damals. Startet die Datenbank immer noch nicht, erscheint dieselbe Meldung wieder.

Die beschädigten Ordner `database` und `documents` bleiben bis zum nächsten Zurückspielen im Ordner `before-restore` des Datenordners. Alles, was nach der Sicherung eingegeben wurde, geht verloren. **Schließen** führt zur Startseite zurück. Nach einem fehlgeschlagenen Update oder bei einer Datenbank einer anderen Version wird kein Zurückspielen angeboten: Dort hilft eine Sicherung nicht (siehe [Gut zu wissen](desktop-local.md#good-to-know)).

<!-- requirement 100, requirement 223, decision 644 -->

## Automatischer Export {#export}

Die App kann alle Daten regelmäßig als ZIP-Datei in einen Ordner schreiben, zum Beispiel in den Ordner Ihres Cloud-Speichers. Wählen Sie den Ordner im Menü **OpenTenancy** › **Ordner für den Export …**; alles Weitere beschreibt [Automatischer Export in einen Ordner](organization-settings.md#automatic-export). Der Export ersetzt die Sicherung nicht.

<!-- requirement 206, decision 585 -->

## E-Mail-Versand {#email}

Ohne E-Mail-Konto kann die App keine E-Mails verschicken; Sie drucken Briefe und Abrechnungen als PDF. E-Mails, die Sie trotzdem senden, stehen nach etwa einem Tag im Postausgang auf **Fehlgeschlagen**; mit einem Konto verschicken Sie sie dort mit **Erneut senden**. Um E-Mails über Ihr eigenes Konto zu senden:

1. Wählen Sie im Menü **OpenTenancy** › **E-Mail-Versand …**.
2. Geben Sie **SMTP-Server**, **Port**, **Verschlüsselung**, **Benutzername**, **Passwort** und **Absenderadresse** so ein, wie Ihr E-Mail-Anbieter sie nennt.
3. Klicken Sie auf **Speichern und neu starten**.

Das Passwort wird vom Betriebssystem verschlüsselt gespeichert. **Konto entfernen** beendet den Versand.

## Updates {#updates}

In der Testphase erhalten Sie neue Versionen von der Person, die Ihnen die App gegeben hat; installieren Sie sie über die alte. Beim ersten Start einer neuen Version kopiert die App die Datenbank, bevor sie sie umstellt. Scheitert die Umstellung, legt die App die Kopie zurück und bittet Sie, wieder die vorige Version zu installieren.

## Gut zu wissen {#good-to-know}

- **Festplattenverschlüsselung:** Den Datenordner verschlüsselt die App nicht. Schalten Sie die Verschlüsselung des Betriebssystems ein – BitLocker unter Windows, FileVault auf dem Mac, LUKS unter Linux –, damit ein gestohlener Computer keine Daten preisgibt.
- **Nur dieser Computer:** Datenbank und Anwendung sind nur auf diesem Computer erreichbar; niemand im Netz kommt an sie heran.
- **Immer nur ein Computer:** Der Datenordner darf nicht von zwei Computern geöffnet werden, auch nicht über einen geteilten Ordner. Für mehrere Computer nutzen Sie eine Server-Installation.
- **Nicht verfügbar:** das Portal für Mieter und Eigentümer, Einladungen per E-Mail, der Sicherungsstatus einer Server-Installation und die Texterkennung für Scans und Fotos – PDFs mit Text sind über ihren Inhalt durchsuchbar, Scans nur über ihren Namen.
- **Der Umzug auf einen Server** ist noch nicht möglich; er kommt als Export für eine Server-Installation.
- Die Protokolle liegen im Ordner `logs` des Datenordners; sie enthalten keine Passwörter.
- **Datenbankversion:** Die App bringt ihr eigenes PostgreSQL mit. Stammt ein Datenordner von einer App mit einer anderen Hauptversion davon, meldet die App das beim Start und ändert nichts; öffnen Sie ihn mit dieser Version der App. Auch Sicherungen lassen sich nur mit einer App derselben Datenbankversion zurückspielen.

<!-- decisions 291, 292, 293, 294, 295, 296, requirement 100, ADR-041; requirement 102 -->

## Rechtlicher Hintergrund {#legal}

Nach der DSGVO (Art. 32) müssen Sie personenbezogene Daten angemessen schützen und nach einem Zwischenfall wiederherstellen können. Festplattenverschlüsselung, ein Passwort pro Benutzer und regelmäßige verschlüsselte Sicherungen auf einem anderen Gerät helfen Ihnen dabei. Auch die Sicherungen sind eine Verarbeitung personenbezogener Daten und gehören in Ihr Verzeichnis der Verarbeitungstätigkeiten; gelöschte Daten verschwinden nach den letzten 30 Sicherungen daraus. Dies ist keine Rechtsberatung.

## Verwandte Kapitel {#related}

- [Installation und Betrieb](installation-and-operation.md)
- [Benutzer und Rollen](users-and-roles.md)
- [Erste Schritte](getting-started.md)
