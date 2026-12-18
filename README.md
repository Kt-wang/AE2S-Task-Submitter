# AE2S Task Submitter

接入 ME 网络后，任务提交器会根据库存自动完成队伍的 FTB Quests 物品任务。默认只检测库存，需要交付物品时再开启「自动消耗」。

[下载最新正式版](https://github.com/Kt-wang/AE2S-Task-Submitter/releases/latest) · [七套配色](preview/prism_all.png) · [游戏界面](preview/prism_client/gui.png)

<p align="center">
  <img src="preview/prism_runtime.png" alt="紫晶星云配色的五行星投影台" width="420">
</p>

## 安装

适用于 **Minecraft 1.12.2 + Cleanroom + Java 25**。客户端和服务端都需要安装同一版本的模组，以及 AE2 Supergiant、FTB Library 和 FTB Quests（NovaEng 版）、ItemFilters。

## 使用

1. 留出 **3 × 3 × 3** 的空间，在底层中央放置提交器。
2. 从底座正下方接入有电且有可用频道的 ME 网络。每个网络只运行一台提交器。
3. 右键打开界面，设置自动消耗和投影配色。点击 **A** 可让七套配色自动轮换。

<details>
<summary>从源码构建</summary>

使用 JDK 25，将以下文件放入 `libs/`，再运行 `./gradlew build`（Windows 用 `.\gradlew.bat build`）。

- `FTB-Library-NovaEng-5.5.4-modern.8.jar`
- `FTBQuests-1202.10.0-modern.22.jar`
- `ItemFilters-1.0.4.2.jar`

</details>
