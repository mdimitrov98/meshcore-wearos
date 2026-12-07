# Keep kotlinx.serialization serializers & models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.meshcore.relay.model.**$$serializer { *; }
-keepclassmembers class com.meshcore.relay.model.** { *** Companion; }
-keepclasseswithmembers class com.meshcore.relay.model.** { kotlinx.serialization.KSerializer serializer(...); }

# Keep Wear OS services, complications, tiles, and receivers
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends com.google.android.gms.wearable.WearableListenerService
-keep public class * extends androidx.wear.watchface.complications.datasource.ComplicationDataSourceService
-keep public class * extends androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
-keep public class * extends androidx.wear.tiles.TileService
