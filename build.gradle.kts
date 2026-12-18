plugins { java }

group = "com.squacks"
version = "1.3.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.10-R0.1-SNAPSHOT")
}

java { toolchain.languageVersion.set(JavaLanguageVersion.of(21)) }

sourceSets {
    main {
        java {
            setSrcDirs(listOf("."))
            include("**/*.java")
        }
        resources {
            setSrcDirs(listOf("."))
            include("plugin.yml", "config.yml", "modes.yml", "bots.yml", "rewards.yml", "messages.yml")
        }
    }
}

tasks.withType<JavaCompile> { options.encoding = "UTF-8" }

tasks.jar { archiveFileName.set("SquackSPractice-1.3.0.jar") }
