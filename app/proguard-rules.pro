# Project-specific R8 rules.

# Keep line numbers for readable crash stack traces.
-keepattributes SourceFile,LineNumberTable,Signature,*Annotation*

# Firestore maps documents onto these classes via reflection (toObject / set).
-keep class com.example.stationops.data.model.** { *; }

# WorkManager instantiates workers by class name.
-keep class com.example.stationops.data.worker.** { *; }

# LightCompressor (video compression) uses reflection-free code, but it ships no consumer
# rules, so keep it whole to be safe.
-keep class com.abedelazizshe.lightcompressorlibrary.** { *; }
-dontwarn com.abedelazizshe.lightcompressorlibrary.**
