# AE2S-Task-Submitter

空工程骨架：只有构建脚手架，没有源码、资源、libs、LICENSE，也没有 Git 仓库。

## 构建

需要 JDK 25，以及已在 PATH 上的 Git。

Cleanroom 的版本号插件强制要求仓库里**至少有一个提交**，所以第一次构建前先：

```
git init -b main
git add -A
git commit -m "init"
```

然后：

```
.\gradlew.bat build
```

产物在 `build/libs/ae2s_task_submitter-<版本>.jar`。离线也能构建（依赖都已在 Gradle 缓存里）：

```
.\gradlew.bat build --offline
```

## 需要自己补的东西

- `src/main/java`、`src/main/resources` 是空目录，按自己的包名放代码。
- 加 Mixin 时，把 `cleanroom.runs` 里的 `--mixin.config` 参数、`jar` 的 `MixinConfigs` 清单项补回去。
- 要用 ProjectE 之类的本地 jar 时，放回 `libs/` 并在 `dependencies` 里加
  `compileOnly deobf(files('libs/xxx.jar'))`。
- 要恢复许可证校验，把 `gradle.properties` 里的 `conventions.license=none` 改回 `open`（或 `free`/`visible`），
  并放回对应的 LICENSE。
