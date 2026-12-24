import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import java.io.File
import org.gradle.api.tasks.Exec
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    kotlin("jvm") version "2.4.10"
    id("net.fabricmc.fabric-loom") version "1.19-SNAPSHOT"
    id("maven-publish")
    // 仅用于把 squirrelid 重定位到 WorldGuard 的 profile 包（见 docs/实现计划.md §4.2）。
    id("com.gradleup.shadow") version "9.3.2"
}

version = project.property("mod_version") as String
group = project.property("maven_group") as String

base {
    archivesName.set(project.property("archives_base_name") as String)
}

val targetJavaVersion = 25
java {
    toolchain.languageVersion = JavaLanguageVersion.of(targetJavaVersion)
    // Loom will automatically attach sourcesJar to a RemapSourcesJar task and to the "build" task
    // if it is present.
    // If you remove this line, sources will not be generated.
    withSourcesJar()
}

// 世界编辑依赖：默认取同级仓库构建产物，可用 -PfaweJar=<path> 覆盖。
val faweVersion = project.property("fawe_version") as String
val faweJar: File = (findProperty("faweJar") as String?)?.let(::file)
    ?: file("../FastAsyncWorldEditFabric/build/libs/fastasyncworldeditfabric-$faweVersion.jar")
if (!faweJar.isFile) {
    logger.warn(
        "FAWE jar not found: {}. Compilation of WorldGuard core will fail; " +
            "build FastAsyncWorldEditFabric first or pass -PfaweJar=<path>.",
        faweJar.absolutePath
    )
}

// mcpfabric 仅用于开发期测试（docs/实现计划.md §8），缺失不影响构建。
val mcpFabricJar: File? = ((findProperty("mcpFabricJar") as String?)?.let(::file)
    ?: file("../FastAsyncWorldEditFabric/run-client/mods/mcpfabric-0.10.0+26.2.jar"))
    .takeIf { it.isFile }

// -PquickPlayServer=<host:port>：开发客户端直接进服；不传则停在主菜单。
val quickPlayServer = (findProperty("quickPlayServer") as String?)?.takeIf { it.isNotBlank() }
// -PwgDebugPermissions=true：给 run 任务追加调试属性，供权限排障使用。
val wgDebugPermissions = (findProperty("wgDebugPermissions") as String?)?.toBoolean() == true

loom {
    splitEnvironmentSourceSets()

    mods {
        register("worldguardfabric") {
            sourceSet("main")
            sourceSet("client")
        }
    }

    runs.named("client").configure {
        runDirectory.set(file("run-client"))
        programArguments.addAll(
            "--username", "DevPlayer",
            "--uuid", "1-0-1-0-1",
            "--width", "2880",
            "--height", "1920"
        )
        if (quickPlayServer != null) {
            programArguments.addAll("--quickPlayMultiplayer", quickPlayServer)
        }
        if (wgDebugPermissions) {
            vmArgs("-Dworldguardfabric.debugPermissions=true")
        }
    }

    runs.named("server").configure {
        runDirectory.set(file("run-server"))
        if (wgDebugPermissions) {
            vmArgs("-Dworldguardfabric.debugPermissions=true")
        }
    }
}

sourceSets.named("main") {
    java.srcDir("src/clientsync/java")
}

sourceSets.named("client") {
    java.srcDir("src/clientsync/client/java")
}

repositories {
    mavenCentral()
    // squirrelid / prtree 只在 EngineHub 仓库发布。
    maven("https://repo.enginehub.org/libs-release/") {
        content {
            includeGroup("org.enginehub")
            includeGroup("com.sk89q")
            includeGroup("com.sk89q.lib")
            includeGroup("org.khelekore")
        }
    }
    maven("https://maven.enginehub.org/repo/") {
        content {
            includeGroup("org.enginehub")
            includeGroup("com.sk89q")
            includeGroup("com.sk89q.lib")
            includeGroup("org.khelekore")
        }
    }
}

// squirrelid 重定位：core 源码 import 的是 com.sk89q.worldguard.util.profile.*（上游 shade 后的包名），
// 而 Shadow 的重定位不作用于编译，因此先生成一个已重定位的 jar 当普通文件依赖。
val squirrelidRelocate: Configuration = configurations.create("squirrelidRelocate") { isTransitive = false }

val relocateSquirrelid = tasks.register<ShadowJar>("relocateSquirrelid") {
    description = "Relocates squirrelid into com.sk89q.worldguard.util.profile for compile and runtime use."
    group = "worldguard"
    configurations = listOf(squirrelidRelocate)
    archiveFileName.set("squirrelid-relocated.jar")
    destinationDirectory.set(layout.buildDirectory.dir("relocated"))
    relocate("org.enginehub.squirrelid", "com.sk89q.worldguard.util.profile")
    mergeServiceFiles()
    exclude("module-info.class", "META-INF/MANIFEST.MF", "META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
}

// 我们只用 Shadow 产出重定位后的 squirrelid；插件默认的 shadowJar 会把整条 MC 依赖打进去，这里禁用。
tasks.named<ShadowJar>("shadowJar") {
    isEnabled = false
}

dependencies {
    // To change the versions see the gradle.properties file
    minecraft("com.mojang:minecraft:${project.property("minecraft_version")}")
    implementation("net.fabricmc:fabric-loader:${project.property("loader_version")}")
    implementation("net.fabricmc:fabric-language-kotlin:${project.property("kotlin_loader_version")}")

    implementation("net.fabricmc.fabric-api:fabric-api:${project.property("fabric_version")}")

    // WorldEdit / 旧命令框架 / YAMLProcessor / coremc 平台类的来源。
    compileOnly(files(faweJar))

    // squirrelid（已重定位）+ 上游 core 需要但 FAWE 不提供的第三方库。
    implementation(files(relocateSquirrelid.flatMap { it.archiveFile }))
    compileOnly("com.google.code.findbugs:jsr305:3.0.2")
    compileOnly("org.jetbrains:annotations:24.1.0")

    implementation("org.khelekore:prtree:1.5.0")
    include("org.khelekore:prtree:1.5.0")
    implementation("org.yaml:snakeyaml:2.0")
    include("org.yaml:snakeyaml:2.0")
    implementation("org.flywaydb:flyway-core:3.0")
    include("org.flywaydb:flyway-core:3.0")

    // 默认数据库方言是 PostgreSQL，驱动必须随模组分发（服务端无法自行往 mod classpath 加驱动）。
    implementation("org.postgresql:postgresql:${property("postgresql_version")}")
    include("org.postgresql:postgresql:${property("postgresql_version")}")

    // squirrelid 的 ProfileCache 用 sqlite-jdbc 把 UUID 缓存落盘（config/worldguard/cache/profiles.sqlite）；
    // 驱动缺失时 core 只打一条英文警告并回落内存缓存，因此必须随模组分发。
    implementation("org.xerial:sqlite-jdbc:${property("sqlite_version")}")
    include("org.xerial:sqlite-jdbc:${property("sqlite_version")}")

    // squirrelid 的 HttpRequest 用 org.json.simple 解析 Mojang 响应，上游靠 Paper 提供，这里自行打包。
    implementation("com.googlecode.json-simple:json-simple:1.1.1")
    include("com.googlecode.json-simple:json-simple:1.1.1")

    add(squirrelidRelocate.name, "org.enginehub:squirrelid:0.3.2")
}

// 把 FAWE 与 mcpfabric 复制进两个开发运行目录的 mods（run* 已被 .gitignore 排除）。
val prepareRunMods = tasks.register("prepareRunMods") {
    group = "worldguard"
    description = "Copies the local FAWE and mcpfabric jars into run-client/mods and run-server/mods."
    doLast {
        val jars = buildList {
            if (faweJar.isFile) add(faweJar)
            mcpFabricJar?.let { add(it) }
        }
        if (jars.isEmpty()) {
            logger.warn("No dev mods to copy: FAWE jar and mcpfabric jar are both missing.")
        }
        listOf("run-client", "run-server").forEach { runDir ->
            val modsDir = layout.projectDirectory.dir("$runDir/mods").asFile
            modsDir.mkdirs()
            // 旧文件名的 FAWE 与当前 jar 是同一个模组，留在 mods 里会让加载器看到两份。
            modsDir.listFiles { file ->
                file.isFile && file.name.startsWith("fastasyncworldeditfabric-") && file.name != faweJar.name
            }?.forEach { stale ->
                if (!stale.delete()) {
                    logger.warn(
                        "Cannot remove stale FAWE jar $stale (file is locked, is a dev client/server still running?)."
                    )
                }
            }
            jars.forEach { jar ->
                val target = File(modsDir, jar.name)
                // 内容相同就跳过：开发服/客户端运行时仍持有旧 jar，删除会失败。
                if (target.isFile && target.length() == jar.length() && target.lastModified() == jar.lastModified()) {
                    return@forEach
                }
                // 上一次开发运行可能仍持有该 jar（Windows 文件锁）；保留旧副本并给出提示。
                if (target.exists() && !target.delete()) {
                    logger.warn(
                        "Cannot replace $target (file is locked, is a dev client/server still running?); " +
                            "keeping the existing copy."
                    )
                    return@forEach
                }
                jar.copyTo(target, overwrite = true)
            }
        }
    }
}

tasks.named("runClient") { dependsOn(prepareRunMods) }
tasks.named("runServer") { dependsOn(prepareRunMods) }

// 只在显式运行集成测试时加载测试模组。使用独立测试世界，不触碰开发服和客户端。
if (providers.gradleProperty("gameTests").isPresent) {
    fabricApi {
        configureTests {
            createSourceSet.set(true)
            modId.set("worldguardfabric_gametest")
            enableClientGameTests.set(false)
            clearRunDirectory.set(false)
        }
    }
    dependencies {
        add("gametestImplementation", files(faweJar))
    }
}

tasks.processResources {
    inputs.property("version", project.version)
    inputs.property("minecraft_version", project.property("minecraft_version"))
    inputs.property("loader_version", project.property("loader_version"))
    inputs.property("fawe_version", faweVersion)
    filteringCharset = "UTF-8"

    filesMatching("fabric.mod.json") {
        expand(
            "version" to project.version,
            "minecraft_version" to project.property("minecraft_version")!!,
            "loader_version" to project.property("loader_version")!!,
            "kotlin_loader_version" to project.property("kotlin_loader_version")!!,
            "fawe_version" to faweVersion
        )
    }
}

tasks.withType<JavaCompile>().configureEach {
    // ensure that the encoding is set to UTF-8, no matter what the system default is
    // this fixes some edge cases with special characters not displaying correctly
    // see http://yodaconditions.net/blog/fix-for-java-file-encoding-problems-with-gradle.html
    // If Javadoc is generated, this must be specified in that task too.
    options.encoding = "UTF-8"
    options.release.set(targetJavaVersion)
}

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions.jvmTarget.set(JvmTarget.fromTarget(targetJavaVersion.toString()))
}

// 编译前对照已知清单。清单以外的新未接线标志或配置键会使本次编译失败。
val checkWiring = tasks.register<Exec>("checkWiring") {
    group = "verification"
    description = "Fails the build when a new flag or config key is registered but does not participate in a judgment."
    workingDir = rootDir
    commandLine(
        "powershell",
        "-NoProfile",
        "-ExecutionPolicy", "Bypass",
        "-File",
        layout.projectDirectory.file("tools/wiring/check-wiring.ps1").asFile.absolutePath
    )
    val stamp = layout.buildDirectory.file("tmp/check-wiring.ok")
    inputs.files(fileTree(layout.projectDirectory.dir("src/main")) {
        include("**/*.java", "**/*.kt")
    })
    inputs.file(layout.projectDirectory.file("tools/wiring/check-wiring.ps1"))
    inputs.file(layout.projectDirectory.file("tools/wiring/wiring-inventory.tsv"))
    outputs.file(stamp)
    doLast {
        val marker = stamp.get().asFile
        marker.parentFile.mkdirs()
        marker.writeText("ok\n")
    }
}

tasks.withType<JavaCompile>().configureEach { dependsOn(checkWiring) }
tasks.withType<KotlinCompile>().configureEach { dependsOn(checkWiring) }

tasks.jar {
    from("LICENSE") {
        rename { "${it}_${project.base.archivesName.get()}" }
    }
    // 重定位后的 squirrelid 直接解包进主 jar，避免 dev 与生产环境的嵌套 jar 差异。
    from(relocateSquirrelid.map { zipTree(it.archiveFile) })
    exclude("META-INF/MANIFEST.MF", "META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
}

// configure the maven publication
publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            artifactId = project.property("archives_base_name") as String
            from(components["java"])
        }
    }

    // See https://docs.gradle.org/current/userguide/publishing_maven.html for information on how to set up publishing.
    repositories {
        // Add repositories to publish to here.
        // Notice: This block does NOT have the same function as the block in the top level.
        // The repositories here will be used for publishing your artifact, not for
        // retrieving dependencies.
    }
}
