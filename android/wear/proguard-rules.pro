# Tunr voor Wear OS. Bibliotheken (Media3, OkHttp, Compose, kotlinx.serialization, Play-services) leveren hun eigen regels.
# Zenders worden met kotlinx.serialization gelezen (gegenereerde serializers, geen reflectie); voor de zekerheid:
-keep class nl.lrvdlinden.tunr.wear.Station { *; }
-keep class nl.lrvdlinden.tunr.wear.Station$$serializer { *; }
-dontwarn org.slf4j.**
