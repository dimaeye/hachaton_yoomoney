import org.gradle.api.initialization.resolve.RepositoriesMode

dependencyResolutionManagement {
	repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
	repositories {
		mavenCentral()
	}
}

rootProject.name = "hackathon_yoomoney"
include(":payment-gateway-agent")
