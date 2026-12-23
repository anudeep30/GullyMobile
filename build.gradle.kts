plugins {
    java
}

group = "com.gully.mobile"
version = "1.2.0"
description = "Gully Mobile: simulated 5G cell network (towers, phones, signal bars) for Paper"

repositories {
    // PaperMC's repo first: it hosts paper-api and also mirrors everything it depends on.
    maven("https://repo.papermc.io/repository/maven-public/")
    mavenCentral()
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.3.build.277-stable")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
    options.compilerArgs.addAll(listOf("-Xlint:all,-processing,-classfile", "-Werror"))
}

tasks.processResources {
    val props = mapOf("version" to project.version)
    inputs.properties(props)
    filteringCharset = "UTF-8"
    filesMatching("plugin.yml") {
        expand(props)
    }
}

tasks.jar {
    archiveBaseName.set("GullyMobile")
    // Reproducible output: same source + same JDK => byte-identical jar (checksums can be verified).
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}
