plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "il.charuzim.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "il.charuzim.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "0.2.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    androidResources.noCompress += "packed"

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")

    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    debugImplementation("androidx.compose.ui:ui-tooling")
}

tasks.register<JavaExec>("generateLexiconKeys") {
    dependsOn("compileDebugKotlin")
    classpath(
        layout.buildDirectory.dir("tmp/kotlin-classes/debug"),
        configurations.detachedConfiguration(dependencies.create("org.jetbrains.kotlin:kotlin-stdlib:1.9.24"))
    )
    mainClass.set(rootProject.file("tools/LexiconKeys.java").absolutePath)
    providers.gradleProperty("lexiconInput").orNull?.let { args(it) }
    providers.gradleProperty("lexiconOutput").orNull?.let { args(it) }
}
