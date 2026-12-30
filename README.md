# Float Window Foreground

ColorOS 15 的 libxposed API 100 模块。小窗收成原厂贴边图标后，在屏幕解锁且应用进程仍在运行时，模块让这个任务继续满足失焦小窗的多窗口生命周期条件。全屏应用可以照常获得焦点和输入。自 0.3.0 起，还可避免状态栏实时网速重复计算 VPN 流量。

## 适用范围

- 以一加 PLC110 的 ColorOS `15.0.2.211(CN01)`、Android 15 为开发目标。启动时核对 Android 版本和所挂钩的框架成员，任一成员缺失时回退到原厂行为。
- 需要支持现代 **libxposed API 100** 的 LSPosed 实现。小窗功能需要 **系统框架** 作用域，网速修正需要 **系统界面（System UI，`com.android.systemui`）** 作用域。从旧版本升级时请确认新增的系统界面作用域已勾选，然后重启设备。
- 当前针对默认显示屏上的独立小窗任务。贴边期间应用还需能以普通多窗口方式运行。设备锁定、休眠及进程退出时，生命周期按系统规则执行。

## 状态栏网速与 VPN

在系统设置中打开实时网速显示。模块只在 SystemUI 的 `OplusNetworkSpeedControllerExImpl.getTotalByte()` 执行后修正累计字节数。原厂已排除回环接口 `lo`，模块再扣除 Android 报告的 VPN 隧道接口的收发字节，保留 Wi-Fi、移动数据等底层网络上的流量。分流时，直连流量也会正常计入。系统流量账单和其他应用读取的统计值不变。

网速换算、显示格式和刷新调度均由原厂处理。使用 LuckyTool 时，可继续在其中设置 1 秒等刷新间隔。VPN 接口切换或计数器回退时，模块会让原厂重新建立统计基准，当次网速可能短暂显示为零。

## 编译和安装

在 GitHub 的 **Actions → Build APK** 中运行工作流，下载 `float-window-foreground-debug` 构建产物并安装其中的 APK。推送到 `main` 时也会自动编译。

本地使用 JDK 17 与 Android SDK 35。

```sh
./gradlew :app:assembleDebug
```

Windows 可运行 `gradlew.bat :app:assembleDebug`。APK 路径为 `app/build/outputs/apk/debug/app-debug.apk`。

## 从 Tasker 直接贴边

安装 0.2.0 或以上版本。在 Tasker 添加 **运行 Shell（Run Shell）** 动作，勾选 **使用 Root（Use Root）**，并粘贴以下命令。

```sh
apk=$(pm path --user current io.github.madokatext.floatwindowforeground | sed -n '1s/^package://p')
if [ -z "$apk" ]; then
    echo "Float Window Foreground APK is not installed" >&2
    exit 1
fi
CLASSPATH="$apk" exec /system/bin/app_process /system/bin \
    io.github.madokatext.floatwindowforeground.TaskerCommand
```

在目标应用里用 Tasker 快捷手势或按键触发。命令捕获主屏幕上当前获得焦点的应用任务。全屏任务会先通过 ColorOS 接口进入小窗，再触发原厂的小窗菜单最小化动作。已打开的小窗直接收起。输出显示 ColorOS 是否确认进入贴边状态。

## 运行方式

模块按任务识别原厂贴边过渡。原厂继续创建图标、执行收起动画与还原任务。模块在图标存在期间保留任务的逻辑可见性，让 Android 自己决定 Activity 是否继续处于 `RESUMED`。任务的合成层仍隐藏，也会被排除在焦点候选之外。原厂展开、删除或淘汰图标时，模块结束这段生命周期处理。

验收时可比较同一个 App 的两种状态。先让普通小窗挂着并操作全屏 App，再把小窗贴边并重复同一操作。两次的全屏 App 都应是 `top-resumed`。能在普通小窗中维持多窗口 `RESUMED` 的 App，贴边后也应维持这一状态。当前实现仍需用目标固件真机验证。

构建依赖中的 API 100 JAR 只参与编译，由上游 [libxposed API 源码](https://github.com/libxposed/api/tree/e2588ee24bbef12c7c2e07666efa60e58e1ee6b3) 编译而来，许可证随 JAR 提供。
