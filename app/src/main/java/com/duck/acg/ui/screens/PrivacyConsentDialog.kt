package com.duck.acg.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.duck.acg.ui.AppDialog
import com.duck.acg.ui.AppText

// 首次启动隐私政策同意弹窗。
//
// 合规要求（《个人信息保护法》《移动互联网应用程序个人信息保护管理暂行规定》）：
// - 首次启动必须明示收集使用个人信息的目的、方式、范围，并经用户同意
// - 第三方广告 SDK（Sigmob）必须在用户同意后才允许初始化采集设备信息
// - 拒绝同意不得影响 App 基本功能使用（广告激励奖励除外）
//
// 不可点击外部/返回键关闭（cancelable = false），必须二选一。
@Composable
fun PrivacyConsentDialog(
    onAgree: () -> Unit,
    onDecline: () -> Unit
) {
    AppDialog(
        onDismissRequest = { },
        cancelable = false,
        title = "隐私政策与广告提示",
        confirmLabel = "同意并使用",
        onConfirm = onAgree,
        dismissLabel = "拒绝",
        onDismiss = onDecline
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "欢迎使用 Duck 动漫！在使用前，请阅读并同意以下条款：",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(10.dp))
                AppText(
                    text = "一、我们会收集您的账号信息（邮箱、昵称）用于登录与数据同步；追番记录、播放进度与下载记录主要保存在本机。",
                    size = 14f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Justify,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                AppText(
                    text = "二、为向您提供广告与激励视频奖励，本应用接入了第三方广告 SDK（Sigmob）。在您同意后，该 SDK 可能收集设备型号、系统版本、OAID/AndroidId、IP 地址、网络类型、已安装应用列表、运营商等设备信息，用于广告投放与效果归因。",
                    size = 14f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Justify,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                AppText(
                    text = "三、若您拒绝同意，我们将不会初始化上述广告 SDK，App 的浏览、播放、下载等基本功能仍可正常使用，但「看视频领会员体验」等广告奖励功能将不可用。",
                    size = 14f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Justify,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                AppText(
                    text = "四、完整的《隐私政策》与《用户协议》可在「我的 → 关于我们 → 法律信息」中随时查看。",
                    size = 14f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Justify,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
