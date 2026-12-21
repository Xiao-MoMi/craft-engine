import net.momirealms.adventure

repositories {
    mavenCentral()
    maven("https://repo.momirealms.net/releases/")
}

dependencies {
    adventure(project, JavaPlugin.IMPLEMENTATION_CONFIGURATION_NAME)
}

configurations.implementation {
    exclude(mapOf("group" to "org.jspecify", "module" to "jspecify"))
}

relocation.applyRules(mapOf(
    "net.kyori" to "net.momirealms.craftengine.libraries",
    "net.momirealms.sparrow.message" to "net.momirealms.craftengine.libraries.message"
))

tasks.shadowJar {
    archiveBaseName.set("adventure-bundle")
    archiveClassifier = ""
}
