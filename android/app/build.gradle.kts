import java.security.MessageDigest

plugins {
    id("com.android.application")
}

android {
    namespace = "org.vcfr.android"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "org.vcfr.android"
        minSdk = 29
        targetSdk = 35
        versionCode = 9
        versionName = "0.2.6"
        ndk {
            abiFilters += setOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
        }
    }

    buildTypes {
        create("prueba") {
            initWith(getByName("release"))
            applicationIdSuffix = ".prueba"
            matchingFallbacks.add("release")
        }
    }
}

val spanishModel by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}
val localModelZip = providers.gradleProperty("vcfrSpanishModelZip")
dependencies {
    implementation("com.alphacephei:vosk-android:0.3.75@aar")
    implementation("net.java.dev.jna:jna:5.18.1@aar")
    if (localModelZip.isPresent) {
        add(spanishModel.name, files(localModelZip.get()))
    } else {
        add(spanishModel.name, "org.vcfr.models:vosk-model-small-es:0.42@zip")
    }
}

val modelSha256 = "09b239888f633ef2f0b4e09736e3d9936acfd810bc65d53fad45261762c6511f"
val modelAssets = layout.buildDirectory.dir("generated/assets/vosk")
val prepareSpanishModel = tasks.register("prepareSpanishModel") {
    inputs.files(spanishModel)
    inputs.property("sha256", modelSha256)
    outputs.dir(modelAssets)
    doLast {
        val archive = spanishModel.singleFile
        val digest = MessageDigest.getInstance("SHA-256")
        archive.inputStream().buffered().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        check(hash == modelSha256) { "El SHA-256 del modelo español Vosk no coincide: $hash" }

        val destination = modelAssets.get().dir("model-es").asFile
        project.sync {
            from(project.zipTree(archive)) {
                eachFile { path = path.substringAfter('/') }
                includeEmptyDirs = false
            }
            into(destination)
        }
        // StorageService uses this identifier to refresh its private copy on upgrade.
        destination.resolve("uuid").writeText("$modelSha256\n")
    }
}

android.sourceSets.getByName("main").assets.srcDir(modelAssets)
tasks.named("preBuild") { dependsOn(prepareSpanishModel) }
