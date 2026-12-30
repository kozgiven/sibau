plugins { kotlin("jvm") version "2.1.0"; application }
repositories { mavenCentral() }
kotlin { jvmToolchain(17) }
sourceSets { main { kotlin.srcDir("../app/src/main/java/app/sibau/engine") } }
application { mainClass.set("TestKt") }
tasks.named<JavaExec>("run") { jvmArgs("-Xmx3g", "-Djava.library.path=" + (System.getenv("SIBAU_LIB") ?: ".")); workingDir = projectDir }
