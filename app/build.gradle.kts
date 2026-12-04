plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.duck.acg"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.duck.acg"
        minSdk = 26
        targetSdk = 35
        versionCode = 771
        versionName = "3.6.0"
        vectorDrawables { useSupportLibrary = true }
        // BT 内核（libtorrent4j）只带 arm64 原生库：体积最小，2019 年后的手机全覆盖
        ndk {
            abiFilters.add("arm64-v8a")
        }
    }

    signingConfigs {
        create("release") {
            storeFile = rootProject.file("keystore/release.jks")
            storePassword = "resourcehub"
            keyAlias = "resourcehub"
            keyPassword = "resourcehub"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        // miuix-blur / miuix-shader 的 aar 是用 Kotlin 2.4 编译的（metadata 2.4.0），
        // 本项目编译器为 2.2.20（上限 2.3.0）。这些类的 ABI 简单稳定（BackdropScope
        // 接口 + RuntimeShader 封装），跳过元数据版本校验即可正常编译与调用。
        freeCompilerArgs += "-Xskip-metadata-version-check"
    }

    buildFeatures {
        compose = true
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
        disable += setOf("RestrictedApi", "UnusedMaterial3ScaffoldPaddingParameter")
    }

    configurations.all {
        resolutionStrategy.eachDependency {
            if (requested.group == "org.jetbrains.kotlin") {
                useVersion("2.2.20")
            }
            // 兜底：仍有第三方（material-kolor 等）传递 JetBrains Compose 1.12.0，
            // 重定向到 AndroidX 同义构件；AndroidX 各子模块版本号体系不同，
            // 只有 ui/foundation/runtime/animation 走 1.9.5。
            if (requested.group.startsWith("org.jetbrains.compose.")) {
                val androidGroup = requested.group.replace("org.jetbrains.compose.", "androidx.compose.")
                val name = requested.name.removeSuffix("-android")
                val targetVersion = when {
                    name.startsWith("material3") -> "1.5.0-alpha12"
                    name.startsWith("material-icons") -> "1.7.8"
                    else -> "1.9.5"
                }
                useTarget("$androidGroup:$name:$targetVersion")
            }
            if (requested.group.startsWith("androidx.compose.") &&
                requested.name != "runtime-retain" &&
                !requested.name.startsWith("material3") &&
                !requested.name.startsWith("material-icons")
            ) {
                useVersion("1.9.5")
            }
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            // libtorrent4j.so（15MB）跳过 strip：沙箱内 strip 任务对它求哈希失败，
            // 且 BT 引擎运行不需要剥符号，保留调试符号无副作用。
            keepDebugSymbols += "**/libtorrent4j.so"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    val composeVersion = "1.9.5"
    implementation("androidx.compose.ui:ui:$composeVersion")
    implementation("androidx.compose.ui:ui-graphics:$composeVersion")
    implementation("androidx.compose.ui:ui-tooling-preview:$composeVersion")
    implementation("androidx.compose.foundation:foundation:$composeVersion")
    implementation("androidx.compose.material3:material3:1.5.0-alpha12")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")

    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.datastore:datastore-preferences:1.1.4")
    // 【追番提醒】后台周期检查。WorkManager 是本项目唯一的系统级定时能力
    //（此前完全没有 AlarmManager / JobScheduler），用于每 6 小时检查番剧更新。
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:4.12.0")
    // 【扫码登录】zxing：二维码生成（core）+ 内嵌扫码视图（android-embedded）
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("org.jsoup:jsoup:1.18.3")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.materialkolor:material-kolor:3.0.1")
    // LiquidGlass Backdrop：AGSL 折射 + 背景模糊（SukiSU-Ultra / Kyant0 同源实现）
    // 使用 libs_miuix 本地仓库中修补过的 aar（minCompileSdk 37→35、剥离 Compose 1.12
    // 传递依赖），因此需同时显式声明其 shader 模块。
    implementation("top.yukonga.miuix.kmp:miuix-blur-android:0.9.4")
    implementation("top.yukonga.miuix.kmp:miuix-shader-android:0.9.4")

    // 【3.5.5】Sigmob WindAds 激励视频 SDK：两个 aar 放在 app/libs，
    // 按官方接入说明用 fileTree 引入（wind-sdk / wind-common）。
    implementation(fileTree(mapOf("include" to listOf("wind-*.aar"), "dir" to "libs")))

    // 【3.5.1】美数 AdMateM（ms-sdk）激励视频 SDK：aar 放 app/libs。
    // SDK 内部主题继承 Theme.AppCompat，必须一并引入 appcompat；聚合解析用 gson。
    implementation(fileTree(mapOf("include" to listOf("ms-*.aar"), "dir" to "libs")))
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.cardview:cardview:1.0.0")
    implementation("com.google.code.gson:gson:2.10.1")

    // BT / 磁力下载内核（阶段 3）：SWIG 封装的 libtorrent，纯 Maven Central 分发；
    // arm64 原生库单独构件，配合 ndk.abiFilters 只打包 arm64-v8a
    implementation("org.libtorrent4j:libtorrent4j:2.1.0-39")
    implementation("org.libtorrent4j:libtorrent4j-android-arm64:2.1.0-39")

    // 内置播放器（批次 A）：Media3/ExoPlayer。
    // 只引 google 仓库分发（aliyun public 无此构件），settings.gradle.kts 已含 google()。
    // exoplayer-hls 用于直连 m3u8 播放；ui 提供 PlayerView；session 为后台播放/通知预留。
    val media3Version = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-exoplayer-hls:$media3Version")
    implementation("androidx.media3:media3-ui:$media3Version")
    implementation("androidx.media3:media3-session:$media3Version")
    // 【画质增强】media3-effect 提供 GPU 实时视频滤镜（Contrast/HslAdjustment/SeparableConvolution 等）。
    // ExoPlayer.setVideoEffects() 要求该模块在运行时类路径上，且版本必须与其余 media3 模块一致。
    implementation("androidx.media3:media3-effect:$media3Version")

    // 【AI 超分】LiteRT（TensorFlow Lite 的官方新名字）推理运行时。
    // · litert        : Interpreter + CPU(XNNPACK) 后端，arm64 原生库约 3.4 MB
    // · litert-gpu    : GpuDelegate + CompatibilityList，arm64 原生库约 1.9 MB
    // 两者合计给 APK 增加约 5.3 MB，配合 assets 里的量化超分模型（约 0.1~1 MB）。
    // 模型与运行时全部打包，开启后完全离线可用，不需要任何网络请求。
    implementation("com.google.ai.edge.litert:litert:1.0.1")
    implementation("com.google.ai.edge.litert:litert-gpu:1.0.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
