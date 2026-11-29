# libxposed API is compileOnly, so its consumer rules are not applied automatically.
# The framework instantiates the module entry class by the name in META-INF/xposed/java_init.list,
# so keep it (name included, so hook logs stay readable).
-keep public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}

# Keep file/line info so stack traces in the Xposed framework log are usable.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
