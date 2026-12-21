# Serialization and Media3 use their embedded consumer rules. Keep app model
# metadata stable across upgrades that reload existing on-device JSON.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
-keep,allowoptimization class com.kusic.app.model.** { *; }
