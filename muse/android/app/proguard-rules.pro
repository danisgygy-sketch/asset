# Muse's own code is kept whole: projects are kotlinx-serialization classes (polymorphic by name), tool errors print
# class names, and core reads its bundled JSON through class resources. R8 still shrinks the libraries (Compose,
# Media3), which is most of the APK.
# shortcut: keeps all of app.muse; narrow to @Serializable classes and their serializers if the APK size matters.
-keep class app.muse.** { *; }
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod, RuntimeVisibleAnnotations, AnnotationDefault

# Crash reports stay readable: keep line numbers, hide the source file name.
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile
