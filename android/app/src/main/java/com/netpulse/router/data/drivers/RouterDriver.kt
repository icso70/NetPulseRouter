package com.netpulse.router.data.drivers

import com.netpulse.router.data.models.ConnectedDevice
import com.netpulse.router.data.models.DnsConfig
import com.netpulse.router.data.models.DslLineStats
import com.netpulse.router.data.models.HttpLogEntry
import com.netpulse.router.data.models.MacFilterConfig
import com.netpulse.router.data.models.QosConfig
import com.netpulse.router.data.models.RouterActionResult
import com.netpulse.router.data.models.RouterCapabilities
import com.netpulse.router.data.models.RouterConnectionConfig
import com.netpulse.router.data.models.RouterProfileType
import com.netpulse.router.data.models.RouterSystemStatus
import com.netpulse.router.data.models.TlsProbeInfo
import com.netpulse.router.data.models.WifiConfig

interface RouterDriver {
    val profileType: RouterProfileType
    val displayName: String
    val capabilities: RouterCapabilities

    suspend fun probe(config: RouterConnectionConfig): TlsProbeInfo
    suspend fun login(config: RouterConnectionConfig): RouterActionResult
    suspend fun logout(): RouterActionResult
    suspend fun getSystemStatus(): RouterSystemStatus
    suspend fun getDslStats(): DslLineStats
    suspend fun getWifiConfig(): WifiConfig
    suspend fun updateWifiConfig(wifi: WifiConfig): RouterActionResult
    suspend fun getConnectedDevices(): List<ConnectedDevice>
    suspend fun getMacFilter(): MacFilterConfig
    suspend fun updateMacFilter(filter: MacFilterConfig): RouterActionResult
    suspend fun setDeviceBlocked(macAddress: String, blocked: Boolean): RouterActionResult
    suspend fun getDnsConfig(): DnsConfig
    suspend fun updateDnsConfig(dns: DnsConfig): RouterActionResult
    suspend fun getQosConfig(): QosConfig
    suspend fun updateQosConfig(qos: QosConfig): RouterActionResult
    suspend fun changeAdminCredentials(
        currentPassword: String,
        newUsername: String,
        newPassword: String
    ): RouterActionResult
    suspend fun reboot(): RouterActionResult
    suspend fun reconnectDsl(): RouterActionResult
    suspend fun fetchRawEndpoint(path: String): RouterActionResult
    fun getHttpLogs(): List<HttpLogEntry>
}
