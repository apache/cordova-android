<!--
#
# Licensed to the Apache Software Foundation (ASF) under one
# or more contributor license agreements.  See the NOTICE file
# distributed with this work for additional information
# regarding copyright ownership.  The ASF licenses this file
# to you under the Apache License, Version 2.0 (the
# "License"); you may not use this file except in compliance
# with the License.  You may obtain a copy of the License at
#
#   http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing,
# software distributed under the License is distributed on an
# "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
# KIND, either express or implied.  See the License for the
# specific language governing permissions and limitations
# under the License.
#
-->

# Development

## Setup

1. Install the requirements defined in the [README.md](README.md#requirements)
2. Install npm dependencies.

    ```bash
    npm install
    ```

## Migrating plugins from Gradle 8 to 9

Check the [Cordova build defaults](framework/cdv-gradle-config-defaults.json)
for the Gradle, Android Gradle Plugin (AGP), Kotlin and Java settings of the
release you are targeting. After `cordova prepare android`, inspect
`platforms/android/cdv-gradle-config.json` for the values including app overrides.

Review Gradle scripts referenced by `plugin.xml`, `build-extras.gradle` and
custom settings scripts. Make changes in the plugin or app sources so they
survive platform regeneration.

### Gradle changes

| What to check | Migration |
| --- | --- |
| Gradle daemon JDK | Choose a JDK supported by both Gradle and AGP. The daemon JDK and the app's Java compilation target are separate settings. |
| Legacy Groovy XML imports | Import `groovy.xml.XmlParser` and `groovy.xml.XmlSlurper` explicitly. |
| `jcenter()` | Use `mavenCentral()` and verify that all artifacts are available there. Keep `google()` for Android dependencies. |
| Included projects | Check that plugin library directories exist, are writable and have valid paths in `settings.gradle`. |
| `Project.exec` and `Project.javaexec` | Register an `Exec` or `JavaExec` task, or inject `ExecOperations` in a custom task. |

See the [Gradle migration guide](https://docs.gradle.org/current/userguide/upgrading_major_version_9.html)
for other removed APIs and changes in Groovy closure resolution.

### Android Gradle Plugin changes

Regenerate the Android platform after updating Cordova so the app receives
the new Gradle scripts. Review any compatibility flags carried over from
older builds.

| Previous setting | Migration |
| --- | --- |
| `android.enableJetifier=true` | Replace legacy Support Library dependencies with AndroidX artifacts. Check transitive dependencies too. |
| `android.newDsl=false` | Migrate legacy variant callbacks to the public Android Components API. |
| `android.builtInKotlin=false` | Remove explicit applications of `kotlin-android` and migrate compiler settings to `kotlin.compilerOptions`. |

For example, replace `android.applicationVariants.all` with the following
callback. The public variant objects expose different properties, so review
the callback body as well.

```groovy
androidComponents.onVariants(androidComponents.selector().all()) { variant ->
    println variant.name
}
```

With built-in Kotlin, sources in `src/main/java` and `src/main/kotlin` compile
automatically. `GradlePluginKotlinEnabled` only controls the external Kotlin
plugin. Set it to `true` when testing Kotlin sources on AGP 8.
`GradlePluginKotlinVersion` requests a version subject to AGP dependency
constraints. Keep `AndroidKotlinJVMTarget` aligned with
`AndroidJavaTargetCompatibility` or omit it to inherit the Java target.

AGP 9 rejects `getDefaultProguardFile('proguard-android.txt')`.
Use `getDefaultProguardFile('proguard-android-optimize.txt')` and test a
minified release on a device. Check keep rules for classes loaded by name.

See the [AGP migration notes](https://developer.android.com/build/releases/agp-9-0-0-release-notes),
[built-in Kotlin migration guide](https://developer.android.com/build/migrate-to-built-in-kotlin)
and [AndroidX migration guide](https://developer.android.com/jetpack/androidx/migrate).

### Verify a plugin with both toolchains

Run `cordova build android` before importing `platforms/android` into Android Studio.
Cordova generates the wrapper and writes the selected JDK major version to
`gradle/gradle-daemon-jvm.properties` in the Android project. Rebuild after
changing JDKs. Cordova preserves custom daemon criteria and skips generation
when the project or user Gradle properties set `org.gradle.java.home`.

To compare with an earlier toolchain, open the build defaults at the
corresponding `cordova-android` release tag. In the test app's `config.xml`,
set `GradleVersion` to that release's `GRADLE_VERSION` and
`AndroidGradlePluginVersion` to its `AGP_VERSION`. Use the pair together.

Run the following commands with the overrides, then remove both preferences
and repeat. Compare the warnings and exercise plugin calls on a device with
both builds.

```sh
cordova build android -- --gradleArg=--warning-mode=all
cordova build android --release
```

## Using a Cloned Repo as a Shared Framework

By default, when you add a platform to a Cordova project, the platform files are copied directly into your Android project. However, during development, it can be easier to use a shared framework instead.

Using the `--link` option creates symbolic links to your cloned repository instead of copying the files. This allows you to make changes to the core platform files in Android Studio and have those changes automatically reflected in your cloned development repository (and vice versa).

To add a linked platform, run:

```bash
cordova platform add --link /path/to/cordova-android
```

## Unit Testing

Our projects include unit tests, which can be run with:

```bash
npm test
```

## Linting

During development, you should run the linter to ensure the code follows our coding standards:

```bash
npm run lint
```

> [!NOTE]
> Running `npm test` will also execute the linter before running the tests.

### Fixing Lint Issues

In many cases, lint warnings can be fixed automatically with:

```bash
npm run lint:fix
```

If an issue cannot be resolved automatically, it will require manual review and correction.

## Install Nightly Build

> [!WARNING]
> Nightly builds are generated daily from the `main` branch and are considered **unstable** and **untested**. They are **not for use in production applications** and are intended only for development and testing purposes.
>
> See [Apache Cordova - Nightly Builds](https://cordova.apache.org/contribute/nightly_builds.html) for more details.

You can install the nightly build with:

```bash
cordova platform add android@nightly
```

> [!NOTE]
> Due to recent changes to npm authentication tokens, nightly builds may occasionally stop publishing.

## Building from Source

1. **Clone the repository** locally.

2. **Change to the repository directory.**

3. **Install dependencies:**

    ```bash
    npm install
    ```

    Installs all production and development dependencies required for using and developing the package.

4. **Update sub-dependencies:**

    ```bash
    npm update
    ```

    Over time, `package-lock.json` can become stale and may trigger audit warnings. `npm update` refreshes dependencies within the pinned versions.

    Under normal circumstances, users install the published package from the npm registry, which does **not** include its own `package-lock.json`. Instead, npm resolves and installs the latest compatible dependency versions at install time, which may result in no audit warnings.

    Running `npm update` locally can provide a more accurate representation of current npm audit results for the project.

5. **Generate a tarball:**

    ```bash
    npm pack
    ```

    Creates a `.tgz` tarball file in the `.asf-release` directory. This tarball file can be installed in a Cordova project via:

    ```bash
    cordova platform add /path/to/package.tgz
    ```
