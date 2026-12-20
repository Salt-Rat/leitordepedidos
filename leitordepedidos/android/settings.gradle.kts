pluginManagement { repositories { google(); maven { url = uri("https://repo1.maven.org/maven2") }; gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); maven { url = uri("https://repo1.maven.org/maven2") } } }
rootProject.name = "LeitorDePedidos"
include(":app")
