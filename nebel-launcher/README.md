# Nebel Launcher

Schlichter Android-Startbildschirm (ab Android 8): große Uhr, Datum, bis zu 7 Apps mit
einfarbigen Symbolen, dahinter ein Nebelwald. Eigenständig, hat mit der Kalorien-App nichts zu tun.

- Nach oben wischen: alle Apps mit Suche und Buchstabenleiste
- App lange drücken: hinzufügen, entfernen, verschieben, App-Info, deinstallieren
- Freie Fläche lange drücken: Standard-Launcher, Hintergrund, Sperrbildschirm, helle Schrift
- Uhr / Datum antippen: Wecker / Kalender

Bauen: `./build.sh` (benötigte Pakete stehen oben im Skript), Ergebnis `build/nebel-launcher.apk`.
Hintergrund neu erzeugen: `python3 tools/wallpaper.py res/drawable-nodpi/nebelwald.jpg`.

Schriften: Big Shoulders und Manrope, beide SIL Open Font License (siehe `licenses/`).
