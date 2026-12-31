// SPDX-License-Identifier: Apache-2.0
plugins { id("com.android.library") }

android {
    namespace = "org.dualkit.talk"
    compileSdk = 36
    defaultConfig { minSdk = 29 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

tasks.register<Zip>("sdk") {
    dependsOn("assembleRelease")
    val sdkName = "dualkit-talk-0.2.0"
    archiveFileName.set("$sdkName.zip")
    destinationDirectory.set(layout.buildDirectory.dir("sdk"))
    from(layout.buildDirectory.file("outputs/aar/talk-release.aar")) {
        rename { "$sdkName.aar" }
    }
    from(rootProject.file("LICENSE-Apache-2.0"))
    from(rootProject.file("docs")) { into("docs") }
    from(rootProject.file("examples")) { into("examples") }
    from("src/main") { into("talk/src/main") }
    from(rootProject.file("talk-sample/src/main")) { into("talk-sample/src/main") }
}
