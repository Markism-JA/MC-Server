import java.io.File

plugins {
    java
}

group = "com.crossplaysmp.core"
version = "1.0.0"

java {
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

sourceSets {
    named("main") {
        java.setSrcDirs(listOf("src"))
        resources.setSrcDirs(listOf("resources"))
    }
    named("test") {
        java.setSrcDirs(listOf("test"))
    }
}

val versionTokenRegex = Regex("""(\d+|\D+)""")

fun compareNatural(a: String, b: String): Int {
    val ta = versionTokenRegex.findAll(a).map { it.value }.toList()
    val tb = versionTokenRegex.findAll(b).map { it.value }.toList()
    val count = minOf(ta.size, tb.size)
    for (i in 0 until count) {
        val xa = ta[i]
        val xb = tb[i]
        val cmp = if (xa[0].isDigit() && xb[0].isDigit()) {
            xa.toBigInteger().compareTo(xb.toBigInteger())
        } else {
            xa.compareTo(xb)
        }
        if (cmp != 0) return cmp
    }
    return ta.size.compareTo(tb.size)
}

fun allJarsUnder(dir: File): List<File> {
    if (!dir.isDirectory) return emptyList()
    return dir.walkTopDown()
        .filter { it.isFile && it.extension.equals("jar", ignoreCase = true) }
        .sortedWith { a, b -> compareNatural(a.relativeTo(dir).path, b.relativeTo(dir).path) }
        .toList()
}

fun latestJar(dir: File): File? = allJarsUnder(dir).lastOrNull()

fun matchingJars(dir: File, regexes: List<Regex>): List<File> {
    if (!dir.isDirectory) return emptyList()
    return dir.listFiles()
        ?.filter { file ->
            file.isFile &&
                file.extension.equals("jar", ignoreCase = true) &&
                regexes.any { it.matches(file.name) }
        }
        ?.sortedWith { a, b -> compareNatural(a.name, b.name) }
        ?: emptyList()
}

val dataDir = layout.projectDirectory.dir("../../data").asFile
val librariesDir = dataDir.resolve("libraries")
val pluginsDir = dataDir.resolve("plugins")

val purpurApiJar = latestJar(librariesDir.resolve("org/purpurmc/purpur/purpur-api"))
if (purpurApiJar == null) {
    logger.warn(
        "Purpur API JAR not found under ${librariesDir.resolve("org/purpurmc/purpur/purpur-api")}. " +
            "Run 'make up' once so Purpur extracts its libraries and downloads plugin dependencies."
    )
}

val mainCompileJars = buildList {
    purpurApiJar?.let(::add)

    // Transitive API dependencies required by javac
    listOf(
        "com/google/guava/guava",
        "net/md-5/bungeecord-chat",
        "com/mojang/brigadier"
    ).forEach { rel ->
        latestJar(librariesDir.resolve(rel))?.let(::add)
    }

    // Pick latest version of each net.kyori Adventure artifact to avoid classpath conflicts
    val kyoriDir = librariesDir.resolve("net/kyori")
    if (kyoriDir.isDirectory) {
        kyoriDir.listFiles()
            ?.filter { it.isDirectory }
            ?.sortedBy { it.name }
            ?.forEach { artifactDir ->
                latestJar(artifactDir)?.let(::add)
            }
    }

    // Plugin dependencies across all CrossplayCore modules
    val pluginPatterns = listOf(
        Regex("""^AuthMe-.*\.jar$"""),
        Regex("""^JWaypoints-.*\.jar$"""),
        Regex("""^VaultUnlocked-.*\.jar$"""),
        Regex("""^EssentialsX-[0-9].*\.jar$"""),
        Regex("""^squaremap-.*\.jar$"""),
        Regex("""^GriefPrevention.*\.jar$"""),
        Regex("""^QuickShop-Hikari.*\.jar$"""),
        Regex("""^floodgate.*\.jar$"""),
        Regex("""^PlaceholderAPI-.*\.jar$"""),
        Regex("""^EconomyShopGUI-.*\.jar$"""),
        Regex("""^ModernAuction-.*\.jar$"""),
        Regex("""^ODailyQuests-.*\.jar$"""),
        Regex("""^AuraSkills-.*\.jar$"""),
        Regex("""^EvenMoreFish-.*\.jar$"""),
        Regex("""^CrazyEnchantments-.*\.jar$""")
    )
    addAll(matchingJars(pluginsDir, pluginPatterns))
}.distinct()

val testExtraJars = buildList {
    addAll(allJarsUnder(librariesDir.resolve("io/netty")))
    addAll(allJarsUnder(librariesDir.resolve("com/google/guava")))
    latestJar(librariesDir.resolve("org/yaml/snakeyaml"))?.let(::add)

    if (pluginsDir.isDirectory) {
        pluginsDir.listFiles()
            ?.filter { it.isFile && it.extension.equals("jar", ignoreCase = true) && !it.name.startsWith("CrossplayCore-") }
            ?.sortedWith { a, b -> compareNatural(a.name, b.name) }
            ?.let(::addAll)
    }
}.distinct()

configurations.named("testImplementation") {
    extendsFrom(configurations.named("compileOnly").get())
}

dependencies {
    compileOnly(files(mainCompileJars))
    testImplementation(files(testExtraJars))
}

val currentJavaMajor = JavaVersion.current().majorVersion.toInt()
val javaVersionLineRegex = Regex("""^JAVA_VERSION="(\d+)(?:[._"].*)?$""")

val fallbackJdkMajor: Int? = if (currentJavaMajor < 25) {
    File("/usr/lib/jvm").listFiles()
        ?.filter { it.isDirectory }
        ?.mapNotNull { jvmDir ->
            val releaseFile = jvmDir.resolve("release")
            if (!releaseFile.isFile) return@mapNotNull null
            releaseFile.useLines { lines ->
                lines.firstNotNullOfOrNull { line ->
                    javaVersionLineRegex.matchEntire(line.trim())?.groupValues?.get(1)?.toIntOrNull()
                }
            }
        }
        ?.filter { it >= 25 }
        ?.maxOrNull()
} else {
    null
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
    options.encoding = "UTF-8"
    options.compilerArgs.add("-Xlint:deprecation")
    if (currentJavaMajor < 25 && fallbackJdkMajor != null) {
        javaCompiler.set(
            javaToolchains.compilerFor {
                languageVersion.set(JavaLanguageVersion.of(fallbackJdkMajor))
            }
        )
    }
}

tasks.processResources {
    from(layout.projectDirectory.file("plugin.yml"))
}

tasks.jar {
    archiveBaseName.set("CrossplayCore")
    archiveVersion.set(project.version.toString())
}

val runOfflineTests = tasks.register<JavaExec>("runOfflineTests") {
    group = "verification"
    description = "Runs the CrossplayCore offline test suite (CrossplayCoreTestRunner)."
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.crossplaysmp.core.CrossplayCoreTestRunner")
    args(layout.projectDirectory.file("resources/config.yml").asFile.absolutePath)
    if (currentJavaMajor < 25 && fallbackJdkMajor != null) {
        javaLauncher.set(
            javaToolchains.launcherFor {
                languageVersion.set(JavaLanguageVersion.of(fallbackJdkMajor))
            }
        )
    }
}

tasks.test {
    failOnNoDiscoveredTests.set(false)
}

tasks.named("check") {
    dependsOn(runOfflineTests)
}

tasks.register("deployPlugin") {
    group = "distribution"
    description = "Builds the plugin JAR and copies it into data/plugins/, removing stale CrossplayCore-*.jar files."
    dependsOn(tasks.jar)
    doLast {
        pluginsDir.mkdirs()
        pluginsDir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("CrossplayCore-") && it.extension.equals("jar", ignoreCase = true) }
            ?.forEach { stale ->
                if (stale.delete()) {
                    logger.lifecycle("Removed stale JAR: ${stale.absolutePath}")
                }
            }
        val builtJar = tasks.jar.get().archiveFile.get().asFile
        val dest = pluginsDir.resolve(builtJar.name)
        builtJar.copyTo(dest, overwrite = true)
        logger.lifecycle("Deployed ${dest.absolutePath}")
    }
}