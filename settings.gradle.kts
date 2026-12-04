pluginManagement {
    // 钉入新版 R8/D8：AGP 8.7.3 自带的 D8 在超组合函数（270+ 寄存器）上
    // 生成的字节码会被新版 ART 校验器拒绝（VerifyError: register vN has type
    // Reference: State but expected Integer，点封面进播放页即闪退）。
    // D8 与 R8 同一个 jar，显式 classpath 让 Gradle 解析到更高版本，
    // dexer 一并升级。构建工具变更不影响业务代码。
    buildscript {
        repositories {
            maven { url = uri("https://maven.aliyun.com/repository/google") }
            google()
            mavenCentral()
        }
        dependencies {
            classpath("com.android.tools:r8:8.11.18")
        }
    }
    repositories {
        // 阿里云镜像优先（国内速度快，避开 Maven Central 限速）
        maven { url = uri("https://maven.aliyun.com/repository/gradle-plugin") }
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // 本地修补过的 miuix-blur / miuix-shader（minCompileSdk 37→35，
        // 并剥离其 Compose 1.12 传递依赖，改由本项目 Compose 1.9.5 供货）
        maven { url = uri(rootDir.resolve("libs_miuix")) }
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        maven { url = uri("https://maven.aliyun.com/repository/central") }
        google()
        mavenCentral()
    }
}

rootProject.name = "MultiThreadDownloader"
include(":app")
include(":desktop")
