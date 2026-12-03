# kotlinx.serialization: keep generated serializers for the project model.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class com.vynex.core.model.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.vynex.core.model.**$$serializer { *; }
