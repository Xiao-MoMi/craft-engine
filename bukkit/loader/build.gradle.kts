import net.minecrell.pluginyml.paper.PaperPluginDescription
import net.momirealms.nbt
import net.momirealms.paperServer
import net.momirealms.versionOf
import xyz.jpenilla.runpaper.task.RunServer
import xyz.jpenilla.runtask.pluginsapi.PluginDownloadService
import xyz.jpenilla.runtask.service.DownloadsAPIService

plugins {
    alias(libs.plugins.bukkit.yml)
    alias(libs.plugins.paper.yml)
    alias(libs.plugins.run.paper)
}

repositories {
    maven("https://jitpack.io/")
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.momirealms.net/releases/")
    maven("https://repo.gtemc.net/releases/")
    mavenCentral()
}

dependencies {
    // Platform
    paperServer(project)
    nbt(project)

    implementation(project(":core"))
    implementation(project(":bukkit")) {
        exclude(group = "net.momirealms", module = "antigrieflib")
    }
    implementation(project(":bukkit:legacy"))
    implementation(project(":bukkit:compatibility"))
    implementation(project(":bukkit:compatibility:legacy"))
    implementation(project(":common-files"))

    // leafpile
    implementation(files("${rootProject.rootDir}/libs/leafpile-${versionOf("leafpile")}.jar"))

    implementation(libs.sparrow.minimessage)
    implementation(libs.sparrow.util)
    implementation(libs.itembridge)
    implementation(libs.levelerbridge)
    implementation(files("${rootProject.rootDir}/libs/jni-internal-lookup-${versionOf("jni-internal-lookup")}.jar"))
}

bukkit {
    load = net.minecrell.pluginyml.bukkit.BukkitPluginDescription.PluginLoadOrder.STARTUP
    main = "net.momirealms.craftengine.bukkit.plugin.BukkitCraftEnginePlugin"
    version = project.version.toString()
    name = "CraftEngine"
    apiVersion = "1.20"
    authors = listOf("XiaoMoMi")
    contributors = listOf("https://github.com/Xiao-MoMi/craft-engine/graphs/contributors")
    softDepend = listOf("WorldEdit", "FastAsyncWorldEdit")
    foliaSupported = true
}

paper {
    load = net.minecrell.pluginyml.bukkit.BukkitPluginDescription.PluginLoadOrder.STARTUP
    main = "net.momirealms.craftengine.bukkit.plugin.PaperCraftEnginePlugin"
    bootstrapper = "net.momirealms.craftengine.bukkit.plugin.PaperCraftEngineBootstrap"
    version = project.version.toString()
    name = "CraftEngine"
    apiVersion = "1.20"
    authors = listOf("XiaoMoMi")
    contributors = listOf("https://github.com/Xiao-MoMi/craft-engine/graphs/contributors")
    foliaSupported = true
    serverDependencies {
        // WorldEdit
        register("WorldEdit") {
            required = false
            load = PaperPluginDescription.RelativeLoadOrder.BEFORE
        }
        register("FastAsyncWorldEdit") {
            required = false
            load = PaperPluginDescription.RelativeLoadOrder.BEFORE
            joinClasspath = false
        }

        register("PlaceholderAPI") { required = false }
        register("Skript") {
            required = false
            load = PaperPluginDescription.RelativeLoadOrder.AFTER
        }
        register("Denizen") {
            required = false
            load = PaperPluginDescription.RelativeLoadOrder.AFTER
        }
        register("LuckPerms") { required = false }
        register("ViaVersion") { required = false }
        register("Vault") { required = false }
        register("AxiomPaper") { required = false }
        register("QuickShop-Hikari") { required = false }
        register("FakePlayerPlus") { required = false }
        register("CoreProtect") { required = false }

        // PacketEvents
        register("GrimAC") { required = false }
        register("packetevents") { required = false }

        // Geyser
        register("Geyser-Spigot") { required = false }
        register("floodgate") { required = false }

        // AdvancedSlimePaper
        register("SlimeWorldPlugin") { required = false }
        register("SlimeWorldManager") { required = false }
        register("ASPaperPlugin") { required = false }

        // external models
        register("ModelEngine") { required = false }
        register("BetterModel") { required = false }

        // external huds
        register("BetterHud") { required = false }
        register("CustomNameplates") { required = false }

        // external items
        register("AdvancedItems") { required = false }
        register("AzureFlow") { required = false }
        register("Baikiruto") { required = false }
        register("BreweryX") { required = false }
        register("CrazyVouchers") { required = false }
        register("CustomCrafting") { required = false }
        register("CustomFishing") { required = false }
        register("DragonArmourers") { required = false }
        register("EcoArmor") { required = false }
        register("EcoCrates") { required = false }
        register("EcoItems") { required = false }
        register("EcoMobs") { required = false }
        register("EcoPets") { required = false }
        register("EcoScrolls") { required = false }
        register("EmakiItem") { required = false }
        register("ExecutableBlocks") { required = false }
        register("ExecutableItems") { required = false }
        register("HeadDatabase") { required = false }
        register("HMCCosmetics") { required = false }
        register("ItemEdit") { required = false }
        register("ItemsAdder") { required = false }
        register("ItemsXL") { required = false }
        register("MagicGem") { required = false }
        register("MMOItems") { required = false }
        register("MythicMobs") { required = false }
        register("NeigeItems") { required = false }
        register("Nexo") { required = false }
        register("Nova") { required = false }
        register("Oraxen") { required = false }
        register("PxRpg") { required = false }
        register("Ratziel") { required = false }
        register("Reforges") { required = false }
        register("RPGItems") { required = false }
        register("Sertraline") { required = false }
        register("Slimefun") { required = false }
        register("StatTrackers") { required = false }
        register("SX-Item") { required = false }
        register("Talismans") { required = false }
        register("Zaphkiel") { required = false }

        // leveler
        register("AuraSkills") { required = false }
        register("AureliumSkills") { required = false }
        register("mcMMO") { required = false }
        register("MMOCore") { required = false }
        register("Jobs") { required = false }
        register("EcoSkills") { required = false }
        register("EcoJobs") { required = false }

        // anti grief lib
        register("Dominion") { required = false }
        register("WorldGuard") { required = false }
        register("Kingdoms") { required = false }
        register("Lands") { required = false }
        register("IridiumSkyblock") { required = false }
        register("CrashClaim") { required = false }
        register("GriefDefender") { required = false }
        register("HuskClaims") { required = false }
        register("BentoBox") { required = false }
        register("HuskTowns") { required = false }
        register("PlotSquared") { required = false }
        register("Residence") { required = false }
        register("SuperiorSkyblock2") { required = false }
        register("Towny") { required = false }
        register("FabledSkyBlock") { required = false }
        register("GriefPrevention") { required = false }
        register("RedProtect") { required = false }
        register("Landlord") { required = false }
        register("uSkyBlock") { required = false }
        register("XClaim") { required = false }
        register("UltimateClaims") { required = false }
        register("UltimateClans") { required = false }
        register("PreciousStones") { required = false }
        register("hClaims") { required = false }
        register("Factions") { required = false }
        register("NoBuildPlus") { required = false }
        register("SimpleClaimSystem") { required = false }
        register("LandClaimPlugin") { required = false }
        register("LWCX") { required = false }
        register("Homestead") { required = false }
        register("vane-regions") { required = false }
        register("OneBlock") { required = false }
    }
}

artifacts {
    implementation(tasks.shadowJar)
}

relocation.applyCommon()

tasks {
    shadowJar {
        manifest {
            attributes["paperweight-mappings-namespace"] = "mojang"
        }
        from(project(":bukkit:proxy").tasks.shadowJar.flatMap { it.archiveFile })
        archiveFileName = "${rootProject.name}-plugin-${project.version}.jar"
        destinationDirectory.set(file("$rootDir/target"))
    }
}

listOf("26.1.2", "26.2", "26.3", "26.4", "26.4.1").forEach {
    registerPaperTask(it, javaVersion = 25)
}

listOf(
    "1.21.11",
    "1.21.10",
    "1.21.8",
    "1.21.5",
    "1.21.4",
    "1.21.3",
    "1.21.1",
    "1.20.6",
    "1.20.4",
    "1.20.2",
    "1.20.1"
).forEach { version ->
    registerPaperTask(version)
}

fun registerPaperTask(version: String, dirName: String = version, javaVersion: Int = 21, serverJarFile: File? = null) {
    fun RunServer.applyCommonConfig() {
        description = "run dev server"
        minecraftVersion(version)
        serverJarFile?.let { serverJar(it) }
        pluginJars.from(tasks.shadowJar.flatMap { it.archiveFile })

        javaLauncher = javaToolchains.launcherFor {
            languageVersion = JavaLanguageVersion.of(javaVersion)
        }

        systemProperties["com.mojang.eula.agree"] = true
        systemProperties["net.momirealms.craftengine.dev"] = true

        jvmArgs("-Dorg.bukkit.plugin.java.LibraryLoader.centralURL=https://maven.aliyun.com/repository/central", "-Dsun.stdout.encoding=UTF-8", "-Dsun.stderr.encoding=UTF-8")
    }

    tasks.register<RunServer>("$version-paper") {
        description = "run dev server"
        group = "run dev server"
        runDirectory = rootProject.layout.projectDirectory.dir("runPaper/$dirName")
        applyCommonConfig()
    }

    tasks.register<RunServer>("$version-folia") {
        description = "run dev server"
        group = "run dev server"
        runDirectory = rootProject.layout.projectDirectory.dir("runFolia/$dirName")

        downloadsApiService.convention(DownloadsAPIService.folia(project))
        pluginDownloadService.convention(PluginDownloadService.paper(project))

        applyCommonConfig()
    }
}
