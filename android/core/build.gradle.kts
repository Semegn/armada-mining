import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    api(libs.serialization.json)
    api(libs.coroutines.core)
    api(libs.okhttp)
    testImplementation(libs.junit)
    testImplementation(libs.icu4j)
}

// The website's own JavaScript answers the questions first (needs Node, like the website itself).
// Different time zones, because the website mixes local and UTC dates.
val parityDir = layout.buildDirectory.dir("parity")
val parityCases = listOf(
    "Africa/Addis_Ababa", "UTC", "America/New_York", "Asia/Kolkata", "Pacific/Auckland", "Europe/Paris",
).mapIndexed { i, zone ->
    tasks.register<Exec>("parityCases${zone.replace(Regex("[^A-Za-z]"), "")}") {
        val out = parityDir.map { it.file("${zone.replace('/', '-')}.json") }
        inputs.files(rootProject.file("../src/App.jsx"), rootProject.file("scripts/parity-cases.mjs"), rootProject.file("scripts/website.mjs"))
        outputs.file(out)
        environment("TZ", zone)
        commandLine("node", rootProject.file("scripts/parity-cases.mjs").path, out.get().asFile.path, "${i + 1}")
        doFirst { out.get().asFile.parentFile.mkdirs() }
    }
}

// What the website's Supabase library sends for each thing the website does with it.
val requestsFile = layout.buildDirectory.file("requests.json")
val recordRequests = tasks.register<Exec>("recordRequests") {
    inputs.files(rootProject.file("scripts/requests.mjs"), rootProject.file("../package-lock.json"))
    outputs.file(requestsFile)
    commandLine("node", rootProject.file("scripts/requests.mjs").path, requestsFile.get().asFile.path)
}

tasks.test {
    dependsOn(parityCases, recordRequests)
    systemProperty("requests.file", requestsFile.get().asFile.path)
    inputs.dir(parityDir)
    systemProperty("parity.dir", parityDir.get().asFile.path)
    maxHeapSize = "2g"
    testLogging { showStandardStreams = true }
}
