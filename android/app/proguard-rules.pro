# kotlinx.serialization: keep generated serializers for navigation routes and stored state.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class com.daviddegner.mileager.** {
    *** Companion;
}
-keepclasseswithmembers class com.daviddegner.mileager.** {
    kotlinx.serialization.KSerializer serializer(...);
}
