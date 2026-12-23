import java.util.Properties

plugins {
    id("com.android.application")
}

// Chave de assinatura: lida de keystore.properties (fora do Git). Sem o arquivo, o release sai sem assinatura.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasReleaseKey = keystoreProps.getProperty("storeFile")?.isNotBlank() == true

android {
    namespace = "com.focolauncher.app"
    compileSdk = 36

    defaultConfig {
        // Identificador interno mantido desde a fase 0 (trocar faria o Android tratar como outro app).
        applicationId = "com.focolauncher.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "0.9.1"
    }

    signingConfigs {
        if (hasReleaseKey) create("release") {
            storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
            storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias")
            keyPassword = keystoreProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        // A versão de desenvolvimento instala ao lado da assinada, sem tocar nos dados dela.
        debug { applicationIdSuffix = ".dev" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            if (hasReleaseKey) signingConfig = signingConfigs.getByName("release")
        }
        // Igual ao release (R8, recursos enxutos), mas assinado com a chave de debug:
        // serve para testar a versão otimizada por cima da instalação de desenvolvimento, sem perder dados.
        create("staging") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Só para testes no computador; não entra no APK.
    testImplementation("junit:junit:4.13.2")
}
