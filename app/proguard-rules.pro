# Add project specific ProGuard / R8 rules here.
# See http://developer.android.com/guide/developing/tools/proguard.html

# Preserve useful stack trace attributes
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepattributes *Annotation*,RuntimeVisibleAnnotations,AnnotationDefault

# Preserve @Keep annotated classes and members
-keep class androidx.annotation.Keep
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Backup, JSON & Google Drive models (prevent field/constructor obfuscation in Release R8)
-keep class com.example.backup.** { *; }
-keepclassmembers class com.example.backup.** { *; }

# Data, Room entities, enums & PDF/Receipt/Audit models
-keep class com.example.data.**Entity { *; }
-keep class com.example.data.TransactionEntity { *; }
-keep class com.example.data.TransactionType { *; }
-keep class com.example.data.KasCategory { *; }
-keep class com.example.data.GoalPresetCategory { *; }
-keep class com.example.data.AuditAction { *; }
-keep class com.example.data.PdfSignatureData { *; }
-keep class com.example.data.MonthlyPeriodSaldo { *; }
-keep class com.example.data.KasDataExporter { *; }
-keep class com.example.data.KasReceiptExporter { *; }

# Reminder settings, Boot receiver, Diagnostics & Update checker models
-keep class com.example.reminder.ReminderSettings { *; }
-keep class com.example.reminder.UnpaidSummary { *; }
-keep class com.example.reminder.BootRescheduleReceiver { *; }
-keep class com.example.update.ReleaseUpdateInfo { *; }
-keep class com.example.diagnostics.** { *; }

# Jetpack Glance Widgets & ActionCallbacks
-keep class com.example.widget.** { *; }
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver { *; }
-keep class * extends androidx.glance.appwidget.action.ActionCallback { *; }

# Room Database & Entities
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keepclassmembers @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**

# WorkManager Workers (DriveBackupWorker, TrashPurgeWorker & KasReminderWorker)
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends androidx.work.Worker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# Gson serialization rules (prevent field renaming when Gson is used directly or transitively)
-keep class com.google.gson.** { *; }
-keep class * implements com.google.gson.TypeAdapter
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-dontwarn com.google.gson.**

# Kotlinx Serialization rules (prevent serializer & Companion stripping/renaming)
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keepclassmembers class **$$serializer {
    *** INSTANCE;
}
-keepclassmembers class * {
    @kotlinx.serialization.Serializable <fields>;
}
-keepclassmembers @kotlinx.serialization.Serializable class * {
    static ** Companion;
    *;
}
-dontwarn kotlinx.serialization.**

# OkHttp & Okio (used by OkHttpGoogleDriveApi)
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Google Play Services Auth & Credential Manager
-keep class com.google.android.gms.auth.** { *; }
-keep class com.google.android.gms.common.** { *; }
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.lang.model.element.Modifier
