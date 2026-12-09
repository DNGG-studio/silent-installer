import java.util.Properties

plugins {
    id("com.android.application")
}

// 署名は keystore.properties（このフォルダ直下、リポジトリに入れない）から読む。
// 管理者アプリは同じ鍵で署名し続けないと、QR コードの照合と更新ができなくなる。
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "jp.dngg.silentinstaller"
    compileSdk = 36

    defaultConfig {
        applicationId = "jp.dngg.silentinstaller"
        minSdk = 29
        targetSdk = 36
        versionCode = 3
        versionName = "1.2.0"
    }

    signingConfigs {
        create("main") {
            storeFile = rootProject.file(keystoreProps.getProperty("storeFile", "silent-installer.jks"))
            storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias")
            keyPassword = keystoreProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("main") }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("main")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
