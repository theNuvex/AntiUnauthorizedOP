# Contributing

Bug reports and pull requests are welcome.

## Building

```
./gradlew build
```

You need JDK 17 or newer to run Gradle. The plugin itself is compiled to Java 8 bytecode, so nothing newer than
Java 8 may be used in `src/main`.

## A few rules

- Only use Bukkit API that exists since 1.13. If you need something newer, look it up with reflection.
- Logic that does not need a running server goes into a small class with plain JUnit tests, like `CommandMatcherTest`.
- Every bug fix gets a test and a line in `CHANGELOG.md`.
- Anything security related (who is trusted, what is blocked) has to fail closed.
- Please don't open public issues for ways around the plugin, see [SECURITY.md](SECURITY.md).

By contributing you agree that your changes are released under the GPL-3.0, like the rest of the project.
