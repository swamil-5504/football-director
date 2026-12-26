plugins { application }
dependencies { implementation(project(":analytics-engine"))
    implementation(project(":world-engine")) }
application { mainClass = providers.gradleProperty("mainClass").getOrElse("director.lab.SimLab") }
