package com.duck.acg.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.duck.acg.AppViewModel
import com.duck.acg.data.SyncApi
import com.duck.acg.ui.AppText
import com.duck.acg.ui.AppTextField
import com.duck.acg.ui.BackTopBar
import com.duck.acg.ui.pressScaleClickable
import kotlinx.coroutines.launch

// 反馈分类。用户点选，随内容一起上报。
// 按用户要求删掉「界面建议」，并把「其它」挪到「下载问题」之后：
// 功能异常 / 播放问题 / 下载问题 / 其它
private val FEEDBACK_CATEGORIES = listOf("功能异常", "播放问题", "下载问题", "其它")

// 输入框聚焦描边：黑色（用户要求，蓝→黑）。
private val FieldBorderBlack = Color(0xFF1C1C1E)

// 未聚焦描边：浅灰。
private val FieldBorderIdle = Color(0xFFD8D8DC)

// 问题反馈页（全屏）。
//
// ## 为什么单独做一页
// 用户报：「问题反馈按钮点开怎么是那个联系我们弹窗」——
// 旧实现里「问题反馈」和「联系我们」共用同一个 `showContact` 状态。
//
// ## 本次调整
// - 分类删「界面建议」，「其它」排到「下载问题」之后；
// - 四个分类按钮等宽等高、最右与页面右边缘对齐（间隙一致）；
// - 选中态由蓝底改白底 + 黑描边；
// - 输入框描边（含聚焦）改黑色；
// - 提交按钮改方形圆角（5dp，与「推荐」按钮一致），不再是胶囊；
// - 进/出场动画：淡入 + 轻微上移，280ms 缓动，流畅不生硬。
@Composable
fun FeedbackScreen(
    vm: AppViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var category by remember { mutableStateOf(FEEDBACK_CATEGORIES.first()) }
    var content by remember { mutableStateOf("") }
    var contact by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }

    // ── 撤掉本地手写滑入动画：位移动画由外层 SwipeBackBox 统一驱动
    // （设置里开启「侧滑返回」后，从右缘左拖跟手返回）。这里只保留关闭状态机。
    var leaving by remember { mutableStateOf(false) }

    fun close() {
        if (leaving) return
        leaving = true
    }
    // 关闭时直接回调——滑动出场由外层容器负责
    LaunchedEffect(leaving) {
        if (leaving) onBack()
    }

    val canSubmit = content.isNotBlank() && !submitting

    fun submit() {
        if (!canSubmit) return
        submitting = true
        scope.launch {
            val ok = SyncApi.submitFeedback(
                ctx = context,
                content = content.trim(),
                contact = contact.trim(),
                category = category
            )
            submitting = false
            if (ok) {
                vm.showMessage("反馈已提交，感谢你的反馈")
                close()
            } else {
                vm.showMessage("提交失败，请检查网络后重试")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 底色纯白，与设置页里的网格卡一致
            .background(Color.White)
            .windowInsetsPadding(WindowInsets.statusBars)
            // 键盘弹起时把内容顶上去，输入框不被遮挡
            .imePadding()
    ) {
        BackTopBar(title = "问题反馈", onBack = { close() }, background = Color.White)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(8.dp))

            // ── 分类选择：一行四个，等宽等高，最右与页面右边对齐 ──
            AppText(
                text = "问题类型",
                size = 13f,
                weight = FontWeight.Medium,
                color = Color(0xFF8A8A8E)
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                // 间隙统一 8dp；四个按钮 weight(1f) 等分 →
                // 宽度一致、最右边缘与页面 padding 对齐
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FEEDBACK_CATEGORIES.forEach { c ->
                    CategoryChip(
                        label = c,
                        active = category == c,
                        modifier = Modifier.weight(1f)
                    ) { category = c }
                }
            }

            Spacer(Modifier.height(20.dp))

            // ── 反馈内容（必填）──
            AppText(
                text = "问题描述",
                size = 13f,
                weight = FontWeight.Medium,
                color = Color(0xFF8A8A8E)
            )
            Spacer(Modifier.height(8.dp))
            AppTextField(
                value = content,
                onValueChange = { if (it.length <= 1000) content = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "请描述你遇到的问题，越详细越容易定位（例如：在哪一步、什么现象）",
                singleLine = false,
                minLines = 6,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                // 需求：描边蓝色 → 黑色（聚焦态）
                focusedBorderColor = FieldBorderBlack
            )
            Spacer(Modifier.height(6.dp))
            AppText(
                text = "${content.length} / 1000",
                size = 11f,
                color = Color(0xFFB0B0B5),
                modifier = Modifier.align(Alignment.End)
            )

            Spacer(Modifier.height(20.dp))

            // ── 联系方式（选填）──
            AppText(
                text = "联系方式（选填）",
                size = 13f,
                weight = FontWeight.Medium,
                color = Color(0xFF8A8A8E)
            )
            Spacer(Modifier.height(8.dp))
            AppTextField(
                value = contact,
                onValueChange = { if (it.length <= 100) contact = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "请输入联系方式",
                // 需求：选中（聚焦）时描边也要黑色
                focusedBorderColor = FieldBorderBlack
            )

            Spacer(Modifier.height(20.dp))

            // ── 诊断信息说明 ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xFFEFF1F4))
                    .padding(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Rounded.BugReport,
                    contentDescription = null,
                    tint = Color(0xFF8A8A8E),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                AppText(
                    text = "提交时会自动附带机型、系统版本与 App 版本，方便定位问题，无需手动填写。",
                    size = 12f,
                    color = Color(0xFF8A8A8E)
                )
            }

            Spacer(Modifier.height(24.dp))

            // ── 提交：方形圆角按钮（5dp，与「推荐」按钮一致），不是胶囊 ──
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(
                        if (canSubmit) MaterialTheme.colorScheme.primary
                        else Color(0xFFC7C7CC)
                    )
                    .pressScaleClickable(enabled = canSubmit) { submit() },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (submitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    AppText(
                        text = if (submitting) "提交中…" else "提交反馈",
                        size = 15f,
                        weight = FontWeight.Medium,
                        color = Color.White
                    )
                }
            }

            // 底部留白，避免键盘/手势条压住按钮
            Spacer(Modifier.height(48.dp))
        }
    }
}

// 分类选择按钮。
// 等宽（weight 由调用方给）、等高；选中态 = 白底 + 黑描边 + 黑字，
// 未选中 = 浅灰底 + 灰字。不再用蓝色填充。
@Composable
private fun CategoryChip(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(if (active) Color.White else Color(0xFFEFF1F4))
            .then(
                // 选中：1.2dp 黑描边；未选中：无描边（浅灰底已足够区分）
                if (active) Modifier.border(1.2.dp, FieldBorderBlack, RoundedCornerShape(5.dp))
                else Modifier
            )
            .pressScaleClickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        AppText(
            text = label,
            size = 13f,
            weight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) FieldBorderBlack else Color(0xFF5A5A5E),
            maxLines = 1
        )
    }
}

// 透明度修饰：直接复用 Compose 官方 alpha 扩展。
private fun Modifier.graphicsAlpha(a: Float): Modifier = this.alpha(a)
