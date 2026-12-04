package com.duck.acg.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 【fix124】下载 / 资源 / 我的 三页的页面底色（浅灰）。
 *
 * 首页在 fix123 改成了纯白，这三页需要一层能明确"看出是灰的"底色来拉开层次。
 * 原来的 surfaceContainerLow(#F4F6F8) 与白太接近、几乎分不出边界，
 * 这里用 #EFF1F4 —— 仍是浅灰，但和纯白并排放能一眼看出差别。
 */
val PageGray = Color(0xFFEFF1F4)

/**
 * 【fix126】首页搜索条配色。
 *
 * · SearchFieldGray —— 输入框填充（无描边），比页面白底略深一档的浅灰，
 *   保证"看得出是个输入框"但不抢眼。
 * · SearchButtonGray —— 右侧「搜索」按钮底色，比输入框再深一档，
 *   和输入框同色系但能区分出按钮（原来用主色蓝，按反馈改成灰）。
 */
val SearchFieldGray = Color(0xFFF0F1F3)
val SearchButtonGray = Color(0xFFD7DAE0)

/**
 * 【fix128】首页「推荐 / 电影 / 电视剧」分类 Tab 的选中态底色。
 *
 * 原来是主色 12% 透明（偏蓝），按反馈改成灰色圆角方块。
 * 【fix132】再调浅：由 #E2E4E9 降到 #EFF0F3，贴近搜索框那种轻浅灰，
 * 避免选中块太重压住文字。
 */
val TabSelectedGray = Color(0xFFEFF0F3)

// Light scheme roles
val LightPrimary = Color(0xFF1A73E8)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFFD6E4FF)
val LightOnPrimaryContainer = Color(0xFF06204A)
val LightSecondary = Color(0xFF5B6472)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFE8EEF6)
val LightOnSecondaryContainer = Color(0xFF1B2430)
val LightTertiary = Color(0xFF5E6A7A)
val LightOnTertiary = Color(0xFFFFFFFF)
val LightTertiaryContainer = Color(0xFFE3EAF2)
val LightOnTertiaryContainer = Color(0xFF1C2530)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceContainerLow = Color(0xFFF4F6F8)
val LightSurfaceContainer = Color(0xFFEEF1F4)
val LightSurfaceContainerHigh = Color(0xFFE8EBEE)
val LightSurfaceContainerHighest = Color(0xFFE2E5E9)
val LightOnSurface = Color(0xFF1A1C1E)
val LightOnSurfaceVariant = Color(0xFF5C6168)
val LightOutline = Color(0xFF8B9098)
val LightOutlineVariant = Color(0xFFD5D8DC)
val LightInverseSurface = Color(0xFF2C2F33)
val LightInverseOnSurface = Color(0xFFF3F4F6)
val LightInversePrimary = Color(0xFF90C2FF)
val LightError = Color(0xFFB3261E)
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFF9DEDC)
val LightOnErrorContainer = Color(0xFF410E0B)

// Back action accent (bright system blue)
val LightBackAction = Color(0xFF1A73E8)
val DarkBackAction = Color(0xFF8AB4F8)

// Dark scheme roles
val DarkPrimary = Color(0xFF8AB4F8)
val DarkOnPrimary = Color(0xFF062C66)
val DarkPrimaryContainer = Color(0xFF1458B8)
val DarkOnPrimaryContainer = Color(0xFFE8F1FF)
val DarkSecondary = Color(0xFFC5CAD3)
val DarkOnSecondary = Color(0xFF2A3038)
val DarkSecondaryContainer = Color(0xFF3A414B)
val DarkOnSecondaryContainer = Color(0xFFE8EDF4)
val DarkTertiary = Color(0xFFB9C4D0)
val DarkOnTertiary = Color(0xFF25303A)
val DarkTertiaryContainer = Color(0xFF3B4652)
val DarkOnTertiaryContainer = Color(0xFFE6EEF6)
val DarkSurface = Color(0xFF121417)
val DarkSurfaceContainerLow = Color(0xFF191C20)
val DarkSurfaceContainer = Color(0xFF1E2227)
val DarkSurfaceContainerHigh = Color(0xFF282C32)
val DarkSurfaceContainerHighest = Color(0xFF33383F)
val DarkOnSurface = Color(0xFFE6E8EB)
val DarkOnSurfaceVariant = Color(0xFFB3B8BF)
val DarkOutline = Color(0xFF8B9198)
val DarkOutlineVariant = Color(0xFF3C4248)
val DarkInverseSurface = Color(0xFFE6E8EB)
val DarkInverseOnSurface = Color(0xFF2A2E33)
val DarkInversePrimary = Color(0xFF1A73E8)
val DarkError = Color(0xFFF2B8B5)
val DarkOnError = Color(0xFF601410)
val DarkErrorContainer = Color(0xFF8C1D18)
val DarkOnErrorContainer = Color(0xFFF9DEDC)

// iOS 27 liquid-glass scheme roles（取自 iOS systemGroupedBackground / systemBlue / 星辞玻璃参考）
val IosPrimary = Color(0xFF007AFF)
val IosOnPrimary = Color(0xFFFFFFFF)
val IosPrimaryContainer = Color(0xFFD9EAFF)
val IosOnPrimaryContainer = Color(0xFF003365)
val IosSecondary = Color(0xFF8E8E93)
val IosOnSecondary = Color(0xFFFFFFFF)
val IosSecondaryContainer = Color(0xFFF0F0F2)
val IosOnSecondaryContainer = Color(0xFF3A3A3C)
val IosTertiary = Color(0xFF5E5CE6)
val IosOnTertiary = Color(0xFFFFFFFF)
val IosTertiaryContainer = Color(0xFFE5E4FB)
val IosOnTertiaryContainer = Color(0xFF1B1A3D)
val IosSurface = Color(0xFFF7F7F9)
val IosSurfaceContainerLowest = Color(0xFFFFFFFF)
val IosSurfaceContainerLow = Color(0xFFF2F2F7)
val IosSurfaceContainer = Color(0xFFFFFFFF)
val IosSurfaceContainerHigh = Color(0xFFF7F7F9)
val IosSurfaceContainerHighest = Color(0xFFEFEFF4)
val IosOnSurface = Color(0xFF1C1C1E)
val IosOnSurfaceVariant = Color(0xFF8E8E93)
val IosOutline = Color(0xFFC7C7CC)
val IosOutlineVariant = Color(0xFFD9D9DE)
val IosInverseSurface = Color(0xFF2C2C2E)
val IosInverseOnSurface = Color(0xFFF2F2F7)
val IosInversePrimary = Color(0xFF64B5FF)
val IosError = Color(0xFFFF3B30)
val IosOnError = Color(0xFFFFFFFF)
val IosErrorContainer = Color(0xFFFFDADA)
val IosOnErrorContainer = Color(0xFF3D0000)
val IosBackAction = Color(0xFF007AFF)
