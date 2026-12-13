# Notes — tools/US-000037

- `SessionTools` keys its loaders by tool class and jar, the same key as the instances. The methods of one tool class therefore share loader and instance, with no extra bookkeeping.
- `ToolClassLoader` has a second constructor that takes the tool class and exposes `tool()` as `<jar file name>!<class binary name>`. The startup scan in `ToolJarLoader` keeps the constructor without a tool class (its `tool()` is `null`): it only discovers classes and is closed straight afterwards. The grants lookup that uses `tool()` belongs to `sandbox/US-000039`.
- The test helper `TestToolJars` can now build a jar from several classes.
