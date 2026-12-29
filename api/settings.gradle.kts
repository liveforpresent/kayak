rootProject.name = "kayak-api"

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
    }
}

include("common", "member", "place", "booking", "bootstrap")
