import java.io.File
import com.resentclient.oss.eaglercraft.build.impl.wasm
import org.teavm.gradle.api.OptimizationLevel
import org.teavm.gradle.api.WasmDebugInfoLocation
import org.teavm.gradle.api.WasmDebugInfoLevel

buildscript {
	dependencies {
		classpath(fileTree(project.file("libs")) { include("*.jar"); exclude("*-sources.jar", "*-javadoc.jar") })
	}
}

plugins {
	id("java")
	id("com.resentclient.oss.eaglercraft.build") version "0.0.0"
}

apply(plugin = "org.teavm")

configurations.all {
	exclude(group = "org.teavm")
}

java {
	sourceCompatibility = JavaVersion.VERSION_17
	targetCompatibility = JavaVersion.VERSION_17
}

val flatRepoDir = layout.buildDirectory.dir("local-teavm-jars").get().asFile
flatRepoDir.mkdirs()

val jarAliases = mapOf(
	"tools-core.jar" to "teavm-tooling-0.12.1-EAGLER-R3.jar",
	"teavm-core.jar" to "teavm-core-0.12.1-EAGLER-R3.jar",
	"classlib-0.12.1-EAGLER-R3.jar" to "teavm-classlib-0.12.1-EAGLER-R3.jar",
	"interop-core.jar" to "teavm-interop-0.12.1-EAGLER-R3.jar",
	"jso-core.jar" to "teavm-jso-0.12.1-EAGLER-R3.jar",
	"apis-0.12.1-EAGLER-R3.jar" to "teavm-jso-apis-0.12.1-EAGLER-R3.jar",
	"impl-0.12.1-EAGLER-R3.jar" to "teavm-jso-impl-0.12.1-EAGLER-R3.jar",
	"platform-0.12.1-EAGLER-R3.jar" to "teavm-platform-0.12.1-EAGLER-R3.jar",
	"hppc-0.12.1-EAGLER-R3.jar" to "teavm-hppc-0.12.1-EAGLER-R3.jar",
	"rhino-0.12.1-EAGLER-R3.jar" to "teavm-rhino-0.12.1-EAGLER-R3.jar",
	"deobfuscator-wasm-gc-0.12.1-EAGLER-R3.jar" to "teavm-deobfuscator-wasm-gc-0.12.1-EAGLER-R3.jar",
	"asm-0.12.1-EAGLER-R3.jar" to "teavm-asm-0.12.1-EAGLER-R3.jar",
	"asm-analysis-0.12.1-EAGLER-R3.jar" to "teavm-asm-analysis-0.12.1-EAGLER-R3.jar",
	"asm-commons-0.12.1-EAGLER-R3.jar" to "teavm-asm-commons-0.12.1-EAGLER-R3.jar",
	"asm-tree-0.12.1-EAGLER-R3.jar" to "teavm-asm-tree-0.12.1-EAGLER-R3.jar",
	"asm-util-0.12.1-EAGLER-R3.jar" to "teavm-asm-util-0.12.1-EAGLER-R3.jar",
	"commons-io-0.12.1-EAGLER-R3.jar" to "teavm-commons-io-0.12.1-EAGLER-R3.jar"
)

jarAliases.forEach { (srcName, dstName) ->
	val srcFile = project.file("libs/$srcName")
	if (srcFile.exists()) {
		srcFile.copyTo(File(flatRepoDir, dstName), overwrite = true)
	}
}

repositories {
	flatDir {
		dirs(flatRepoDir)
	}
	mavenCentral()
}

sourceSets {
	named("main") {
		java.srcDirs(
			"../src/main/java",
			"../src/wasm-simd-teavm/java",
		)
		resources.srcDirs(
			"../src/teavm/resources"
		)
	}
}

val localTeaVMJars = fileTree(project.file("libs")) {
	include("*.jar")
	exclude("*-sources.jar", "*-javadoc.jar")
}

dependencies {
	add("teavm", localTeaVMJars)
	add("teavm", "com.jcraft:jzlib:1.1.3")
	implementation(localTeaVMJars)
	implementation("com.jcraft:jzlib:1.1.3")
	implementation(libs.jorbis)
	implementation(libs.bundles.common)
}

val wasmFolder = "javascript"
val wasmOutputFileName = "classes.wasm"

configure<org.teavm.gradle.api.TeaVMExtension> {
	wasmGC {
		targetFileName = "../" + wasmOutputFileName
		optimization = OptimizationLevel.AGGRESSIVE
		outOfProcess = false
		fastGlobalAnalysis = false
		processMemory = 512
		mainClass = "net.lax1dude.eaglercraft.internal.wasm_gc_teavm.MainClass"
		outputDir = file(wasmFolder)
		properties = mapOf("java.util.TimeZone.autodetect" to "true")
		debugInformation = true
		debugInfoLocation = WasmDebugInfoLocation.EXTERNAL
		debugInfoLevel = WasmDebugInfoLevel.DEOBFUSCATION
		minDirectBuffersSize = 32
		maxDirectBuffersSize = 512
		disassembly = true
	}
}

tasks.withType<JavaCompile> {
	options.encoding = "UTF-8"
}

eaglercraftBuild {
	suites {
		wasm("main") {
			val srcFolder = "../src/wasm-simd-teavm/js"

			closureCompiler = file("buildtools/closure-compiler.jar")
			closureMainClass = "com.google.javascript.jscomp.CommandLineRunner"
			closureInputFiles = files(
				"$srcFolder/externs.js",
				"$srcFolder/eagruntime_util.js",
				"$srcFolder/eagruntime_main.js",
				"$srcFolder/platformApplication.js",
				"$srcFolder/platformAssets.js",
				"$srcFolder/platformAudio.js",
				"$srcFolder/platformFilesystem.js",
				"$srcFolder/platformInput.js",
				"$srcFolder/platformNetworking.js",
				"$srcFolder/platformOpenGL.js",
				"$srcFolder/platformRuntime.js",
				"$srcFolder/platformScreenRecord.js",
				"$srcFolder/platformVoiceClient.js",
				"$srcFolder/platformWebRTC.js",
				"$srcFolder/platformWebView.js",
				"$srcFolder/clientPlatformSingleplayer.js",
				"$srcFolder/serverPlatformSingleplayer.js",
				"$srcFolder/WASMGCBufferAllocator.js",
				"$srcFolder/fix-webm-duration.js",
				"$srcFolder/teavm_runtime.js",
				"$srcFolder/eagruntime_entrypoint.js"
			)
			runtimeOutput = file("javascript/eagruntime.js")

			epwSource = file("$wasmFolder/epw_src.txt")
			epwMeta = file("$wasmFolder/epw_meta.txt")
			epwSearchDirectory = file(wasmFolder)
			clientBundleOutputDir = file("javascript_dist")
		}.apply {
			epkSources = file("../desktopRuntime/resources")
			epkOutput = file("javascript/assets.epk")

			languageMetadataInput = file("../target_teavm_javascript/javascript/lang")
			languageEpkOutput = file("javascript/lang.tmp.epk")

			sourceGeneratorTaskName = "generateWasmGC"
		}
	}
}