import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Khoá ký riêng của Zeeboard, đọc từ keystore.properties (không đưa lên mạng)
val keyProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "vn.zeeboard"
    compileSdk = 35

    defaultConfig {
        applicationId = "vn.zeeboard"
        minSdk = 26
        // 34: để Android 15 không ép app vẽ tràn viền
        targetSdk = 34
        versionCode = 48
        versionName = "1.4.24"
    }

    signingConfigs {
        if (keyProps.getProperty("storeFile") != null) {
            create("personal") {
                storeFile = file(keyProps.getProperty("storeFile"))
                storePassword = keyProps.getProperty("storePassword")
                keyAlias = keyProps.getProperty("keyAlias")
                keyPassword = keyProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("personal")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    testOptions {
        unitTests { isIncludeAndroidResources = true }
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    // tách chủ thể khỏi nền ngay trên máy (mô hình của Google Play services)
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")
    testImplementation("junit:junit:4.13.2")
    // chạy thử màn hình trên máy tính (không cần điện thoại) để bắt lỗi mở app
    testImplementation("org.robolectric:robolectric:4.14.1")
}

// Bảo đảm bản phát hành không bao giờ có quyền Internet
tasks.register("checkNoInternetPermission") {
    doLast {
        // kiểm tra manifest cuối cùng (đã gộp từ các thư viện)
        val merged = fileTree(layout.buildDirectory.dir("intermediates/merged_manifests")) { include("**/AndroidManifest.xml") }.files
        if (merged.isEmpty()) throw GradleException("Không tìm thấy manifest đã gộp để kiểm tra")
        for (m in merged) {
            val bad = Regex("<uses-permission[^>]*android.permission.(INTERNET|ACCESS_NETWORK_STATE)").containsMatchIn(m.readText())
            if (bad) throw GradleException("Bản phát hành không được có quyền mạng: ${m.path}")
        }
    }
}
tasks.matching { it.name == "processReleaseManifest" || it.name == "processDebugManifest" }.configureEach { finalizedBy("checkNoInternetPermission") }
tasks.matching { it.name == "assembleRelease" || it.name == "assembleDebug" }.configureEach { dependsOn("checkNoInternetPermission") }

// JDK 17.0.21.1 trên máy build: trình tối ưu C2 thỉnh thoảng cho kết quả sai một lần ở VietEngine.tonePos
// (test telexToneStyle: "hoà" thành "hòa"). Chỉ dùng C1 khi chạy test. App trên điện thoại không dùng JVM này.
// Nhiều phiên bản Android trong cùng một lần test (Robolectric) cần thêm chỗ cho mã đã dịch và bộ nhớ.
tasks.withType<Test>().configureEach {
    jvmArgs("-XX:TieredStopAtLevel=1", "-XX:ReservedCodeCacheSize=512m")
    maxHeapSize = "3g"
}
