import org.springframework.boot.gradle.tasks.run.BootRun

plugins {
    java
    id("org.springframework.boot") version "4.2.0"
}

group = "com.example"
version = "0.0.1-SNAPSHOT"
description = "In-memory Apache Lucene n-gram fuzzy search with Spring Boot 4 and Spring Batch"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(platform("org.springframework.boot:spring-boot-dependencies:4.2.0"))

    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-batch")

    implementation("org.apache.lucene:lucene-core:10.6.0")
    implementation("org.apache.lucene:lucene-analysis-common:10.6.0")
    implementation("org.apache.lucene:lucene-highlighter:10.6.0")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:deprecation", "-Xlint:unchecked"))
}

tasks.named<Test>("test") {
    useJUnitPlatform()
}

tasks.named<BootRun>("bootRun") {
    // jdk.incubator.vector включает векторизованное чтение postings в Lucene 10
    jvmArgs("-Xmx1g", "-XX:+UseG1GC", "--add-modules", "jdk.incubator.vector")
}
