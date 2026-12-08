pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "Mindmetr Neuro"
include(":app")
include(":core:common")
include(":core:network")
include(":core:database")
include(":core:datastore")
include(":core:security")
include(":core:designsystem")
include(":core:model")
include(":core:testing")
include(":feature:onboarding")
include(":feature:authentication")
include(":feature:home")
include(":feature:modules")
include(":feature:lessons")
include(":feature:ect")
include(":feature:quiz")
include(":feature:flashcards")
include(":feature:bookmarks")
include(":feature:progress")
include(":feature:certificates")
include(":feature:search")
include(":feature:notifications")
include(":feature:telegram")
include(":feature:profile")
include(":feature:settings")
