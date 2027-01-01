# EGM 业务工具：@EgmTool 注解与参数名在反射扫描时使用，保持工具类与注解。
-keep class com.elegantgeek.egmail.mcp.** { *; }
-keepattributes RuntimeVisibleAnnotations,MethodParameters,Signature
-keep class com.elegantgeek.egm.** { *; }
