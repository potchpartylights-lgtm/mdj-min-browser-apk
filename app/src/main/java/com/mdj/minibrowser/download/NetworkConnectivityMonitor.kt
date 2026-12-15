package com.mdj.minibrowser.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

class NetworkConnectivityMonitor(context: Context) {
    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    @Volatile
    private var testOnlineOverride: Boolean? = null

    private val _isOnline = MutableStateFlow(computeOnlineNow())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refreshConnectivity()
        }

        override fun onLost(network: Network) {
            refreshConnectivity()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            refreshConnectivity()
        }

        override fun onUnavailable() {
            refreshConnectivity()
        }
    }

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching {
                connectivityManager?.registerDefaultNetworkCallback(networkCallback)
            }
        }
    }

    fun isOnlineNow(): Boolean {
        val current = computeOnlineNow()
        if (_isOnline.value != current) {
            _isOnline.value = current
        }
        return current
    }

    fun refreshConnectivity(): Boolean {
        val current = computeOnlineNow()
        _isOnline.value = current
        return current
    }

    suspend fun awaitOnline() {
        if (isOnlineNow()) return
        isOnline.first { it }
    }

    fun setTestOnlineOverride(online: Boolean?) {
        testOnlineOverride = online
        refreshConnectivity()
    }

    fun release() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching {
                connectivityManager?.unregisterNetworkCallback(networkCallback)
            }
        }
    }

    private fun computeOnlineNow(): Boolean {
        testOnlineOverride?.let { return it }
        val cm = connectivityManager ?: return true
        val activeNetwork = cm.activeNetwork
        if (activeNetwork != null) {
            val caps = cm.getNetworkCapabilities(activeNetwork)
            if (caps != null) {
                val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                val notSuspended = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
                } else {
                    true
                }
                return hasInternet && notSuspended
            }
        }
        @Suppress("DEPRECATION")
        return cm.activeNetworkInfo?.isConnected == true
    }
}
