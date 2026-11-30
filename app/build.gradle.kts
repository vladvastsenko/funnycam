plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "fi.vladi.funnycam"
    compileSdk = 35
    defaultConfig {
        applicationId = "fi.vladi.funnycam"
        minSdk = 24
        targetSdk = 35
        versionCode = 5
        versionName = "0.5.0"
        ndk { abiFilters += "arm64-v8a" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    androidResources { noCompress += listOf("task", "glb") }
}
dependencies {
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.camera:camera-core:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("com.google.mediapipe:tasks-vision:0.10.21")
    implementation("com.google.android.filament:filament-android:1.56.0")
    implementation("com.google.android.filament:gltfio-android:1.56.0")
    implementation("com.google.android.filament:filament-utils-android:1.56.0")
    testImplementation("junit:junit:4.13.2")
}
val verifyPoseModel by tasks.registering {
    doLast {
        val model = file("src/main/assets/pose_landmarker_lite.task")
        check(model.isFile && model.length() > 1000000) {
            "Missing Pose Landmarker model. Run scripts/fetch-model.sh or use the manual GitHub workflow."
        }
    }
}
tasks.named("preBuild") { dependsOn(verifyPoseModel) }
