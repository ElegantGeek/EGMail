# EGM 业务工具：@EgmTool 注解与参数名在反射扫描时使用，保持工具类与注解。
-keep class com.elegantgeek.egmail.mcp.** { *; }
-keepattributes RuntimeVisibleAnnotations,MethodParameters,Signature
-keep class com.elegantgeek.egm.** { *; }

# WorkManager 的 Room 生成库 WorkDatabase_Impl 通过反射实例化，需保留无参构造。
-keep class * extends androidx.room.RoomDatabase { <init>(); *; }
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
-keep class androidx.work.** { *; }
-keep class * extends androidx.startup.Initializer { *; }
