"""Tarkistaa Gradle-välimuistissa olevien AAR-kirjastojen minSdk-versiot."""
import glob
import os
import re
import zipfile

CACHE = os.path.expanduser("~/.gradle/caches/modules-2/files-2.1")

PATTERNS = [
    "org.jetbrains.kotlin/kotlin-stdlib/2.0.21/**/*.aar",
    "org.jetbrains.kotlinx/kotlinx-coroutines-android/1.9.0/**/*.aar",
    "org.jetbrains.kotlinx/kotlinx-serialization-json-jvm/1.7.3/**/*.jar",
    "androidx.appcompat/appcompat/1.7.0/**/*.aar",
    "androidx.core/core/1.15.0/**/*.aar",
    "androidx.datastore/datastore-preferences/1.1.1/**/*.aar",
    "androidx.lifecycle/lifecycle-viewmodel/2.8.7/**/*.aar",
]

for pattern in PATTERNS:
    matches = glob.glob(os.path.join(CACHE, pattern), recursive=True)
    if not matches:
        print(pattern, "ei loytynyt")
        continue
    for path in matches:
        try:
            archive = zipfile.ZipFile(path)
            if path.endswith(".aar"):
                manifest = archive.read("AndroidManifest.xml").decode("utf-8", "replace")
                found = re.findall(r'android:minSdkVersion="([^"]*)"', manifest)
                print(os.path.basename(path), "minSdk:", found[:2])
            else:
                print(os.path.basename(path), "JAR (ei manifestia)")
        except Exception as error:  # noqa: BLE001
            print(os.path.basename(path), "virhe:", error)
