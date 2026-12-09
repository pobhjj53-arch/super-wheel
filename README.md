# 超级轮盘 (Super Wheel)

一款轻量、纯净、原生体验的安卓快捷启动轮盘应用。无需悬浮窗权限、无需无障碍权限、无后台常驻服务，点击桌面图标即刻在桌面上绽放半透明液态玻璃径向轮盘，滑向或点选任意方向秒开对应应用。

<p align="center">
  <img src="design/icon_v2/app_icon_master.png" width="128" alt="超级轮盘图标" />
</p>

## 核心特性

- **100% 原生桌面软件**：非悬浮窗、零后台常驻进程、零敏感特殊权限，桌面滑动翻页、图标拖拽、应用切换全部保持系统原生动画，绝无悬浮残留。
- **自由定制轮盘**：支持 **4 / 6 / 8 / 10 / 12 格**自由切换，支持实时搜索绑定本机任意已安装应用或清空槽位。
- **液态玻璃视觉与多风格**：默认采用**浅色液态玻璃**主题，内置**深色磨砂玻璃**与**霓虹微光**，支持透明度（30%–95%）、尺寸（60%–100%）与标签显隐自由调节。
- **极致性能与高刷动效**：冷启动按需仅加载绑定槽位图标；轮盘绘制缓存 Shader 实现零每帧对象分配，适配 120Hz 高刷屏丝滑弹出与收起。
- **多入口支持**：主图标默认秒开透明轮盘（点击顶部「设置」胶囊或长按图标快捷菜单直达设置页），同时提供 1×1 桌面微件与下拉快捷设置磁贴。
- **内置在线更新**：基于 GitHub Releases 自动检查新版本、显示更新日志、进度条下载 APK 并调用系统安装器一键升级。

## 界面预览

| 桌面半透明轮盘 | 主设置页 | 应用选择弹窗 |
| :---: | :---: | :---: |
| <img src="design/01_desktop_wheel_overlay.png" width="220" /> | <img src="design/02_home_config_screen.png" width="220" /> | <img src="design/03_app_picker_sheet.png" width="220" /> |

## 构建与测试

环境要求：JDK 17、Android SDK（API 35）。

```bash
./gradlew testDebugUnitTest assembleRelease
```

## 下载安装

前往 [GitHub Releases](https://github.com/pobhjj53-arch/super-wheel/releases) 下载最新 `SuperWheel-v*.apk` 安装即可；安装后可在应用内「关于与在线更新 → 检查更新」直接获取后续版本。
