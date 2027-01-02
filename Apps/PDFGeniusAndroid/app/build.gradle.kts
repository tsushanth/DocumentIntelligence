plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.compose.compiler)
}

android {
    // NOTE on applicationId: the live iOS PDFGenius family actually ships under
    // com.documentintelligence.pdfgenius (confirmed by reading PDFGeniusApp.swift's
    // runtimeBundleId switch, which branches on "com.documentintelligence.pdfgenius",
    // "com.documentintelligence.docuscan", "com.documentintelligence.invoiceflow").
    // com.kreativekoala.* is this portfolio's *Android* convention instead (Pixora
    // uses com.kreativekoala.pixora; PaywallKit-Android/RatingKit-Android are
    // namespaced com.kreativekoala.*). A repo-wide grep for the literal string
    // "com.kreativekoala.pdfgenius" across InvoiceFlow, Pixora, SecureVox,
    // PaywallKit-Android, PaywallKit-API found ZERO matches, so it does not collide
    // with anything already registered — but it IS a deliberate naming break from
    // the iOS bundle-id family, not a continuation of it. Flagging this for the
    // business decision rather than silently assuming continuity.
    namespace = "com.kreativekoala.pdfgenius"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.kreativekoala.pdfgenius"
        minSdk = 26
        targetSdk = 36
        versionCode = 18
        versionName = "1.0.16"
        // Review-card counters (feedback/RatingCounters.kt): the per-app key for the lifecycle server. Blank = nothing is sent.
        // Release: ORG_GRADLE_PROJECT_exitFeedbackKey="$(security find-generic-password -s LIFECYCLE_KEY_PDFGENIUS -a app-lifecycle -w)"
        buildConfigField("String", "EXIT_FEEDBACK_KEY", "\"${(project.findProperty("exitFeedbackKey") as String?) ?: ""}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            // Credentials live outside the repo, in ~/.gradle/gradle.properties:
            // ANDROID_UPLOAD_STORE_FILE, ANDROID_UPLOAD_STORE_PASSWORD, ANDROID_UPLOAD_KEY_ALIAS, ANDROID_UPLOAD_KEY_PASSWORD
            val uploadStore = providers.gradleProperty("ANDROID_UPLOAD_STORE_FILE").orNull
            if (uploadStore != null) {
                storeFile = file(uploadStore)
                storePassword = providers.gradleProperty("ANDROID_UPLOAD_STORE_PASSWORD").get()
                keyAlias = providers.gradleProperty("ANDROID_UPLOAD_KEY_ALIAS").get()
                keyPassword = providers.gradleProperty("ANDROID_UPLOAD_KEY_PASSWORD").get()
            } else if (gradle.startParameter.taskNames.any { it.contains("Release", ignoreCase = true) }) {
                throw GradleException("Release signing needs ANDROID_UPLOAD_* in ~/.gradle/gradle.properties (see build.gradle.kts).")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false // portfolio guardrail: Android minify NEVER
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        jvmToolchain(17)
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    // Core
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    // Compose
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    // Room (local persistence for imported/created PDFs — mirrors iOS PDFDocumentItem)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // DataStore (app-open counters, onboarding flags — mirrors iOS UserDefaults usage
    // in PDFContentView's checkAppOpenPaywall())
    implementation(libs.androidx.datastore.preferences)

    // ML Kit on-device text recognition (OCR tool) — free, no API key, no network call
    // required at runtime once the model is downloaded. Mirrors iOS OCRView's Vision
    // fallback (VNRecognizeTextRequest) for scanned/no-text-layer pages.
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Lets us `.await()` ML Kit's Play-Services Task inside a suspend function.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")

    // PDFBox for Android: Merge / Split / Compress copy pages with their text instead of rendering them to pictures
    // (tools/TextPdf.kt). BouncyCastle is only needed for certificate-encrypted PDFs and signing, which we do not
    // support; leaving it out saves ~8 MB. Such files fail to open in PDFBox and take the picture fallback.
    implementation("com.tom-roush:pdfbox-android:2.0.27.0") {
        exclude(group = "org.bouncycastle")
    }

    // Google Play Billing, used directly for the Pro subscriptions (see billing/BillingManager.kt)
    implementation("com.android.billingclient:billing-ktx:8.0.0")

    // Shared portfolio rating prompt (Play In-App Review)
    implementation(project(":ratingkit"))
    implementation(project(":whatsnew"))
    implementation(project(":update"))
    implementation(project(":enjoy"))
    implementation(project(":notices")) // fix notices: "we're fixing a problem you ran into" card (off until the Worker serves notices)
    implementation(project(":usersignal"))
    implementation("com.google.android.play:review-ktx:2.0.2")

    // Testing
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)

    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}

// A release bundle without the lifecycle key would ship the review-card counters switched off: refuse to build it.
val exitFeedbackKeyForRelease = (project.findProperty("exitFeedbackKey") as String?).orEmpty()
tasks.matching { it.name == "bundleRelease" }.configureEach {
    doFirst {
        if (exitFeedbackKeyForRelease.isBlank()) throw GradleException("exitFeedbackKey is not set (Keychain LIFECYCLE_KEY_PDFGENIUS, account app-lifecycle)")
    }
}
