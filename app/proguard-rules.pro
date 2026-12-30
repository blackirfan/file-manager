# Apache POI references optional desktop/logging classes that do not exist on Android.
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.swing.**
-dontwarn javax.xml.**
-dontwarn org.apache.**
-dontwarn org.osgi.**
-dontwarn aQute.bnd.**
-dontwarn edu.umd.cs.findbugs.**

# POI creates record classes reflectively; log4j-api looks up its own classes by name.
-keep class org.apache.poi.hssf.record.** { *; }
-keep class org.apache.poi.hwpf.** { *; }
-keep class org.apache.poi.poifs.** { *; }
-keep class org.apache.logging.log4j.** { *; }
