# 小石榴 - 广财 GDUFE 教务系统软件

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
[![最新版本](https://img.shields.io/github/v/release/chanwingchow/Pomegranate?label=最新版本&color=ff7059)](https://github.com/chanwingchow/Pomegranate/releases/latest)

<p align="center">
  <img src="shared/composeResources/drawable/ic_logo.png" alt="小石榴 Logo" width="128" />
</p>

> 小石榴是一款直连学校官网的 **非官方** 广财教务系统客户端，由广财 21 级某不知名电商学长开发维护，安全、无广告、无付费功能。
> 如果喜欢小石榴，可以点一下仓库的星标，这是对项目最大的支持。

> 感谢 **格拉多松** 的帮助，小石榴重制版 ~~v1.2.1+~~ v1.2.2+ 目前正常运作。

### 未发布更新

- 优化页面切换和返回动效，侧滑时可跟手预览上一页
- 优化课程成绩页面，支持紧凑布局、成绩单式详情和按最新成绩筛选未通过课程
- 宿舍水电登录支持从已有 OTP 账号选择并自动填入六位动态验证码
- 统一宿舍水电的连接、加载和错误提示样式，连接失败时可直接重试、打开校园一卡通网页或按提示连接 WebVPN
- 修复第二课堂时间解析和从弹层进入其他页面后的侧滑返回问题，优化第二课堂详情布局与演示数据
- 优化教学通知、宣讲会和培养方案的表格、图文排版及深色显示，支持在通知和宣讲会中预览图片，关闭预览后保留阅读位置
- 考试安排、四六级和「我的活动」的「上次同步」提示至少显示 2 秒，刷新成功后淡出并向上收起
- 优化校园地图首次打开时的加载与绘制，减少页面切换时的卡顿

<table>
  <tr><th colspan="3">桌面端 · 亮色演示</th></tr>
  <tr><th width="33%">模块</th><th width="33%">课表</th><th width="33%">我</th></tr>
  <tr>
    <td><img src="readme/desktop-modules.png" alt="桌面端模块页，亮色演示模式" width="100%" /></td>
    <td><img src="readme/desktop-timetable.png" alt="桌面端课表页，亮色演示模式" width="100%" /></td>
    <td><img src="readme/desktop-me.png" alt="桌面端我的页面，亮色演示模式" width="100%" /></td>
  </tr>
</table>

<table>
  <tr><th colspan="3">手机端 · 亮色演示</th></tr>
  <tr><th width="33%">模块</th><th width="33%">课表</th><th width="33%">我</th></tr>
  <tr>
    <td><img src="readme/phone-modules.png" alt="手机端模块页，亮色演示模式" width="100%" /></td>
    <td><img src="readme/phone-timetable.png" alt="手机端课表页，亮色演示模式" width="100%" /></td>
    <td><img src="readme/phone-me.png" alt="手机端我的页面，亮色演示模式" width="100%" /></td>
  </tr>
</table>

## 数据与隐私

- 软件所有代码开源。
- 应用内的数据都存储在本地设备。
- 应用会直接访问学校相关服务，不经自建服务器。

## 支持平台

### Android

- `Pomegranate-x.x.x-android-arm64-v8a-release.apk` 是正式签名安装包，仅适用于 ARM 64 位 Android 设备，包括大多数手机和平板。

### Desktop

- <code>Pomegranate-x.x.x-<strong>windows</strong>-x64.msi</code>：Windows 安装包。
- <code>Pomegranate-x.x.x-<strong>windows</strong>-x64-portable.zip</code>：Windows 免安装包。
- <code>Pomegranate-x.x.x-<strong>macos</strong>-arm64.dmg</code>：Apple Silicon Mac 安装包。
- <code>Pomegranate-x.x.x-<strong>linux</strong>-x64.deb</code>：Linux 安装包。

## 许可证

本项目采用 MIT 许可证，详见 [LICENSE](LICENSE)。

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.

你可以自由使用、修改、分发本项目（含商业用途），只需保留版权声明与许可证原文。
第三方依赖各自遵循其原有协议，例如验证码识别用到的 Tesseract 训练数据为 Apache-2.0。
