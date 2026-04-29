# Comment Master

Comment Master 是一个 IntelliJ Platform 插件，用来把 `.txt` 文件导入为代码里的分页注释块。源码文件只保存当前页内容和轻量元数据，完整 TXT 内容、阅读进度和分页配置保存在 IDE 全局插件缓存中。

## 功能

- 在编辑器中把光标放到目标位置。
- 执行 **工具 > 导入 TXT 分页注释**，或在编辑器右键菜单中执行 **注释大师 > 导入 TXT 分页注释**。
- 选择一个 `.txt` 文件。
- 插件会在光标处插入受控注释块，并自动进入阅读模式。
- 阅读模式中按 `Right` 翻到下一页，按 `Left` 回到上一页。
- 阅读模式中按 `Down` 可临时隐藏当前 TXT 注释块为老板键模板，按 `Up` 恢复。
- 光标位于 TXT 注释块内时，可在右键菜单 **注释大师 > 跳转到 TXT 章节...** 中搜索章节并跳转。
- 光标位于 TXT 注释块内时，可在右键菜单 **注释大师 > 开启 TXT 自动翻页** 中按设置的间隔自动翻页；编辑器焦点离开后会自动停止。
- 按 `Esc` 或普通输入会退出阅读模式。
- 插件会检测 TXT 的书名和章节标题，并在注释块头部显示当前书名、章节和页码。
- 在 **Settings/Preferences > Tools > Comment Master** 中管理全局 TXT 缓存、阅读进度、导入块引用、分页配置、自动翻页开关与间隔、老板键模板、标题栏/file/标识位显示，以及自定义章节标题 Regex。

同一个 TXT 可以插入到多个注释块中。阅读进度按 TXT 文档在 IDE 全局共享，切换到任意引用同一 TXT 的注释块时，会恢复该 TXT 的上次阅读位置。

## 环境要求

- JDK 17 或更高版本。
- IntelliJ IDEA / JetBrains IDE 2026.1 或兼容版本。
- 首次构建需要联网下载 Gradle 分发包和依赖。

如果本机默认 `java` 还是 Java 8，可以直接使用 IntelliJ 自带的 JBR：

```sh
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
export PATH="$JAVA_HOME/bin:$PATH" 
```

## 打包

在项目根目录执行：

```sh
./gradlew clean buildPlugin
```

打包成功后，插件 ZIP 会生成在：

```text
build/distributions/comment-master-0.1.1.zip
```

建议在发布或安装前先跑测试：

```sh
./gradlew test
```

本地调试插件可以运行：

```sh
./gradlew runIde
```

## 安装

1. 打开 IntelliJ IDEA 或其他 JetBrains IDE。
2. 进入 **Settings/Preferences > Plugins**。
3. 点击齿轮图标，选择 **Install Plugin from Disk...**。
4. 选择 `build/distributions/comment-master-0.1.1.zip`。
5. 按 IDE 提示重启。

升级时重复上述安装步骤，选择新的 ZIP 包即可。卸载时在 **Settings/Preferences > Plugins > Installed** 中找到 **Comment Master** 并移除。

## 使用

1. 打开任意支持注释语法的代码文件。
2. 把光标放到希望插入分页注释的位置。
3. 执行 **导入 TXT 分页注释**，或在右键菜单中执行 **注释大师 > 导入 TXT 分页注释**。
4. 在阅读模式中使用 `Left` / `Right` 翻页。
5. 要跳到指定章节，把光标放在插件生成的注释块内，执行 **注释大师 > 跳转到 TXT 章节...**，在弹窗中搜索并选择章节；如果当前 TXT 未检测到章节，可在设置页调整章节标题 Regex。
6. 要自动翻页，把光标放在插件生成的注释块内，执行 **注释大师 > 开启 TXT 自动翻页**；标题栏页码后会显示 `[auto:on]` 或 `[auto:off]`。
7. 要临时隐藏当前阅读块，按 `Down`；要恢复，按 `Up`。默认老板键模板为空，会按当前语言生成空注释。
8. 如果离开阅读模式，可把光标放回插件生成的注释块中，执行 **进入 TXT 注释阅读模式**。

## 设置

进入 **Settings/Preferences > Tools > Comment Master** 可以：

- 调整每页最大行数，范围为 `1..200`，默认 `20`。
- 调整每行字数，范围为 `10..500`，默认 `80`。长行会按 Unicode 字符数软换行后再分页。
- 开启或关闭自动翻页。关闭后自动翻页菜单动作不可用，并会停止当前正在运行的自动翻页。
- 调整自动翻页间隔，范围为 `1..3600` 秒，默认 `30` 秒。
- 配置老板键模板。留空时隐藏为当前语言的空注释；填写内容时会按当前语言的注释语法渲染为占位注释。
- 开启或关闭注释块中的书名/章节标题栏。
- 开启或关闭注释块中的 `file=...` 文件名行。
- 开启或关闭 `COMMENT_MASTER_START`、`COMMENT_MASTER_CONTENT`、`COMMENT_MASTER_END` 长标识文本；关闭后仍会保留插件解析所需的最小元数据。
- 配置章节标题 Regex。Regex 会逐行匹配 TXT 内容，优先提取命名分组 `title`，其次提取第一个捕获组，最后使用整段匹配；留空时使用内置章节规则。
- 查看全局 TXT 缓存、检测到的标题、章节数量、当前阅读进度、引用数量和导入/更新时间。
- 查看选中 TXT 对应的插入块引用。
- 导入 TXT 到缓存、编辑书名、重新导入替换选中缓存、重置阅读进度，或删除选中书籍缓存。

删除书籍只会移除插件保存的 TXT 内容、阅读进度和引用记录，不会修改源码里已经插入的注释块。
