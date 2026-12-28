plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

val ktlintCli =
    configurations.create("ktlintCli") {
        isCanBeConsumed = false
        isTransitive = false
    }

dependencies {
    add(ktlintCli.name, "io.github.ktlint.core:ktlint-cli:2.0.0:all")
}

val kotlinSources =
    fileTree(".") {
        include("app/src/**/*.kt", "*.gradle.kts", "app/*.gradle.kts")
        exclude("**/build/**")
    }

fun registerKtlintTask(
    name: String,
    format: Boolean,
) = tasks.register<JavaExec>(name) {
    group = "verification"
    classpath = ktlintCli
    mainClass.set("io.github.ktlint.core.Main")
    inputs.files(kotlinSources).skipWhenEmpty()
    if (format) {
        args("--format")
    }
    args(kotlinSources.files.sortedBy { it.path }.map { it.absolutePath })
}

registerKtlintTask("ktlintFormat", format = true)
registerKtlintTask("ktlintCheck", format = false)
