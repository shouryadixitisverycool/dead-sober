import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.deadsober.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.deadsober.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }

    // Release signing reads a properties file that lives outside the repo.
    // Point DEADSOBER_KEYSTORE_PROPERTIES at it (keys: storeFile, storePassword,
    // keyAlias, keyPassword). A relative storeFile resolves against the
    // properties file's directory. Unset means assembleRelease produces an
    // unsigned APK; set but broken fails the build.
    val keystorePropsPath = providers.environmentVariable("DEADSOBER_KEYSTORE_PROPERTIES")
        .orNull
        ?.takeIf { it.isNotBlank() }

    signingConfigs {
        if (keystorePropsPath != null) {
            val propsFile = rootProject.file(keystorePropsPath)
            require(propsFile.isFile) {
                "DEADSOBER_KEYSTORE_PROPERTIES points at a missing file: $propsFile"
            }
            val props = Properties().apply {
                load(providers.fileContents(rootProject.layout.projectDirectory.file(propsFile.absolutePath)).asText.get().reader())
            }
            fun prop(key: String): String = props.getProperty(key)?.takeIf { it.isNotBlank() }
                ?: error("$propsFile is missing $key")
            val keystore = propsFile.absoluteFile.parentFile.resolve(prop("storeFile"))
            require(keystore.isFile) { "Keystore not found: $keystore" }
            create("release") {
                storeFile = keystore
                storePassword = prop("storePassword")
                keyAlias = prop("keyAlias")
                keyPassword = prop("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlinOptions {
        jvmTarget = "21"
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:sensors"))
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:compass"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)

    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
