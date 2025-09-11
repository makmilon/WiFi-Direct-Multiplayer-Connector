# Add project specific ProGuard rules here.
# These rules will be applied to consumers of this library.

# Keep all public classes and methods from the connector
-keep public class com.wifidirect.connector.** { *; }

# Keep data classes for JSON serialization
-keep class com.wifidirect.connector.data.** { *; }

# Keep listener interfaces
-keep interface com.wifidirect.connector.listeners.** { *; }

# Keep GameMessage and MessagePacket for serialization
-keepclassmembers class com.wifidirect.connector.GameMessage {
    <fields>;
}

-keepclassmembers class com.wifidirect.connector.data.MessagePacket {
    <fields>;
}

# Gson serialization rules
-keepattributes Signature
-keepattributes *Annotation*
-keep class * extends com.google.gson.TypeAdapter
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer