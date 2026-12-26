plugins { application }
dependencies { implementation(project(":analytics-engine"))
    implementation(project(":world-engine")); implementation(project(":world-engine")) }
application { mainClass = "director.lab.SimLab" }
