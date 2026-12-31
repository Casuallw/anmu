package com.anmu.dimmer.core

/**
 * 「支持作者」相关的公开信息。
 *
 * 抖音号 51255705701 的公开主页地址（sec_uid 来自该账号的公开用户信息）。
 * 使用 https 主页链接：安装了抖音的设备会由系统通过抖音官方 App Links
 * （www.douyin.com，已通过 assetlinks.json 校验）直接唤起抖音打开主页；
 * 未安装抖音时则回退到浏览器打开同一主页。
 */
object Support {
    const val DOUYIN_ID = "51255705701"
    const val DOUYIN_SEC_UID =
        "MS4wLjABAAAAtaXBwbHIM47sE-LO0Bv68m7IR5Qs50tvUka6j66T7vw"
    const val DOUYIN_PROFILE_URL = "https://www.douyin.com/user/$DOUYIN_SEC_UID"
}
