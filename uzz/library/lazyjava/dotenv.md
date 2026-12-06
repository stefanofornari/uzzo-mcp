# DotEnv configuration

`ste.lazyjava.dotenv.DotEnv` is a read-only interface for looking up application configuration. `ste.lazyjava.dotenv.DefaultDotEnv` snapshots system properties, environment variables, and dotenv files when it is constructed. It is included in `lazyjava-core`; dotenv file syntax is parsed by `io.github.cdimascio:dotenv-java`.

## Setup and lookup

Add `lazyjava-core` to your Maven dependencies:

```xml
<dependency>
    <groupId>com.github.stefanofornari</groupId>
    <artifactId>lazyjava-core</artifactId>
    <version><!-- use the LazyJava version for your project --></version>
</dependency>
```

Look up settings by property-style names. `get(name)` returns an `Optional<String>`; the overload with a default returns that value when no source defines the name:

```java
import ste.lazyjava.dotenv.DefaultDotEnv;
import ste.lazyjava.dotenv.DotEnv;

DotEnv config = new DefaultDotEnv();
String apiKey = config.get("api.key", "");
```

The base class does not add a prefix or namespace: `api.key` is looked up as `api.key` in system properties and is mapped to `API_KEY` in environment variables and dotenv files.

## Sources and precedence

The first source containing the name wins:

| Priority | Source | Details |
|---|---|---|
| 1 | System property | Exact property-style name, e.g. `-Dapi.key=value` |
| 2 | Named dotenv file | Path set by `-Dlazyjava.dotenv=<file>`; a relative path is resolved from the current working directory |
| 3 | Environment variable | Uppercase name with dots replaced by underscores, e.g. `API_KEY` |
| 4 | `./.env` | Optional file in the current working directory |
| 5 | `config/.env` | Optional file under `config` in the current working directory |

Dotenv files use the syntax supported by `dotenv-java`. Only values declared in each file are used; values exposed by the parser from the process environment are not treated as file entries. The named file is optional as a setting, but if configured it must exist and be a regular file. Otherwise construction throws `IllegalArgumentException`. The default `.env` files are ignored when absent.

Example:

```dotenv
API_KEY=local-development-key
```

Run with a named file to override the environment and default files:

```sh
java -Dlazyjava.dotenv=/path/to/local.env -jar app.jar
```

## Snapshot and extension behavior

All sources are read when `DefaultDotEnv` is constructed. Later changes to system properties, environment variables, or files are not observed by that instance; construct another instance to take a new snapshot. The API is read-only and does not modify any source.

For deterministic tests, `DefaultDotEnv` also has a constructor that accepts `Properties` and an environment-variable map without reading dotenv files.

Applications can extend `DefaultDotEnv` to restrict the names retained in the snapshot or override `get(String)` to change how requested names are looked up, for example to apply an application-specific prefix. The base implementation has no prefix or permission policy.
