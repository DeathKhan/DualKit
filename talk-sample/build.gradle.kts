// SPDX-License-Identifier: Apache-2.0
plugins { id("com.android.application") }

android {
    namespace = "org.dualkit.sample"
    compileSdk = 36
    defaultConfig {
        minSdk = 30
        targetSdk = 36
        versionName = "0.1.0"
        versionCode = 1
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    val sdk = providers.gradleProperty("talkAar").orNull
    if (sdk == null) implementation(project(":talk")) else implementation(files(sdk))
}
