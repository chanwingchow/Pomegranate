# 小石榴 - 广财 GDUFE 教务系统软件

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
[![最新版本](https://img.shields.io/github/v/release/chanwingchow/Pomegranate?label=最新版本&color=ff7059)](https://github.com/chanwingchow/Pomegranate/releases/latest)

<p align="center">
  <img src="shared/composeResources/drawable/ic_logo.png" alt="小石榴 Logo" width="128" />
</p>

> 小石榴是一款直连学校官网的 **非官方** 广财教务系统客户端，由广财 21 级某不知名电商学长开发维护，安全、无广告、无付费功能。
> 如果喜欢小石榴，可以点一下仓库的星标，这是对项目最大的支持。

> 小石榴想让你知道，他们只是不愿意把网站做好罢了。

> 感谢 **格拉多松** 的帮助，小石榴重制版 ~~v1.2.1+~~ v1.2.2+ 目前正常运作。
> 
> 感谢 **cd233ljx** 的开源项目 [gdufe-campus-balance](https://github.com/cd233ljx/gdufe-campus-balance)，v1.2.2 加入了宿舍水电功能（未经测试）。
> 
> 感谢 **suelingquan（斋藤酱）** 的反馈和开源项目 [gdufe-transfer-assistant](https://github.com/suelingquan/gdufe-transfer-assistant)，v1.2.4 修复了第二课堂活动、宿舍水电、培养方案等的展示问题。v1.3.0 修复了第二课堂、培养方案等等一系列功能问题。Windows 在 v1.3.0 才能正常使用。

### 最近更新（v1.3.0）

- 优化手机端底部导航栏的液态玻璃效果
- 优化模块页分类和小屏布局
- 移除校园地图上的过时地点
- 修复宿舍水电和 WebVPN 登录可能提交过期验证码的问题
- 修复第二课堂活动因缺少主办方而无法加载的问题
- 执行计划支持按学期或全部学期浏览和搜索，并优化手机端课程详情弹窗
- 修复选课列表因课程信息缺失而无法加载的问题
- 修复学业进度因已获学分留空而无法加载的问题
- 培养方案支持本地查看、查询其他专业和左右对照，优化表格配色、适宽缩放及切换主题后的阅读位置恢复
- 修复 Windows 正式包加载验证码识别组件失败、教务登录手填验证码失效的问题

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
