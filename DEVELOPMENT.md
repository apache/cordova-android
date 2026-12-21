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

Cordova now generates projects with Gradle 9.7.1 and Android Gradle Plugin
(AGP) 9.5.3. The previous defaults were Gradle 8.14.2 and AGP 8.10.1.
Check Gradle files referenced by plugin.xml, build-extras.gradle and any
custom settings scripts. Make changes in the plugin or app sources so they
survive platform regeneration.

### Gradle changes

| Gradle 8 | Gradle 9 | Action for plugin authors |
| --- | --- | --- |
| The daemon could run on older JDKs. | The daemon requires JDK 17 or newer. | Use JDK 17 to build Cordova. The app's Java source and target compatibility remain at 11. |
| Groovy 3 still provided legacy XML classes. | Groovy 4 removes the legacy packages. | Import `groovy.xml.XmlParser` and `groovy.xml.XmlSlurper` explicitly. These imports also work on Gradle 8.14.2. |
| `jcenter()` was deprecated. | The repository method is gone. | Use `mavenCentral()` and verify all artifacts are available there. Keep `google()` for Android dependencies. |
| Missing subproject directories could go unnoticed. | Included project directories must exist and be writable. | Check paths and symlinks for plugin libraries before including them in settings.gradle. |
| `Project.exec` and `Project.javaexec` were deprecated. | Both methods are removed. | Register an `Exec` or `JavaExec` task, or inject `ExecOperations` in a custom task. |

See the [Gradle 9 migration guide](https://docs.gradle.org/current/userguide/upgrading_major_version_9.html)
for other removed APIs and changes in Groovy closure resolution.

### Android Gradle Plugin changes

AGP 9.5 requires at least Gradle 9.6.0. Upgrade the two versions together.
Regenerate the Android platform after updating Cordova so the app receives
the new Gradle scripts. Review any custom settings carried over from older
builds. Cordova no longer writes these three compatibility flags.

| Previous setting | New default | Migration |
| --- | --- | --- |
| `android.enableJetifier=true` | AndroidX without Jetifier | Replace legacy Support Library dependencies with AndroidX artifacts. Check transitive dependencies too. |
| `android.newDsl=false` | Public Android DSL | Migrate legacy variant callbacks and use the public variant APIs. |
| `android.builtInKotlin=false` | AGP compiles Kotlin | Remove explicit applications of `kotlin-android` and migrate compiler settings to `kotlin.compilerOptions`. |

For example, replace `android.applicationVariants.all` with the following
callback. The public variant objects expose different properties, so review
the callback body as well.

```groovy
androidComponents.onVariants(androidComponents.selector().all()) { variant ->
    println variant.name
}
```

Cordova requests Kotlin 2.4.21 by default. `GradlePluginKotlinVersion` still
selects the requested version subject to AGP dependency constraints. With
built-in Kotlin, sources in `src/main/java` and `src/main/kotlin` compile
automatically. Neither value of `GradlePluginKotlinEnabled` applies a second
Kotlin plugin or disables built-in Kotlin. With AGP 8, set this preference to
`true` for Kotlin plugins. Keep `AndroidKotlinJVMTarget` aligned with
`AndroidJavaTargetCompatibility` or omit it to inherit the Java target.

See the [built-in Kotlin migration guide](https://developer.android.com/build/migrate-to-built-in-kotlin)
and [AndroidX migration guide](https://developer.android.com/jetpack/androidx/migrate).
The three legacy switches are temporary workarounds in AGP 9 and are
scheduled for removal in AGP 10.

AGP 9 also rejects `getDefaultProguardFile('proguard-android.txt')`.
Use `getDefaultProguardFile('proguard-android-optimize.txt')` and test a
minified release on a device. Check keep rules for classes loaded by name.

See the [AGP 9 migration notes](https://developer.android.com/build/releases/agp-9-0-0-release-notes)
and [AGP 9.5 compatibility table](https://developer.android.com/build/releases/agp-9-5-0-release-notes).

### Verify a plugin with both toolchains

Run `cordova build android` before importing `platforms/android` into Android Studio.
Cordova generates the wrapper and writes the selected JDK major version to
`gradle/gradle-daemon-jvm.properties` in the Android project. Rebuild after
changing JDKs. Cordova preserves custom daemon criteria and skips generation
when the project or user Gradle properties set `org.gradle.java.home`.

To reproduce the previous build, set both preferences in the app's config.xml.

```xml
<preference name="GradleVersion" value="8.14.2" />
<preference name="AndroidGradlePluginVersion" value="8.10.1" />
```

Run the following commands with the previous versions, then remove both
preferences and repeat. Check plugin warnings on Gradle 8 before switching.
Exercise plugin calls on a device with both builds.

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
