import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

group = "com.ismail.fixer"
version = "1.0.3"

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)

    implementation(libs.okhttp)
    implementation(libs.coroutines.core)
    implementation(libs.coroutines.swing)
    implementation(libs.json)

    testImplementation(libs.junit)
}

compose.desktop {
    application {
        mainClass = "com.ismail.fixer.Fixer"

        nativeDistributions {
            targetFormats(TargetFormat.Deb)
            packageName = "fixer"
            packageVersion = "1.0.3"
            description = "Fixer — задания, исполнители и сообщения"
            vendor = "Ismail"

            linux {
                iconFile.set(project.file("src/main/resources/icon.png"))
                menuGroup = "Network"
                appCategory = "Network"
            }
        }
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }
}
