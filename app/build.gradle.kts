plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.nivert.keyboard"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.nivert.keyboard"
        minSdk = 29
        targetSdk = 36
        versionCode = 100
        versionName = "1.11.1"
    }

    // Klucz podpisu wydań jest tylko w GitHub Secrets, nigdy w repo. CI zapisuje go do pliku
    // i podaje ścieżkę oraz hasło w zmiennych środowiskowych. Telefon przyjmie aktualizację
    // tylko z tym samym kluczem, więc nikt bez niego nie podmieni klawiatury.
    val keyFile = System.getenv("NIVERTYPE_KLUCZ_PLIK")
    val keyPass = System.getenv("NIVERTYPE_HASLO")
    val hasKey = !keyFile.isNullOrEmpty() && !keyPass.isNullOrEmpty()
    signingConfigs {
        if (hasKey) create("wydanie") {
            storeFile = file(keyFile!!)
            storeType = "pkcs12"
            storePassword = keyPass
            keyAlias = "klawiatura"
            keyPassword = keyPass
        }
    }

    buildTypes {
        // Wydanie: bez trybu debugowania (adb nie zajrzy do danych aplikacji).
        // Bez klucza (lokalnie) podpisujemy kluczem debug z komputera, takiego APK telefon nie przyjmie jako aktualizacji.
        getByName("release") {
            // Bez skracania kodu: każdy może porównać APK z tym repozytorium.
            isMinifyEnabled = false
            signingConfig = if (hasKey) signingConfigs.getByName("wydanie") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    // Błąd linta (np. brakujące tłumaczenie albo funkcja nowsza niż minSdk) zatrzymuje budowanie.
    lint {
        abortOnError = true
        warningsAsErrors = false
        checkDependencies = false
    }

    testOptions.unitTests {
        // Robolectric ma dostać prawdziwy manifest, motywy i pliki z assets.
        isIncludeAndroidResources = true
        all {
            it.maxHeapSize = "3g"
            it.maxParallelForks = 2
            // Robolectric zagląda do java.io, gdy testy zapisują obrazy.
            it.jvmArgs("--add-opens=java.base/java.io=ALL-UNNAMED")
        }
    }
}

// Celowo brak zewnętrznych bibliotek: mniej kodu, któremu trzeba ufać.

dependencies {
    // Tylko do testów na komputerze, nie trafia do APK.
    testImplementation("junit:junit:4.13.2")
    // Udaje Androida, żeby klikać po klawiaturze i ustawieniach bez telefonu.
    testImplementation("org.robolectric:robolectric:4.18.1")
}
