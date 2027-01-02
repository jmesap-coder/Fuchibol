plugins {
    kotlin("jvm") version "2.2.21"
    application
}

// No hay copia del modelo: se compila el mismo código de la app de Android, solo las partes que no dependen del teléfono.
val android = file("../../android/app/src/main")
kotlin {
    jvmToolchain(21)
    sourceSets["main"].kotlin {
        srcDir(android.resolve("java"))
        include("Volcar.kt", "com/fuchibol/app/motor/**", "com/fuchibol/app/datos/**", "com/fuchibol/app/juego/**", "com/fuchibol/app/vivo/Vivo.kt")
    }
}
dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
}
application { mainClass.set("VolcarKt"); applicationDefaultJvmArgs = listOf("-Xmx3g", "-Duser.timezone=America/Bogota") }
tasks.named<JavaExec>("run") { workingDir = rootDir }
