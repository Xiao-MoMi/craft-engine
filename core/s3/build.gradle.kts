dependencies {
    compileOnly(libs.aws.s3)
    compileOnly(libs.aws.netty.nio.client)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

configurations.testRuntimeOnly {
    extendsFrom(configurations.compileOnly.get())
}

tasks.test {
    useJUnitPlatform()
}
