# 从源码构建 MK1·隼

此仓库提供 TaCZ 附属的 Java 代码、Lua 脚本、着色器、运行配置、构建脚本与测试。模型、贴图和原配音随模组提供。构建时从同版本的发行 JAR 读取枪包数据和媒体，Java 类从源码编译。无须网易版工程。

## 1. 准备环境

使用 JDK 17、Gradle 8.8 和 Python 3.10 或更高版本。Python 脚本只用标准库。首次构建需联网解析 ForgeGradle、Minecraft、Forge 和 TaCZ 依赖。

下载 [v1.0.4 发行 JAR](https://github.com/TanShaoBig/Albion-MK1-TaCZ/releases/download/v1.0.4/Albion-MK1-Forge-1.20.1-1.0.4.jar)，放到仓库的 `input/` 目录。使用网盘版时，可直接使用压缩包根目录的同名 JAR。

## 2. 编译和测试

在包含 `build.gradle` 的目录执行以下命令。

```shell
gradle build -Ppython=python
```

如果 JAR 在源码目录的上一级，可以直接指定它的位置。

```shell
gradle build -Ppython=python -PassetJar=../Albion-MK1-Forge-1.20.1-1.0.4.jar
```

若默认解释器不是 Python 3，改用 `-Ppython=python3` 或指定解释器完整路径。构建结果位于 `build/distributions/Albion-MK1-Forge-1.20.1-1.0.4.jar`。本项目不附带 Minecraft、Forge 或 TaCZ 本体。

## 3. 构建过程

- `prepare_pack.py` 按 [assets.sha256](assets.sha256) 校验输入，只从发行 JAR 的内置枪包目录读取 JSON、PNG 和 OGG。输入 JAR 不加入编译或运行类路径。
- 本地 `mk1.lua`、`LICENSE`、`LICENSES/` 和 `NOTICE.txt` 会写入枪包并重新计算内容摘要。可修改脚本或提供自有数据来构建其他版本。
- `verifyBlade` 检查单击、连招、收势、检视和枪托切换。`verifyOptics` 检查眼位、瞄准姿态、换弹、移动、激光和镜内读数。
- `reobfJar` 为正式游戏环境重映射代码。若修改了输入或编译工具，输出摘要可能随之改变。

## English

Use JDK 17, Gradle 8.8 and Python 3.10 or later. Place the matching [release JAR](https://github.com/TanShaoBig/Albion-MK1-TaCZ/releases/tag/v1.0.4) under `input/` and run `gradle build -Ppython=python`. Alternatively, pass its path through `-PassetJar=...`. The input supplies gun-pack media and JSON data. The build compiles the Java sources in this repository and uses the local Lua and shader sources. The final JAR is in `build/distributions/`.
