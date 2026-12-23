import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.4.21"
    kotlin("plugin.compose") version "2.4.21"
    id("org.jetbrains.compose") version "1.12.2"
}

group = "xhub"
version = "0.8.0"

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    // 内嵌终端：JediTerm(Swing 组件) + pty4j(真 PTY)
    implementation("org.jetbrains.jediterm:jediterm-ui:3.76")
    implementation("org.jetbrains.jediterm:jediterm-core:3.76")
    implementation("org.jetbrains.pty4j:pty4j:0.13.10")
    implementation("org.slf4j:slf4j-nop:2.0.17")
    // 设备清单存取（~/.config/xhub/devices.json）
    implementation("com.google.code.gson:gson:2.11.0")
}

kotlin {
    jvmToolchain(25)
}

compose.desktop {
    application {
        mainClass = "xhub.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Msi)
            packageName = "XHub"
            packageVersion = "0.8.0"
            description = "汐枢 · XHub — 家庭服务器统一管理中心"
            vendor = "XHub"
            modules("java.naming")

            linux {
                menuGroup = "Utility"
                shortcut = true
                appCategory = "Utility"
            }
            windows {
                menuGroup = "Yunxi"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "b7d2e4a1-3c59-4f8e-9a16-2e7c8b4d0f31"
            }
        }
    }
}
