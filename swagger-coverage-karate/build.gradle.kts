plugins {
    java
    `java-library`
}

description = "Swagger Coverage Karate"

repositories {
    mavenCentral()
}

dependencies {
    api(project(":swagger-coverage-commons"))
    api(project(":swagger-coverage-commandline"))
    implementation("io.swagger:swagger-models")
    implementation("io.swagger.core.v3:swagger-models")
    implementation("io.karatelabs:karate-core")

    testImplementation("junit:junit")
    testImplementation("org.hamcrest:hamcrest")
    testImplementation("com.github.tomakehurst:wiremock")
}

tasks {
    test {
        workingDir(layout.buildDirectory.get().asFile)
    }
}