#!/bin/bash
# Temporary: answer version and compileSdk questions with evidence.
mkdir -p out
./gradlew --version > out/gradle-version.txt 2>&1
./gradlew buildEnvironment :app:buildEnvironment > out/buildenv.txt 2>&1
./gradlew :app:dependencies --configuration releaseRuntimeClasspath > out/deps.txt 2>&1
./gradlew :app:assembleDebug :app:assembleRelease :app:lintDebug :app:compileDebugAndroidTestKotlin --rerun-tasks --warning-mode all > out/build.log 2>&1; echo "build exit $?" > out/summary.txt
cp app/build/reports/lint-results-debug.xml out/ 2>/dev/null
cp -r app/schemas out/schemas
cp gradle/wrapper/gradle-wrapper.jar /tmp/w.jar; echo "wrapper jar $(sha256sum /tmp/w.jar | cut -d' ' -f1)" >> out/summary.txt
echo "official      $(curl -sL https://services.gradle.org/distributions/gradle-9.6.0-wrapper.jar.sha256)" >> out/summary.txt
sed -i 's/compileSdk = 37/compileSdk = 36/' app/build.gradle.kts
./gradlew :app:assembleDebug > out/compilesdk36.log 2>&1; echo "compileSdk36 exit $?" >> out/summary.txt
git checkout -q app/build.gradle.kts
