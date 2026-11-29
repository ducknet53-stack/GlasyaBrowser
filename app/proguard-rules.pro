# GLASYA BrowSer — ProGuard kuralları.
# Debug derlemede kullanılmaz; release derlemesi için build.gradle.kts
# bu dosyayı referans alır, o yüzden dosyanın var olması gerekir.
-keep class com.glasya.browser.** { *; }
-dontwarn android.webkit.**
