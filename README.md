# 超级轮盘 (Super Wheel)

一款安卓快捷启动轮盘应用。单击原生「超级轮盘」图标进入设置。开启无障碍服务后，按住桌面图标展开半透明液态玻璃轮盘，手指滑向应用后松手即可打开。

<p align="center">
  <img src="design/icon_v2/app_icon_master.png" width="128" alt="超级轮盘图标" />
</p>

## 核心特性

- **桌面按住展开**：无障碍服务只在默认桌面定位原生图标，图标热区不绘制任何内容，无需悬浮窗权限或常驻通知。按住展开后，用第二根手指点「锁定」，随后可由系统长按拖动图标，单击进设置可解锁。
- **自由定制轮盘**：支持 **4 / 6 / 8 / 10 / 12 格**自由切换，支持实时搜索绑定本机任意已安装应用或清空槽位。
- **液态玻璃视觉与多风格**：默认采用**浅色液态玻璃**主题，内置**深色磨砂玻璃**与**霓虹微光**，支持透明度（30%–95%）、尺寸（60%–100%）与标签显隐自由调节。
- **高刷动效**：冷启动按需加载绑定槽位的图标，轮盘绘制复用 Shader。
- **多入口支持**：设置页「体验轮盘」、1×1 桌面微件和快捷设置磁贴可直接打开轮盘。锁定轮盘或关闭桌面手势后，图标的系统长按菜单仍提供「启动轮盘」和「轮盘设置」。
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
