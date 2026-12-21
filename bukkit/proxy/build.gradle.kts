import net.momirealms.common
import net.momirealms.netty
import net.momirealms.paperServer

plugins {
    id("craft-engine-publish")
}

repositories {
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.momirealms.net/releases/")
}

dependencies {
    // Platform
    paperServer(project)
    common(project)
    netty(project)
    implementation(libs.sparrow.reflection)
}

relocation.applyRules(mapOf(
    "net.momirealms.sparrow.reflection" to "net.momirealms.craftengine.libraries.reflection",
    "net.kyori" to "net.momirealms.craftengine.libraries"
))

tasks.shadowJar {
    archiveClassifier = ""
    archiveFileName = "proxy.jarinjar"
}

artifacts {
    implementation(tasks.shadowJar)
}

publishing {
    publications {
        create<MavenPublication>("bukkitProxy") {
            artifactId = "craft-engine-bukkit-proxy"
            from(components["shadow"])
            artifact(tasks["sourcesJar"])
            publication.applyCommonPom(this, "CraftEngine Bukkit Proxy")
        }
    }
}
