plugins {
    id("com.android.application") version "9.5.2" apply false
}

// Saída da compilação fora do OneDrive (evita sincronizar milhares de arquivos temporários).
val buildRoot = File(System.getenv("LOCALAPPDATA") ?: rootDir.path, "FocoLauncherBuild")
allprojects {
    layout.buildDirectory.set(File(buildRoot, project.name))
}
