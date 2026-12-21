package net.momirealms

import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.tasks.TaskContainer
import org.gradle.api.tasks.bundling.Jar
import org.gradle.kotlin.dsl.named

open class RelocationExtension(private val tasks: TaskContainer) {
    private val libs: String = "net.momirealms.craftengine.libraries"
    private val common: Map<String, String> = mapOf(
        "net.kyori" to libs,
        "net.momirealms.sparrow.reflection" to "$libs.reflection",
        "net.momirealms.sparrow.nbt" to "$libs.nbt",
        "net.momirealms.sparrow.message" to "$libs.message",
        "net.momirealms.sparrow.expr" to "$libs.expression",
        "net.momirealms.sparrow.yaml" to "$libs.yaml",
        "net.momirealms.antigrieflib" to "$libs.antigrieflib",
        "cn.gtemc.itembridge" to "$libs.itembridge",
        "cn.gtemc.levelerbridge" to "$libs.levelerbridge",
        "org.incendo" to libs,
        "org.bstats" to "$libs.bstats",
        "com.github.benmanes.caffeine" to "$libs.caffeine",
        "net.bytebuddy" to "$libs.bytebuddy",
        "org.snakeyaml" to "$libs.snakeyaml",
        "org.ahocorasick" to "$libs.ahocorasick",
        "net.jpountz" to "$libs.jpountz",
        "software.amazon.awssdk" to "$libs.awssdk",
        "software.amazon.eventstream" to "$libs.eventstream",
        "com.google.common.jimfs" to "$libs.jimfs",
        "org.apache.commons" to "$libs.commons",
        "io.leangen.geantyref" to "$libs.geantyref",
        "ca.spottedleaf.common" to "$libs.spottedleaf.common",
        "ca.spottedleaf.concurrentutil" to "$libs.spottedleaf.concurrentutil",
        "ca.spottedleaf.ioutil" to "$libs.spottedleaf.ioutil",
        "io.netty.handler.codec.http" to "$libs.netty.handler.codec.http",
        "io.netty.handler.codec.rtsp" to "$libs.netty.handler.codec.rtsp",
        "io.netty.handler.codec.spdy" to "$libs.netty.handler.codec.spdy",
        "io.netty.handler.codec.http2" to "$libs.netty.handler.codec.http2",
        "io.github.bucket4j" to "$libs.bucket4j",
        "com.zaxxer.hikari" to "$libs.hikari",
        "org.jdbi" to "$libs.jdbi",
        "org.flywaydb" to "$libs.flywaydb",
        "com.fasterxml.jackson" to "$libs.jackson",
        "tools.jackson" to "$libs.jackson3",
        "com.mongodb" to "$libs.mongodb",
        "org.bson" to "$libs.bson"
    )

    fun applyCommon() {
        applyRules(this.common)
        this.tasks.named<ShadowJar>("shadowJar") {
            mergeServiceFiles()
            filesMatching("META-INF/services/**") {
                duplicatesStrategy = DuplicatesStrategy.INCLUDE
            }
        }
    }

    fun applyRules(rules: Map<String, String>) {
        this.tasks.named<ShadowJar>("shadowJar") {
            rules.forEach { (from, to) -> relocate(from, to) }
        }
        this.tasks.named<Jar>("sourcesJar") {
            inputs.property("sourceRelocations", rules)
            filteringCharset = "UTF-8"
            val packages: Regex = rules.keys.joinToString("|", "(?<![\\w$.])(?:", ")(?=\\.)", transform = Regex::escape).toRegex()
            filesMatching("**/*.java") {
                filter { line: String ->
                    packages.replace(line) { match -> rules.getValue(match.value) }
                }
            }
        }
    }
}
