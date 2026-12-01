plugins {
    id("com.android.application") version "9.5.3" apply false
    // AGP 9 trae Kotlin integrado; el plugin de Compose fija la versión de Kotlin que se usa
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
