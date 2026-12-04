package com.duck.acg.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.duck.acg.AppViewModel
import com.duck.acg.data.MemberShip
import com.duck.acg.ui.AppCard
import com.duck.acg.ui.AppDialog
import com.duck.acg.ui.AppDivider
import com.duck.acg.ui.AppText
import com.duck.acg.ui.AppTextField
import com.duck.acg.ui.Avatar
import com.duck.acg.ui.OtpFieldHeight
import com.duck.acg.ui.OtpFieldWithButton
import com.duck.acg.ui.BackTopBar
import com.duck.acg.ui.SectionLabel
import com.duck.acg.ui.ThemedOutlinedButton
import com.duck.acg.ui.pressScaleClickable
import com.duck.acg.ui.theme.EmphasizedWeight
import com.duck.acg.ui.theme.PageGray

@Composable
private fun InfoRow(
    label: String,
    value: String? = null,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .then(if (onClick != null) Modifier.pressScaleClickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppText(
            text = label,
            size = 15f,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1
        )
        if (value != null) {
            AppText(
                text = value,
                size = 15f,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        if (onClick != null) {
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(16.dp)
            )
        }
    }
}

@Composable
fun ProfileScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit = {},
    onOpenLoginDevices: () -> Unit
) {
    val user by vm.currentUser.collectAsState()
    val context = LocalContext.current
    var showEdit by remember { mutableStateOf(false) }
    var showChangePassword by remember { mutableStateOf(false) }
    var showEmail by remember { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }
    var showActivate by remember { mutableStateOf(false) }
    // 会员状态由登录/启动时设置，页面切换只读取，不重新 verify 覆盖
    var memberActive by remember { mutableStateOf(MemberShip.isActive()) }
    // effectiveDaysLeft：含测试切档覆盖，切档后重进页面即刷新
    var memberDaysLeft by remember { mutableStateOf(MemberShip.effectiveDaysLeft()) }
    var memberTick by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    var nicknameInput by remember(user) { mutableStateOf(user?.nickname ?: "") }
    var emailInput by remember { mutableStateOf("") } // 语义改为「新邮箱」，初始留空
    var accountInput by remember(user) { mutableStateOf(user?.username ?: "") }
    var oldPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            vm.updateProfile(nicknameInput, uri.toString())
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 页面底色改浅灰。
            // 原来用的 surfaceContainerLow(#F4F6F8) 与卡片纯白太接近，
            // 几乎看不出有底色（fix124 已为此专门定了 PageGray=#EFF1F4）。
            // 这里换成 PageGray，白色卡片才能从灰底上"浮"出来。
            .background(PageGray)
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState())
    ) {
        // 顶栏底色与页面底色（PageGray=#EFF1F4）一致，去掉突兀的白色横条
        BackTopBar(title = "个人信息", onBack = onBack, background = PageGray)
        Spacer(Modifier.height(12.dp))

        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            // 显式白色 + 5dp：与「推荐」按钮圆角一致（iOS 主题的 surface 偏灰）。
            color = Color.White,
            cornerRadius = 5.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Avatar(uri = user?.avatarUri ?: com.duck.acg.data.SyncManager.getSyncedAvatar(context), size = 72.dp)
                Spacer(Modifier.width(14.dp))
                AppText(
                    text = user?.nickname ?: "未登录",
                    size = 16f,
                    weight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    // 昵称与编辑按钮共用一行时，给按钮留出固定宽度，
                    // 避免长昵称把按钮挤到屏幕外（按钮被挡住/不可见）。
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    maxLines = 1
                )
                ThemedOutlinedButton(
                    onClick = { if (user == null) onOpenLogin() else showEdit = true },
                    modifier = Modifier.height(36.dp)
                ) {
                    AppText(
                        text = if (user == null) "登录/注册" else "编辑",
                        size = 15f,
                        weight = EmphasizedWeight
                    )
                }
            }
        }

        SectionLabel("账号信息")

        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            // 显式白色 + 5dp：与「推荐」按钮圆角一致（iOS 主题的 surface 偏灰）。
            color = Color.White,
            cornerRadius = 5.dp
        ) {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                InfoRow(
                    label = "我的账号",
                    value = user?.username ?: "-",
                    onClick = { showAccount = true }
                )
                AppDivider()
                InfoRow(
                    label = "我的邮箱",
                    value = user?.email?.ifBlank { "未设置" } ?: "未设置",
                    onClick = { showEmail = true }
                )
            }
        }

        SectionLabel("账号安全")

        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            // 显式白色 + 5dp：与「推荐」按钮圆角一致（iOS 主题的 surface 偏灰）。
            color = Color.White,
            cornerRadius = 5.dp
        ) {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                InfoRow(label = "修改密码", onClick = { showChangePassword = true })
                AppDivider()
                InfoRow(label = "登录设备", onClick = onOpenLoginDevices)
            }
        }

        Spacer(Modifier.height(24.dp))
    }

    if (showEdit) {
        AppDialog(
            onDismissRequest = { showEdit = false },
            title = "编辑资料",
            confirmLabel = "保存",
            onConfirm = {
                vm.updateProfile(nicknameInput, user?.avatarUri)
                showEdit = false
            },
            dismissLabel = "取消",
            onDismiss = { showEdit = false }
        ) {
            Column {
                AppTextField(
                    value = nicknameInput,
                    onValueChange = { nicknameInput = it },
                    label = "昵称",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                ThemedOutlinedButton(
                    onClick = { avatarPicker.launch(arrayOf("image/*")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("选择头像")
                }
            }
        }
    }

    if (showAccount) {
        AppDialog(
            onDismissRequest = { showAccount = false },
            title = "修改账号",
            confirmLabel = "保存",
            onConfirm = {
                vm.updateProfile(
                    nickname = user?.nickname ?: "",
                    avatarUri = user?.avatarUri,
                    username = accountInput.trim()
                )
                showAccount = false
            },
            dismissLabel = "取消",
            onDismiss = { showAccount = false }
        ) {
            AppTextField(
                value = accountInput,
                onValueChange = { accountInput = it },
                label = "账号",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (showEmail) {
        // 改邮箱：输入新邮箱 + 邮箱验证码即可更改（用户要求）。
        // 验证码复用 sendOtp（EmailJS 直发到新邮箱，60s 防重发倒计时），
        // verifyOtp 校验通过才落库；落库同时经 /profile/update 上传服务端
        // （Worker 部署 email 支持后，重登即用新邮箱登录）。
        var otpCooldown by remember { mutableStateOf(0) }
        var codeInput by remember { mutableStateOf("") }
        LaunchedEffect(otpCooldown) {
            if (otpCooldown > 0) {
                kotlinx.coroutines.delay(1000)
                otpCooldown -= 1
            }
        }
        AppDialog(
            onDismissRequest = { showEmail = false },
            title = "我的邮箱",
            confirmLabel = "确认更改",
            onConfirm = {
                val target = emailInput.trim().lowercase()
                if (vm.verifyOtp(target, codeInput)) {
                    // 同步走 /auth/email：服务端迁移 + 换发新 token，
                    // 成功（或服务端未开通但本地已生效）才关弹窗
                    vm.changeEmail(target) { ok -> if (ok) showEmail = false }
                }
            },
            dismissLabel = "取消",
            onDismiss = { showEmail = false }
        ) {
            Column {
                AppText(
                    text = "当前邮箱：${user?.email ?: "未设置"}",
                    size = 12f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                AppTextField(
                    value = emailInput,
                    onValueChange = { emailInput = it },
                    label = "新邮箱",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                // 验证码输入框 + 发送验证码按钮：
                // 改用 OtpFieldWithButton —— 运行时实测输入框真实高度并套给按钮，
                // 两者永远像素级等高、不会超出输入框；按钮圆角 5dp 与「推荐」按钮一致
                OtpFieldWithButton(
                    field = { m ->
                        AppTextField(
                            value = codeInput,
                            onValueChange = { codeInput = it },
                            label = "邮箱验证码",
                            singleLine = true,
                            modifier = m
                        )
                    },
                    // 按钮文案：默认「获取验证码」；倒计时中「重新发送(59s)」
                    buttonLabel = if (otpCooldown > 0) "重发(${otpCooldown}s)" else "获取验证码",
                    buttonEnabled = otpCooldown <= 0 && emailInput.isNotBlank(),
                    onButtonClick = {
                        vm.sendOtp(emailInput) { ok -> if (ok) otpCooldown = 60 }
                    }
                )
            }
        }
    }

    if (showChangePassword) {
        AppDialog(
            onDismissRequest = { showChangePassword = false },
            title = "修改密码",
            confirmLabel = "确认",
            onConfirm = {
                vm.changePassword(oldPassword, newPassword, confirmPassword) { success ->
                    if (success) {
                        oldPassword = ""
                        newPassword = ""
                        confirmPassword = ""
                        showChangePassword = false
                    }
                }
            },
            dismissLabel = "取消",
            onDismiss = { showChangePassword = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppTextField(
                    value = oldPassword,
                    onValueChange = { oldPassword = it },
                    label = "原密码",
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                AppTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    label = "新密码",
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                AppTextField(
                    value = confirmPassword,
                    onValueChange = { confirmPassword = it },
                    label = "确认新密码",
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

}
