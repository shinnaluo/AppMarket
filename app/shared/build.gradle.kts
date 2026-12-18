plugins {
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
}

val generatedSrcDir = layout.buildDirectory.dir("generated/projectConfig")

kotlin {
    jvmToolchain(ProjectConfig.JVM_VERSION)

    android {
        androidResources.enable = true
        compileSdk {
            version = release(ProjectConfig.Android.COMPILE_SDK) {
                minorApiLevel = ProjectConfig.Android.COMPILE_SDK_MINOR
            }
        }
        minSdk = ProjectConfig.Android.MIN_SDK
        namespace = "${ProjectConfig.PACKAGE_NAME}.app.shared"
    }

    jvm("desktop")

    sourceSets {
        val desktopMain = getByName("desktopMain")
        val commonMain = getByName("commonMain") {
            kotlin.srcDir(generatedSrcDir.map { it.dir("kotlin") })
        }
        commonMain.dependencies {
            implementation(projects.domain)
            api(libs.miuix.ui)
            implementation(libs.miuix.blur)
            implementation(libs.miuix.icons)
            implementation(libs.miuix.preference)
            implementation(libs.miuix.nav)
            implementation(libs.miuix.squircle)
            implementation(libs.androidx.lifecycle.viewmodel)
            implementation(libs.androidx.lifecycle.runtime)
            implementation(libs.androidx.navigationevent)
            implementation(libs.jetbrains.components.resources)
            implementation(libs.kotlinx.collections.immutable)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)
            implementation(libs.koin.core)
            implementation(libs.koin.compose.viewmodel)
            implementation(libs.coil.compose)
            implementation(libs.coil.network.ktor3)
            implementation(libs.compose.media.player)
            implementation(libs.ktor.client.core)
        }

        androidMain.dependencies {
            implementation(libs.androidx.activity)
            implementation(libs.androidx.core.ktx)
        }

        desktopMain.dependencies {
            implementation(compose.desktop.currentOs)
        }

        getByName("desktopTest").dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }

    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "${ProjectConfig.PACKAGE_NAME}.resources"
}

composeCompiler {
    stabilityConfigurationFiles.add(
        rootProject.layout.projectDirectory.file("app/shared/compose_compiler_config.conf")
    )
}

val generateVersionInfo = tasks.register<GenerateVersionInfoTask>("generateVersionInfo") {
    description = "generateVersionInfo"
    versionName.set(ProjectConfig.VERSION_NAME)
    versionCode.set(resolveVersionCode())
    outputFile.set(generatedSrcDir.map { it.file("kotlin/misc/VersionInfo.kt") })
}

tasks.named("generateComposeResClass").configure {
    dependsOn(generateVersionInfo)
}

// CI 只跑 `:app:shared:desktopTest`，而 data 模块自己有一整套桌面单元测试（各商店解析器、签名、
// 补丁引擎、存储迁移，40+ 文件），因为没人挂依赖，历史上一次都没在 CI 里被执行过——解析器改坏了
// 也不会有人发现。这里把 data 的桌面测试挂进 shared 的 desktopTest，跑 shared 测试时一起跑。
// 需要真网络的用例都在开头用环境变量开关提前 return，CI 环境下不会真发请求。
tasks.named("desktopTest") {
    dependsOn(":data:desktopTest")
}
