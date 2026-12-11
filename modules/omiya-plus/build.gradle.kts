import org.gradle.jvm.tasks.Jar


plugins {
	id("java-library")
	id("railx.neoforged.moddev.asDeps")
}

val modId = "railxomiyaplus"
version = "1.0.16-astra0925.61"
val officialRailx = rootProject.file(providers.gradleProperty("railxOfficialJar").orElse("libs/railx-0.2.0-build.18.jar").get())

base {
	archivesName = "RailxOmiyaPlus"
}

neoForge {
	enable {}

	mods {
		register(modId) {
			sourceSet(sourceSets.main.get())
		}
	}
}

dependencies {
	// Compile and test against the release used by players.
	implementation(projects.minecraft)
	compileOnly(files(officialRailx))
	compileOnly("org.jetbrains.kotlin:kotlin-stdlib:2.3.0-Beta2")
	compileOnly("io.github.llamalad7:mixinextras-neoforge:0.5.3")
	compileOnly("com.tterrag.registrate:Registrate:MC1.21-1.3.0+67")

	implementation("com.simibubi.create:create-1.21.1:6.0.10-280") {
		isTransitive = false
	}
	implementation("dev.engine-room.flywheel:flywheel-neoforge-1.21.1:1.0.6")
	implementation("net.createmod.ponder:ponder-neoforge:1.0.82+mc1.21.1")
	compileOnly("maven.modrinth:copycats:3.0.7+mc.1.21.1-neoforge")
	compileOnly("maven.modrinth:create-steam-n-rails-1.21.1:0.3.0-alpha.2+neoforge-mc1.21.1") { isTransitive = false }
	testImplementation(files(officialRailx))
	testRuntimeOnly("org.jetbrains.kotlin:kotlin-stdlib:2.3.0-Beta2")
	testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
	testRuntimeOnly("maven.modrinth:create-steam-n-rails-1.21.1:0.3.0-alpha.2+neoforge-mc1.21.1") { isTransitive = false }
}

tasks.withType<JavaCompile>().configureEach {
	options.encoding = "UTF-8"
}

tasks.processResources {
    from("models/station") {
        include("*.bbmodel")
        into("assets/railxomiyaplus/station")
    }
}

tasks.test {
	useJUnitPlatform()
	systemProperty("railx.officialJar", officialRailx.absolutePath)
	providers.gradleProperty("omiyaRuntimeMods").orNull?.let { systemProperty("omiya.runtimeMods", it) }
	providers.gradleProperty("omiyaPhPack").orNull?.let { systemProperty("omiya.phPack", it) }
	providers.gradleProperty("omiyaSimurailJar").orNull?.let { systemProperty("omiya.simurailJar", it) }
}

tasks.named<Jar>("jar") {
	exclude("com/omiyaplus/railx/research/**")
	archiveVersion = project.version.toString()
	manifest.attributes["Implementation-Version"] = project.version.toString()
}
