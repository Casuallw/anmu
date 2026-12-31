package com.anmu.dimmer.core

/**
 * 「支持作者」相关的公开信息。
 *
 * 抖音号 51255705701（昵称 Vesper）的公开账号数据：
 * - 数字用户 ID（uid）：524893981778240 —— 用于 `snssdk1128://user/profile/{uid}`，
 *   由抖音 App 直接打开原生个人主页；
 * - sec_uid：用于 `https://www.douyin.com/user/{sec_uid}` 网页主页，作为未安装抖音时的回退。
 * 两者均来自该账号的公开用户信息（同一账号，nickname / unique_id 已交叉核对）。
 */
object Support {
    const val DOUYIN_ID = "51255705701"
    const val DOUYIN_UID = "524893981778240"
    const val DOUYIN_SEC_UID =
        "MS4wLjABAAAAtaXBwbHIM47sE-LO0Bv68m7IR5Qs50tvUka6j66T7vw"
    const val DOUYIN_APP_URL = "snssdk1128://user/profile/$DOUYIN_UID"
    const val DOUYIN_PROFILE_URL = "https://www.douyin.com/user/$DOUYIN_SEC_UID"
}
