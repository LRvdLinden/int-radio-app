# Tunr voor Wear OS (`android/wear`)

Gelijkwaardig aan de Apple Watch-app (`apple/Watch/`): **Nu speelt** (logo/albumhoes, zender, "Titel - Artiest",
vorige/afspelen/volgende, favoriet, volume met de draaiknop), **Bibliotheek** (favorieten, recent), **Ontdekken**
(zoeken, populair in je land) en **Instellingen** (Afspelen op telefoon/horloge, anonieme statistieken, Meer apps-kaart).
Pagina's naast elkaar (vegen); Compose for Wear OS.

## Identiteit en versie

- `applicationId` = `nl.lrvdlinden.tunr`, gelijk aan de telefoon-app: zelfde Play-vermelding, en de Wearable Data
  Layer werkt alleen tussen apps met dezelfde id én dezelfde ondertekensleutel (CI tekent beide met dezelfde sleutel).
- `namespace` = `nl.lrvdlinden.tunr.wear` (code en R-klasse).
- **versionCode = `TUNR_BUILD * 10 + 1`** (build 52 → 521): een eigen reeks, altijd hoger dan die van de telefoon-app
  (die gebruikt `TUNR_BUILD`), zodat Google Play de APK's/bundels van beide vormfactoren uit elkaar houdt.
  `versionName` = `TUNR_VERSION`. Geen eigen buildnummer: volgt `android/gradle.properties`.
- minSdk 30 (Wear OS 3), `com.google.android.wearable.standalone` = true.

## Afspelen

- **Op de telefoon** (standaard, als die bereikbaar is): het horloge is de afstandsbediening.
- **Op het horloge**: Media3 ExoPlayer + `MediaSessionService` (`WearPlaybackService`), alleen via Bluetooth-audio.
  Zonder koptelefoon/speaker vraagt de app er een te koppelen (Bluetooth-instellingen van Wear OS); Media3 houdt het
  afspelen tegen (`setSuppressPlaybackOnUnsuitableOutput`) en start vanzelf zodra er een verbonden is.

## Koppeling met de telefoon (Wearable Data Layer)

Telefoonkant: `android/app/src/main/java/nl/lrvdlinden/tunr/wear/` (`WearSync`, `TunrWearListenerService`).

| Richting | Pad | Inhoud |
|---|---|---|
| telefoon → horloge (DataItem) | `/tunr/library` | `favorites`, `recents` (JSON-lijsten zenders, Radio Browser-sleutels), `country`, `favoritesStamp` |
| telefoon → horloge (DataItem) | `/tunr/state` | `station` (JSON of ""), `title` (ruwe "Artiest - Titel"), `playing`, `art`, `stamp` |
| horloge → telefoon (Message) | `/tunr/cmd` | `{"cmd": play\|toggle\|stop\|next\|prev\|favorite\|state\|volup\|voldown, "station": {…}, "queue": […]}` |

Capabilities: telefoon `tunr_phone`, horloge `tunr_wear` (`res/values/wear.xml`).

## Overig

- Zenders: Radio Browser met eigen User-Agent `Tunr/<versie> (nl.lrvdlinden.tunr; WearOS)`.
- Logo's: icoontabellen van tunr.online volgens SPEC §1 (`StationIcons.kt`).
- Anonieme ping: platform `wearos`, device `Wear OS`, model `Build.MODEL` (`WearStats.kt`).
- Icoon: `python3 tools/make_icons.py wear`.
- Bouwen: workflow *Android* → `Tunr-<versie>-build<N>-WearOS.apk` (Beheer-platform `wear`) en
  `Tunr-<versie>-build<N>-WearOS.aab` (Beheer-platform `wearplay`). Nooit op GitHub en niet op tunr.online.
  Lokaal: `./gradlew :wear:assembleRelease :wear:bundleRelease` (in `android/`).
