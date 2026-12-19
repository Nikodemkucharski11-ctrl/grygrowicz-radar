Grygrowicz Radar - Fabric 1.21.4 (Java 21)

Budowanie:  ./gradlew build   (potrzebny wrapper: "gradle wrapper" w tym folderze)
Gotowy jar: build/libs/grygrowicz-radar-1.0.0.jar -> do folderu mods (+ Fabric API).

Dzialanie:
- HUD (lewy gorny rog): napis "grygrowicz radar" + lista graczy z dobrym sprzetem.
- Shift (klawisz do zmiany w Sterowaniu) wysyla /tpa do najblizszego z listy.
- Progi/zasieg/cooldown: stale na gorze RadarClient.java.
