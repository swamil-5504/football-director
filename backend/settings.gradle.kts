rootProject.name = "football-director"
dependencyResolutionManagement { repositories { mavenCentral() } }
include("game-domain", "tactical-engine", "match-engine", "analytics-engine", "world-engine", "sim-lab", "app")
