// Shared by the companion Android app (../android) and the phone's Setup app (../../Setup):
// pure Kotlin/JVM, so the whole transfer can be tested without a phone.
plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

dependencies {
    // Part of Android itself; only compiled against here.
    compileOnly("org.json:json:20240303")
    testImplementation("org.json:json:20240303")
    testImplementation("junit:junit:4.13.2")
}

// A real receiver on the computer, used by CI to test the iPhone app on the simulator:
//   ./gradlew :protocol:devReceiver --args="<port> <code> <out-dir>"
tasks.register<JavaExec>("devReceiver") {
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.future.transfer.protocol.DevReceiverKt")
}
