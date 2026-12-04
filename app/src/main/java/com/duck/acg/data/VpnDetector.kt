package com.duck.acg.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

// VPN / 代理检测。
//
// ## 为什么用 NetworkCapabilities 而不是读系统设置
// 读 `Settings.Secure` 里的 `always_on_vpn_app` / `http_proxy` 有两个硬伤：
// 1. 需要 `READ_...` 之外的特殊权限，普通 App 读不到；
// 2. 只在「系统 VPN 设置」里有效，抓包工具（HttpCanary、Charles 等）
// 自己是本地 VPNService，进程内注册的 VPN 不走那个开关。
//
// `NetworkCapabilities.TRANSPORT_VPN` 是内核/框架层面的事实：只要有一条
// 网络被标记为 VPN 传输（无论系统 VPN、第三方 VPN App、还是本地抓包代理），
// 都会在 capabilities 里带上这个 flag。这是最可靠、且完全不需要额外权限的做法。
//
// ## 实时性
// `registerNetworkCallback` 会在任何网络状态变化时回调（连上/断开/切换），
// 所以用户中途打开 VPN 也会立刻被发现，不需要轮询。
object VpnDetector {

    // 当前是否有 VPN / 代理在链路里。
    //
    // 判定依据：遍历所有已连接网络，只要任意一条带 TRANSPORT_VPN 就算。
    fun isVpnActive(context: Context): Boolean {
        val cm = runCatching {
            context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        }.getOrNull() ?: return false

        // getActiveNetwork 只看默认网络，多网络并存时会漏（比如 WiFi 走代理、
        // 蜂窝还连着）。所以用 allNetworks 全量扫一遍。
        val networks = runCatching { cm.allNetworks }.getOrNull() ?: return false
        for (network in networks) {
            val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull() ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true
        }
        return false
    }

    // 实时 VPN 状态流。网络一有变化就重新判定并推给下游。
    //
    // `distinctUntilChanged` 很关键：网络回调在 WiFi/蜂窝切换时会连续触发，
    // 不去重的话下游会反复收到同一个值，导致拦截页反复重建。
    fun observe(context: Context): Flow<Boolean> {
        val cm = runCatching {
            context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        }.getOrNull() ?: return kotlinx.coroutines.flow.flowOf(false)

        return callbackFlow {
            // 先推一次当前状态，避免「Callback 注册前 VPN 就已开着」时首帧漏判
            trySend(isVpnActive(context))

            val callback = object : ConnectivityManager.NetworkCallback() {
                // 必须写成块体：这几个回调要求返回 Unit，
                // 表达式体 `= push()` 会把 Boolean 当返回值，编译器直接报类型不匹配。
                private fun push() {
                    trySend(isVpnActive(context))
                }

                override fun onAvailable(network: Network) {
                    push()
                }

                override fun onLost(network: Network) {
                    push()
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities
                ) {
                    push()
                }
            }

            // NetworkRequest 不带任何 capability 过滤 —— 我们要的是「所有变化」，
            // 带上过滤条件反而会漏掉 VPN 出现的那个瞬间。
            val request = NetworkRequest.Builder().build()
            runCatching { cm.registerNetworkCallback(request, callback) }

            awaitClose {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }.distinctUntilChanged()
    }
}
