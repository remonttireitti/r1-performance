# R1 Mittari - ProGuard-säännöt
#
# Release-buildissa koodi minimoidaan ja nimet uudelleenkirjoitetaan.
# Seuraavat säännöt varmistavat, että serialisointi ja reflektio toimivat.

# kotlinx.serialization: @Serializable-luokkien generoidut serialisoijat.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class fi.remonttireitti.r1.** {
    *** Companion;
}
-keepclasseswithmembers class fi.remonttireitti.r1.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class fi.remonttireitti.r1.**$$serializer { *; }
-keepclassmembers class fi.remonttireitti.r1.** {
    *** Companion;
}
-keepclasseswithmembers class fi.remonttireitti.r1.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# OkHttp ja Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Compose ja Android
-dontwarn androidx.**
