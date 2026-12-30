import java.util.Properties
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
}

// T-28 A1：本机纯 armeabi-v7a（32 位）。原来双 ABI 打进同一个包，多塞一份 arm64 so，包体约翻一倍。
// 当前发布只支持 armeabi-v7a；如果以后要出 64 位包，需要把 arm64-v8a 加入 releaseAbis 并确认所有原生 so 都有 64 位产物。
val releaseAbis = setOf("armeabi-v7a")
val emulatorValidationAbis = setOf("x86", "x86_64")
val targetAbi = providers.gradleProperty("targetAbi").orNull?.trim()?.takeIf { it.isNotEmpty() }
// x86/x86_64 is opt-in for emulator validation only; default app builds stay on release ARM ABIs.
val emulatorValidationAbi = providers.gradleProperty("emulatorValidationAbi").orNull.toBoolean()
val supportedAbis = releaseAbis + if (emulatorValidationAbi) emulatorValidationAbis else emptySet()

require(targetAbi == null || targetAbi in supportedAbis) {
  "Unsupported targetAbi=$targetAbi. Supported values: ${supportedAbis.joinToString()}"
}
require(!emulatorValidationAbi || targetAbi in emulatorValidationAbis) {
  "emulatorValidationAbi=true must be paired with targetAbi=${emulatorValidationAbis.joinToString("/")}."
}

// 长期发布签名：keystore.properties 不进入 Git，按下面顺序查找：
// 1) 环境变量 BILITV_KEYSTORE_PROPERTIES 指向的 properties 文件；
// 2) 仓库根目录 keystore.properties（本机临时使用，已被 .gitignore 忽略）；
// 3) 仓库同级的 签名密钥/keystore.properties（本机 NAS 约定路径）。
// 发布密钥沿用 1.3.33 及更早安装包的证书指纹；更换密钥会导致无法覆盖安装。
val keystorePropertiesFile = sequenceOf(
  System.getenv("BILITV_KEYSTORE_PROPERTIES")?.trim()?.takeIf { it.isNotEmpty() }?.let(::file),
  rootProject.file("keystore.properties").takeIf { it.isFile },
  rootProject.file("../../签名密钥/keystore.properties").takeIf { it.isFile },
).filterNotNull().firstOrNull()
val keystoreProperties = Properties().apply {
  keystorePropertiesFile?.inputStream()?.reader(Charsets.UTF_8)?.use { load(it) }
}
val releaseStoreFile = keystoreProperties.getProperty("storeFile")?.trim()?.takeIf { it.isNotEmpty() }
val releaseStorePassword = keystoreProperties.getProperty("storePassword")
val releaseKeyAlias = keystoreProperties.getProperty("keyAlias")
val releaseKeyPassword = keystoreProperties.getProperty("keyPassword")
val releaseSigningReady = releaseStoreFile != null &&
  file(releaseStoreFile).isFile &&
  !releaseStorePassword.isNullOrEmpty() &&
  !releaseKeyAlias.isNullOrEmpty() &&
  !releaseKeyPassword.isNullOrEmpty()
if (!releaseSigningReady) {
  logger.warn("BiliTV release signing 未配置：release 包将不带签名。请设置 BILITV_KEYSTORE_PROPERTIES 或提供 签名密钥/keystore.properties")
}

// 家庭 NAS 更新主源是可选的本机构建配置，不写进公开仓库：
// -PbilitvNasHost=<host> 或环境变量 BILITV_NAS_HOST 提供；都未设置时只保留国内加速与 GitHub 两个 HTTPS 更新源。
val configuredNasHost = (
  providers.gradleProperty("bilitvNasHost").orNull
    ?: System.getenv("BILITV_NAS_HOST")
  ).orEmpty().trim()
require(configuredNasHost.isEmpty() || Regex("^[A-Za-z0-9.-]+$").matches(configuredNasHost)) {
  "bilitvNasHost 只接受主机名或 IPv4 地址"
}

abstract class GenerateNetworkSecurityConfigTask : DefaultTask() {
  @get:Input abstract val nasHost: Property<String>
  @get:OutputDirectory abstract val outputDir: DirectoryProperty

  @TaskAction
  fun generate() {
    val host = nasHost.get().trim()
    val nasDomain = if (host.isEmpty()) {
      ""
    } else {
      "        <!-- 本机可选 NAS 更新主源（仅本机构建启用）；其余更新域仍强制 HTTPS。 -->\n" +
        "        <domain includeSubdomains=\"false\">$host</domain>\n"
    }
    val xml = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
      "<!-- 明文只留给弹幕长连接的 comet 域（chat.bilibili.com 及其子域），其余一律禁明文。 -->\n" +
      "<network-security-config>\n" +
      "    <base-config cleartextTrafficPermitted=\"false\" />\n" +
      "    <domain-config cleartextTrafficPermitted=\"true\">\n" +
      "        <domain includeSubdomains=\"true\">chat.bilibili.com</domain>\n" +
      nasDomain +
      "    </domain-config>\n" +
      "</network-security-config>\n"
    val dir = outputDir.get().asFile.resolve("xml")
    dir.mkdirs()
    dir.resolve("network_security_config.xml").writeText(xml, Charsets.UTF_8)
  }
}

val generateNetworkSecurityConfig = tasks.register<GenerateNetworkSecurityConfigTask>("generateNetworkSecurityConfig") {
  nasHost.set(configuredNasHost)
}

androidComponents {
  onVariants { variant ->
    variant.sources.res?.addGeneratedSourceDirectory(
      generateNetworkSecurityConfig,
      GenerateNetworkSecurityConfigTask::outputDir,
    )
  }
}

android {
  namespace = "com.kirin.bilitv"
  compileSdk = 36

  signingConfigs {
    if (releaseSigningReady) {
      create("release") {
        storeFile = file(releaseStoreFile!!)
        storePassword = releaseStorePassword
        keyAlias = releaseKeyAlias
        keyPassword = releaseKeyPassword
      }
    }
  }

  defaultConfig {
    applicationId = "com.kirin.bilitv"
    minSdk = 23
    targetSdk = 36
    versionCode = 251
    versionName = "1.3.33"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    buildConfigField("String", "NAS_HOST", "\"$configuredNasHost\"")

    ndk {
      abiFilters.clear()
      abiFilters += targetAbi?.let(::listOf) ?: releaseAbis.toList()
    }

  }

  buildTypes {
    debug {
      isMinifyEnabled = false
      isShrinkResources = false
    }
    release {
      signingConfig = if (releaseSigningReady) signingConfigs.getByName("release") else null
      isDebuggable = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(
        getDefaultProguardFile("proguard-android-optimize.txt"),
        "proguard-rules.pro",
      )
    }
  }

  buildFeatures {
    compose = true
    // BT-UPDATE-01：更新面板需要读 BuildConfig 的当前版本号做比对
    buildConfig = true
  }

  androidResources {
    localeFilters += listOf("zh")
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  packaging {
    resources {
      excludes += setOf(
        "/META-INF/{AL2.0,LGPL2.1}",
        "/META-INF/**/LICENSE.txt",
      )
    }
  }
}

kotlin {
  compilerOptions {
    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
  }
}

dependencies {
  implementation(platform(libs.compose.bom))

  implementation(libs.activity.compose)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.lifecycle.viewmodel.ktx)
  implementation(libs.backdrop)
  implementation(libs.compose.foundation)
  implementation(libs.compose.material3)
  implementation(libs.compose.ui)
  implementation(libs.compose.ui.graphics)
  implementation(libs.compose.ui.tooling.preview)
  implementation(libs.coil.compose)
  implementation(libs.coroutines.android)
  implementation(libs.danmaku.render.engine)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.media3.datasource.okhttp)
  implementation(libs.media3.exoplayer)
  implementation(libs.media3.exoplayer.dash)
  implementation(libs.media3.exoplayer.hls)
  implementation(libs.media3.ui)
  implementation(libs.okhttp)
  implementation(libs.okhttp.brotli)
  implementation(libs.tv.material)
  implementation(libs.zxing.core)

  testImplementation(libs.junit4)

  androidTestImplementation(platform(libs.compose.bom))
  androidTestImplementation(libs.compose.ui.test.junit4)

  debugImplementation(libs.compose.ui.test.manifest)
  debugImplementation(libs.compose.ui.tooling)
}











