import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.ZipOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val playerMedia3Version = "1.8.0"
val useMavenCentralMirror = providers.gradleProperty("useMavenCentralMirror").orNull == "true"
val includePerformanceTests = providers.gradleProperty("includePerformanceTests").orNull == "true"
val profileAbi = providers.gradleProperty("profileAbi").orElse("x86_64").get()
require(profileAbi in setOf("x86_64", "arm64-v8a", "armeabi-v7a"))

/** Disable native mpv event logs that could contain authenticated stream URLs. */
@org.gradle.api.tasks.CacheableTask
abstract class PrepareLauncherMpv : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val upstream: org.gradle.api.file.RegularFileProperty
    @get:OutputFile abstract val output: org.gradle.api.file.RegularFileProperty

    @TaskAction fun prepare() {
        val source = upstream.get().asFile
        require(MessageDigest.getInstance("SHA-256").digest(source.readBytes())
            .joinToString("") { "%02x".format(it) } ==
            "4436e94ed57bf67406c5442569ac513a0e3efc1bb99b71260d7b33d780be8044") {
            "Unexpected Launcher libmpv AAR. Review its ABI and native logging before upgrading."
        }
        val target = output.get().asFile
        target.parentFile.mkdirs()
        val format = "[%s:%s] %s".toByteArray()
        ZipFile(source).use { input ->
            ZipOutputStream(target.outputStream()).use { out ->
                input.entries().asSequence().forEach { entry ->
                    val bytes = input.getInputStream(entry).use { it.readBytes() }
                    if (entry.name.endsWith("/libplayer.so")) {
                        var matches = 0
                        for (i in 0 until (bytes.size - format.size)) {
                            if (bytes[i] == format[0] && bytes[i + format.size] == 0.toByte() &&
                                format.indices.all { offset -> bytes[i + offset] == format[offset] }) {
                                bytes[i + format.size - 2] = '*'.code.toByte()
                                bytes[i + format.size - 1] = '*'.code.toByte()
                                matches++
                            }
                        }
                        require(matches == 1) { "Unexpected native log format in ${entry.name}" }
                    }
                    out.putNextEntry(ZipEntry(entry.name).apply { time = 0L })
                    out.write(bytes)
                    out.closeEntry()
                }
            }
        }
    }
}

val launcherMpvUpstream by configurations.creating { isCanBeConsumed = false; isTransitive = false }
val prepareLauncherMpv by tasks.registering(PrepareLauncherMpv::class) {
    upstream.set(layout.file(provider { launcherMpvUpstream.singleFile }))
    output.set(layout.buildDirectory.file("launcher-mpv/mpv-android-lib-0.2.2.aar"))
}
val verifyLauncherPlayback by tasks.registering {
    val checksums = layout.projectDirectory.file("libs/checksums.sha256")
    inputs.file(checksums)
    inputs.files(fileTree("libs") { include("*.aar") }, fileTree("native/libdovi"))
    doLast {
        val declared = checksums.asFile.readLines().associate { line ->
            val (sha, path) = line.split("  ", limit = 2)
            path to sha
        }
        require(declared.keys == inputs.files.files.filter { it != checksums.asFile && it.isFile }
            .map { it.relativeTo(projectDir).invariantSeparatorsPath }.toSet()) {
            "Playback artifact inventory changed. Review and update the checksums."
        }
        for ((path, sha) in declared) {
            val bytes = file(path).readBytes()
            require(MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) } == sha) {
                "Playback artifact checksum mismatch: $path"
            }
        }
    }
}
tasks.named("preBuild") { dependsOn(verifyLauncherPlayback) }

/** Android has no java.rmi. Preserve RPC parsing failures through Ember's IOException
 * subtype, retaining both upstream constructor signatures and all protocol bytecode.
 */
@org.gradle.api.tasks.CacheableTask
abstract class PrepareSmbRpc : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val upstream: org.gradle.api.file.RegularFileProperty
    @get:OutputFile abstract val output: org.gradle.api.file.RegularFileProperty
    private fun androidClass(bytes:ByteArray):ByteArray {
        val result=ByteArrayOutputStream()
        DataInputStream(bytes.inputStream()).use {input->DataOutputStream(result).use {out->
            val magic=input.readInt();require(magic==0xCAFEBABE.toInt());out.writeInt(magic)
            out.writeShort(input.readUnsignedShort());out.writeShort(input.readUnsignedShort())
            val count=input.readUnsignedShort();out.writeShort(count)
            var slot=1
            while(slot<count) {
                val tag=input.readUnsignedByte();out.writeByte(tag)
                if(tag==1) {
                    val data=ByteArray(input.readUnsignedShort());input.readFully(data)
                    val value=String(data,Charsets.UTF_8)
                    val names=listOf("java/rmi/UnmarshalException","java/rmi/MarshalException")
                    require("java/rmi/" !in value || names.any {it in value}) {"Unexpected desktop RMI dependency"}
                    val patched=if(names.any {it in value})names.fold(value) {text,from->text.replace(from,"app/ember/tv/player/RpcParseException")}.toByteArray(Charsets.UTF_8) else data
                    out.writeShort(patched.size);out.write(patched)
                } else {
                    val size=when(tag) {3,4,9,10,11,12,17,18->4;5,6->8;7,8,16,19,20->2;15->3;else->error("Unknown class constant tag $tag")}
                    val data=ByteArray(size);input.readFully(data);out.write(data)
                    if(tag==5 || tag==6)slot++
                }
                slot++
            }
            input.copyTo(out)
        }}
        return result.toByteArray()
    }
    @TaskAction fun prepare() {
        val original=upstream.get().asFile
        val sha=MessageDigest.getInstance("SHA-256").digest(original.readBytes()).joinToString(""){"%02x".format(it)}
        require(sha=="ea3f970d4b6f5bedbca843551b9c4fe250de34942aa02e02a7f957a402f5cbb8") {"Unexpected SMB RPC artifact; review before upgrading."}
        val target=output.get().asFile;target.parentFile.mkdirs()
        ZipFile(original).use {source->ZipOutputStream(target.outputStream()).use {zip->
            source.entries().asSequence().forEach {entry->
                val data=source.getInputStream(entry).use {it.readBytes()}
                zip.putNextEntry(ZipEntry(entry.name).apply {time=0L})
                zip.write(if(entry.name.endsWith(".class"))androidClass(data) else data);zip.closeEntry()
            }
        }}
    }
}
val smbRpcUpstream by configurations.creating {isCanBeConsumed=false;isTransitive=false}
val prepareSmbRpc by tasks.registering(PrepareSmbRpc::class) {
    upstream.set(layout.file(provider {smbRpcUpstream.singleFile}))
    output.set(layout.buildDirectory.file("android-smb-rpc/dcerpc-0.12.13.jar"))
}

// MPEG-H is a standalone, statically linked decoder; APK support remains ARM-only.
val verifyMpeghNative by tasks.registering {
    inputs.dir(layout.projectDirectory.dir("native/mpegh"))
    inputs.files(fileTree("src/main/jniLibs") { include("**/libmpeghJNI.so") })
    inputs.property("playerMedia3Version", playerMedia3Version)
    doLast {
        val hashes = Properties().apply { file("native/mpegh/checksums.properties").inputStream().use { load(it) } }
        val adapterVersion = hashes.getProperty("media3.version")
        require(adapterVersion == playerMedia3Version) {
            "MPEG-H JNI was built for Media3 ${adapterVersion ?: "unknown"}, but the app uses $playerMedia3Version. " +
                "Follow app/native/mpegh/README.md to update the adapter before changing Media3."
        }
        val expected = mapOf("arm64-v8a" to 183, "armeabi-v7a" to 40)
        val files = fileTree("src/main/jniLibs") { include("**/libmpeghJNI.so") }.files
        require(files.map { it.parentFile.name }.toSet() == expected.keys) { "MPEG-H must contain exactly the supported ARM ABIs" }
        for (library in files) {
            val abi = library.parentFile.name
            val bytes = library.readBytes()
            val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            require(sha == hashes.getProperty("$abi.sha256")) { "MPEG-H checksum mismatch: $abi" }
            require(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getShort(18).toInt() == expected[abi]) { "MPEG-H CPU mismatch: $abi" }
        }
        val source = file("native/mpegh/source/mpeghdec-r3.0.2.tar.gz").readBytes()
        require(MessageDigest.getInstance("SHA-256").digest(source).joinToString("") { "%02x".format(it) } == hashes.getProperty("source.sha256")) { "MPEG-H source checksum mismatch" }
    }
}
tasks.named("preBuild") { dependsOn(verifyMpeghNative) }

val verifyIamfNative by tasks.registering {
    inputs.dir(layout.projectDirectory.dir("native/iamf"))
    inputs.files(fileTree("src/main/jniLibs") { include("**/libiamfJNI.so") })
    inputs.property("playerMedia3Version", playerMedia3Version)
    doLast {
        val hashes = Properties().apply {file("native/iamf/checksums.properties").inputStream().use {load(it)}}
        val adapterVersion = hashes.getProperty("media3.version")
        require(adapterVersion == playerMedia3Version) {
            "IAMF JNI was built for Media3 ${adapterVersion ?: "unknown"}, but the app uses $playerMedia3Version. " +
                "Follow app/native/iamf/README.md to update the adapter before changing Media3."
        }
        val expected = mapOf("arm64-v8a" to 183, "armeabi-v7a" to 40)
        val files = fileTree("src/main/jniLibs") {include("**/libiamfJNI.so")}.files
        require(files.map {it.parentFile.name}.toSet() == expected.keys) {"IAMF must contain exactly the supported ARM ABIs"}
        files.forEach {library ->
            val bytes = library.readBytes()
            val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {"%02x".format(it)}
            require(sha == hashes.getProperty("${library.parentFile.name}.sha256")) {"IAMF checksum mismatch"}
            require(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getShort(18).toInt() == expected[library.parentFile.name]) {"IAMF CPU mismatch"}
        }
    }
}
tasks.named("preBuild") {dependsOn(verifyIamfNative)}

val verifyHdrSurface by tasks.registering {
    inputs.dir(layout.projectDirectory.dir("native/hdr-surface"))
    inputs.files(fileTree("src/main/jniLibs"){include("**/libember_surface.so")})
    doLast {
        val hashes=Properties().apply {file("native/hdr-surface/checksums.properties").inputStream().use {load(it)}}
        fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
        require(digest(file("native/hdr-surface/hdr_surface.c").readBytes())==hashes.getProperty("source.sha256"))
        val expected=mapOf("arm64-v8a" to 183,"armeabi-v7a" to 40)
        val libraries=fileTree("src/main/jniLibs"){include("**/libember_surface.so")}.files
        require(libraries.map {it.parentFile.name}.toSet()==expected.keys)
        libraries.forEach {f->val b=f.readBytes();require(digest(b)==hashes.getProperty("${f.parentFile.name}.sha256"));require(ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).getShort(18).toInt()==expected[f.parentFile.name])}
    }
}
tasks.named("preBuild"){dependsOn(verifyHdrSurface)}

android {
    namespace = "app.ember.tv"
    ndkVersion = "29.0.14206865"
    externalNativeBuild { cmake {
        path = file("src/main/cpp/CMakeLists.txt")
        version = "3.22.1"
    } }
    packaging { jniLibs { pickFirsts += "lib/*/libc++_shared.so" } }
    compileSdk = 37
    val githubUpdater = providers.gradleProperty("githubUpdater").orNull == "true"
    val testBuild = providers.gradleProperty("playerTestBuild").orNull?.let {
        require(githubUpdater) { "Test builds must include the GitHub updater." }
        requireNotNull(it.toIntOrNull()?.takeIf { number -> number in 1..99_999 }) { "Invalid Actions build number." }
    }
    if (githubUpdater) sourceSets.getByName("release").apply {
        manifest.srcFile("src/githubUpdater/AndroidManifest.xml")
        res.srcDir("src/githubUpdater/res")
    }
    defaultConfig {
        buildConfigField("boolean", "GITHUB_UPDATER", "false")
        applicationId = "app.ember.player"
        externalNativeBuild {
            cmake {
                arguments("-DDOVI_ENABLE_LIBDOVI=ON", "-DDOVI_LIBDOVI_PREBUILT_ROOT=${file("native/libdovi").invariantSeparatorsPath}")
            }
        }
        minSdk = 29
        targetSdk = 36
        // Reserve the preceding 99,999 codes for test builds targeting this stable version.
        versionCode = 100300000
        versionName = "1.0.3"
        if (testBuild != null) {
            val stableCode = checkNotNull(versionCode)
            require(stableCode >= 200_000 && stableCode % 100_000 == 0) {
                "The stable version code must reserve a complete test build range."
            }
            versionCode = stableCode - 100_000 + testBuild
            versionName = "$versionName-test.$testBuild"
        }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += if (includePerformanceTests) listOf(profileAbi) else listOf("arm64-v8a", "armeabi-v7a") }
    }
    val releaseKeystore = System.getenv("EMBER_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storeType = "PKCS12"
                storePassword = requireNotNull(System.getenv("EMBER_KEYSTORE_PASSWORD"))
                keyAlias = requireNotNull(System.getenv("EMBER_KEY_ALIAS"))
                keyPassword = requireNotNull(System.getenv("EMBER_KEY_PASSWORD"))
            }
        }
    }
    androidResources { generateLocaleConfig = true }
    buildTypes {
        debug { isPseudoLocalesEnabled = true; applicationIdSuffix = ".debug"; versionNameSuffix = "-debug" }
        release {
            buildConfigField("boolean", "GITHUB_UPDATER", githubUpdater.toString())
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    if (includePerformanceTests) {
        buildTypes.create("benchmark") {
            initWith(buildTypes.getByName("release"))
            applicationIdSuffix = ".benchmark"
            signingConfig = signingConfigs.getByName("debug")
            isDebuggable = false
            isProfileable = true
            isMinifyEnabled = false
            isShrinkResources = false
            matchingFallbacks += listOf("release")
        }
    }
    splits {
        abi {
            isEnable = providers.gradleProperty("splitApks").orNull == "true"
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = true
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true; buildConfig = true }
    lint { abortOnError = true; disable += setOf("MissingTranslation"); lintConfig = file("lint.xml") }
    testOptions {
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.url", if (useMavenCentralMirror) "https://gcp.mirrors.maven.org/maven2" else "https://repo.maven.apache.org/maven2")
            it.testLogging.exceptionFormat=org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

configurations.configureEach {
    for (module in listOf("media3-common", "media3-datasource", "media3-datasource-okhttp",
        "media3-exoplayer", "media3-exoplayer-hls", "media3-extractor")) {
        exclude(group = "androidx.media3", module = module)
    }
}

dependencies {
    launcherMpvUpstream("io.github.abdallahmehiz:mpv-android-lib-android:0.2.2")
    implementation(files(prepareLauncherMpv.flatMap { it.output }))
    implementation("org.jetbrains.kotlinx:atomicfu-jvm:0.27.0")
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")

    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.tv:tv-material:1.1.0")
    // Google's Material icons for the Settings pages (only the icons used stay in release builds; R8 drops the rest).
    // Compose 1.12's BOM no longer lists the icon libraries, so the last release is named here.
    implementation("androidx.compose.material:material-icons-extended:1.7.8")

    // Launcher’s Media3 fork supplies the core modules and native decoders.
    implementation(fileTree("libs") { include("*.aar") })
    implementation("androidx.media3:media3-effect:$playerMedia3Version")
    implementation("androidx.media3:media3-container:$playerMedia3Version")
    implementation("androidx.media3:media3-database:$playerMedia3Version")
    implementation("androidx.media3:media3-decoder:$playerMedia3Version")
    implementation("com.google.guava:guava:33.3.1-android")
    implementation("androidx.media3:media3-exoplayer-dash:$playerMedia3Version")
    implementation("androidx.media3:media3-exoplayer-rtsp:$playerMedia3Version")
    implementation("androidx.media3:media3-exoplayer-smoothstreaming:$playerMedia3Version")
    implementation("androidx.media3:media3-ui:$playerMedia3Version")
    implementation("androidx.media3:media3-session:$playerMedia3Version")
    implementation("androidx.media3:media3-transformer:$playerMedia3Version")
    implementation("net.zetetic:sqlcipher-android:4.20.0")
    implementation("androidx.sqlite:sqlite:2.7.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil:2.7.0") // ImageView loading for the screensaver
    implementation("io.coil-kt:coil-gif:2.7.0") // animated collection covers
    implementation("io.coil-kt:coil-svg:2.7.0") // addon logos (many manifests link an SVG)
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    // Authenticated network file access; passwords stay in the existing Keystore-backed store.
    implementation("com.hierynomus:smbj:0.15.0")
    smbRpcUpstream("com.rapid7.client:dcerpc:0.12.13")
    implementation(files(prepareSmbRpc.flatMap {it.output}))
    implementation("commons-io:commons-io:2.22.0")
    implementation("org.apache.commons:commons-lang3:3.22.0")
    implementation("com.github.mwiede:jsch:2.28.8")
    implementation("commons-net:commons-net:3.13.0")
    implementation("me.jahnen.libaums:core:0.10.0")
    implementation("com.google.android.gms:play-services-cast-framework:23.0.0")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.fragment:fragment:1.9.1")

    testImplementation("androidx.sqlite:sqlite-framework:2.7.1")
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestUtil("androidx.test:orchestrator:1.6.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Export only the runtime JARs needed by the release crypto smoke check.
tasks.register("writeNetworkCryptoClasspath") {
    val runtime = configurations.named("releaseRuntimeClasspath")
    val target = layout.buildDirectory.file("network-crypto-classpath.txt")
    inputs.files(runtime)
    outputs.file(target)
    doLast {
        val names = listOf("jsch-", "smbj-", "bcprov-", "slf4j-api-", "jzlib-", "jbcrypt-")
        val jars = runtime.get().files.filter { it.extension == "jar" && names.any(it.name::startsWith) }
        val r8 = File(Class.forName("com.android.tools.r8.R8").protectionDomain.codeSource.location.toURI())
        target.get().asFile.apply { parentFile.mkdirs(); writeText((listOf(r8) + jars).joinToString("\n") { it.absolutePath }) }
    }
}

// The profiling variant can have a different ABI and includes synthetic library fixtures.
gradle.taskGraph.whenReady {
    if (includePerformanceTests && allTasks.any {
            it.project == project && it.name in setOf("packageRelease", "bundleRelease", "assembleRelease")
        }) {
        error("Build production releases without -PincludePerformanceTests=true.")
    }
}
