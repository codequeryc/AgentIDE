org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
org.gradle.caching=true
android.useAndroidX=true
android.nonTransitiveRClass=true
kotlin.code.style=official
# AGP 9.0.1 officially recommends up to 36; allow 37 (needed by ACSIDE's acslogger.aar)
android.suppressUnsupportedCompileSdk=37
# Run Kotlin compiler inside Gradle (the separate Kotlin daemon crashes on-device)
kotlin.compiler.execution.strategy=in-process
