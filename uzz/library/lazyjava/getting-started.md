# Getting Started

This guide shows how to use LazyJava’s annotation processor and Maven plugin in your project.

## 1. Add dependencies

Add the annotation processor dependency:

```xml
<dependency>
    <groupId>com.github.stefanofornari</groupId>
    <artifactId>lazyjava-annotation</artifactId>
    <version>1.0.0</version>
</dependency>
```

> Use the version appropriate for your project/release. Check the repository and published artifacts for the latest available versions.

## 2. Register the Maven plugin

Wire the `lazyjava-maven-plugin` into your build so validation is woven after compilation:

```xml
<build>
    <plugins>
        <plugin>
            <groupId>com.github.stefanofornari</groupId>
            <artifactId>lazyjava-maven-plugin</artifactId>
            <version>0.0.0</version>
            <executions>
                <execution>
                    <goals>
                        <goal>weave</goal>
                    </goals>
                </execution>
            </executions>
        </plugin>
    </plugins>
</build>
```

The plugin runs during `process-classes` and instruments your compiled classes automatically. No additional runtime agent setup is required.

## 3. Use the annotations

Annotate classes with `@£` or `@LClass` to generate static factory methods in a package-level `£` interface:

```java
package com.example;

import ste.lazyjava.annotation.£;

@£
public class Person {
    private String name;
    private int age;

    public Person() {
        this("Unknown", 0);
    }

    public Person(String name, int age) {
        this.name = name;
        this.age = age;
    }
}
```

Import the generated factory interface and use it directly:

```java
import static com.example.£.*;

Person p = Person();
Person p2 = Person("John", 30);
```

## 4. Validate parameters at runtime

Use `@NonNull`, `@NonBlank`, and `@NonEmpty` on method or constructor parameters. The Maven plugin injects ByteBuddy advice so violations throw `IllegalArgumentException` automatically:

```java
@£
public class UserService {
    public void register(@NonNull String name, @NonBlank String email, @NonEmpty String username) {
        // method body
    }
}
```

| Annotation | Target | Fails when |
|------------|--------|------------|
| `@NonNull` | parameter | value is `null` |
| `@NonBlank` | parameter | value is `null` or blank |
| `@NonEmpty` | parameter | value is `null` or empty |

## 5. Read application configuration

Add `lazyjava-core` to use `DotEnv`:

```xml
<dependency>
    <groupId>com.github.stefanofornari</groupId>
    <artifactId>lazyjava-core</artifactId>
    <version><!-- use the LazyJava version for your project --></version>
</dependency>
```

`DefaultDotEnv` reads a snapshot of configuration sources, and `get` returns an `Optional` when a setting is absent:

```java
import ste.lazyjava.dotenv.DefaultDotEnv;
import ste.lazyjava.dotenv.DotEnv;

DotEnv config = new DefaultDotEnv();
String apiKey = config.get("api.key", ""); // checks system properties, dotenv files, and environment
```

The source precedence, `.env` file locations, name mapping, and extension options are described in [DotEnv](dotenv.md).

## 6. Null-safe utilities and validation

Add `lazyjava-core` to use `Safe`:

```xml
<dependency>
    <groupId>com.github.stefanofornari</groupId>
    <artifactId>lazyjava-core</artifactId>
    <version><!-- use the LazyJava version for your project --></version>
</dependency>
```

`Safe` provides null-safe utilities and validation helpers as default interface methods:

```java
import ste.lazyjava.safe.Safe;

public class MyService implements Safe {
    public void process(String input) {
        safe(input, value -> System.out.println(value.length()));
        
        requireNonNull(input, "input");
        requireNonBlank(input, "input");
        requireNonEmpty(input, "input");
    }
}
```

Available methods:

| Method | Description |
|--------|-------------|
| `ifNotNull(obj, runnable)` | Run if object is not null |
| `ifNull(obj, runnable)` | Run if object is null |
| `ifNull(obj, ifNull, ifNotNull)` | Run one of two runnables based on nullity |
| `safe(obj, consumer)` | Accept object if not null |
| `requireNonNull(obj, name)` | Throw `IllegalArgumentException` if null |
| `requireFullyNonNull(array, name)` | Throw if array or any element is null |
| `requireFullyNonNull(list, name)` | Throw if list or any element is null |
| `requireNonEmpty(str, name)` | Throw if string is null or empty |
| `requireNonBlank(str, name)` | Throw if string is null, empty, or whitespace |

## 7. Rolling file logging with token expansion

Add `lazyjava-core` to use `FileLogHandler`:

```xml
<dependency>
    <groupId>com.github.stefanofornari</groupId>
    <artifactId>lazyjava-core</artifactId>
    <version><!-- use the LazyJava version for your project --></version>
</dependency>
```

Configure entirely from `logging.properties`:

```properties
handlers = java.util.logging.ConsoleHandler, ste.lazyjava.logging.FileLogHandler
.level = INFO

ste.lazyjava.logging.FileLogHandler.application = MyApp
ste.lazyjava.logging.FileLogHandler.pattern     = ${dataDir}/logs/${application}.%g.log
ste.lazyjava.logging.FileLogHandler.limit       = 1000000
ste.lazyjava.logging.FileLogHandler.count       = 3
ste.lazyjava.logging.FileLogHandler.formatter   = java.util.logging.SimpleFormatter
```

Run with:

```sh
java -Djava.util.logging.config.file=logging.properties -jar app.jar
```

Supported tokens in the pattern:
- `${dataDir}`, `${cacheDir}`, `${configDir}` — platform-specific app folders (requires `application` setting)
- `${application}` — the application name
- `${env.NAME}` — environment variable `NAME`
- `${name}` — system property `name`

## Next

- Review [Requirements and compatibility](requirements.md).
- See [Modules](modules.md) for module responsibilities.
- Read configuration from properties, environment variables, and `.env` files with [DotEnv](dotenv.md).
- Configure logging to a rolling file with [File log handler](logging.md).
