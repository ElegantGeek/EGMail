import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun secret(key: String): String? = localProps.getProperty(key) ?: System.getenv(key)

android {
    namespace = "com.elegantgeek.egmail"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.elegantgeek.egmail"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        ndk {
            // EGM AAR 仅内置 arm64-v8a；EGLC JNI 同为 arm64-v8a
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        register("egmail") {
            storeFile = file(secret("KEYSTORE_PATH")!!)
            storePassword = secret("KEYSTORE_PASS")
            keyAlias = secret("KEY_ALIAS")
            keyPassword = secret("KEY_PASSWORD")
            enableV3Signing = true
            enableV4Signing = false
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("egmail")
        }
        release {
            optimization.enable = true
            vcsInfo.include = false
            signingConfig = signingConfigs.getByName("egmail")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/LICENSE.md"
            excludes += "/META-INF/LICENSE.txt"
            excludes += "/META-INF/NOTICE.md"
            excludes += "/META-INF/NOTICE.txt"
        }
    }
}

dependencies {
    // EGUI 0.25.1（单坐标，Miuix 0.9.5 由本地 Maven 仓库传递解析）
    implementation("com.elegantgeek.egui:egui:0.25.1")
    implementation("top.yukonga.miuix.kmp:miuix-icons-symbol:0.9.5")
    // EGM 0.12.0 MCP 服务端 SDK
    implementation("com.elegantgeek.egm:egm:0.12.0")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.core:core-ktx:1.19.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // 邮件协议：Android 版 JavaMail（IMAP/SMTP/MIME）
    implementation("com.sun.mail:android-mail:1.6.7")
    implementation("com.sun.mail:android-activation:1.6.7")
    // 定时同步
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    testImplementation("junit:junit:4.13.2")
}
