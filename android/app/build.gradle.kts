plugins {
    id("com.android.application")
}

android {
    namespace = "org.vcfr.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "org.vcfr.android"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }
}
