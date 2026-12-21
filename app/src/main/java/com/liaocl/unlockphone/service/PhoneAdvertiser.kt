package com.liaocl.unlockphone.service

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertisingSet
import android.bluetooth.le.AdvertisingSetCallback
import android.bluetooth.le.AdvertisingSetParameters
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import com.liaocl.unlockphone.core.AdvertisingPayload
import com.liaocl.unlockphone.core.AppSettings
import com.liaocl.unlockphone.core.PowerMode

/**
 * 对 Android BluetoothLeAdvertiser 的薄封装：只做不可连接的 legacy BLE 广播。
 * 广播内容仅包含 Manufacturer Data（USP1 + 虚拟地址），不扫描、不连接。
 */
class PhoneAdvertiser(
    context: Context,
    private val onAdvertisingChanged: (Boolean) -> Unit,
    private val onError: (String) -> Unit,
) {
    private val appContext = context.applicationContext

    private var callback: AdvertisingSetCallback? = null
    private var activeMac: String? = null
    private var activePowerMode: PowerMode? = null

    /**
     * 每次现取广播器：Android 在蓝牙关闭时会让 getBluetoothLeAdvertiser() 返回 null，
     * 且蓝牙重新打开后旧引用不能复用；因此绝不能在构造时缓存。
     */
    private fun currentAdvertiser(): BluetoothLeAdvertiser? = runCatching {
        appContext.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeAdvertiser
    }.getOrNull()

    var isAdvertising: Boolean = false
        private set

    /** 当前是否正以与 [settings] 完全一致的地址和功耗档位广播。 */
    fun isAdvertisingFor(settings: AppSettings): Boolean =
        isAdvertising && activeMac == settings.virtualMac && activePowerMode == settings.powerMode

    @SuppressLint("MissingPermission") // 调用方 BleBroadcastService 已检查 BLUETOOTH_ADVERTISE / CONNECT。
    fun start(settings: AppSettings) {
        val mac = settings.virtualMac
        if (!AdvertisingPayload.isValidVirtualMac(mac)) {
            onError("虚拟地址无效")
            return
        }
        val advertiser = currentAdvertiser()
        if (advertiser == null) {
            onError("无法获取 BLE 广播器，请确认蓝牙已开启且设备支持广播")
            return
        }
        stop()

        val advertiseData = AdvertiseData.Builder()
            .addManufacturerData(AdvertisingPayload.COMPANY_ID, AdvertisingPayload.manufacturerData(mac))
            .setIncludeTxPowerLevel(false)
            .build()
        val scanResponse = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .build()
        val parameters = AdvertisingSetParameters.Builder()
            .setLegacyMode(true)
            .setConnectable(false)
            .setScannable(false)
            .setIncludeTxPower(false)
            .setInterval(settings.powerMode.toInterval())
            .setTxPowerLevel(settings.powerMode.toTxPowerLevel())
            .build()

        val newCallback = object : AdvertisingSetCallback() {
            override fun onAdvertisingSetStarted(advertisingSet: AdvertisingSet?, txPower: Int, status: Int) {
                if (callback !== this) return
                if (status == AdvertisingSetCallback.ADVERTISE_SUCCESS) {
                    isAdvertising = true
                    activeMac = mac
                    activePowerMode = settings.powerMode
                    onAdvertisingChanged(true)
                } else {
                    callback = null
                    isAdvertising = false
                    activeMac = null
                    activePowerMode = null
                    onError(describeError(status))
                    onAdvertisingChanged(false)
                }
            }

            override fun onAdvertisingSetStopped(advertisingSet: AdvertisingSet?) {
                // 只有当前实例的意外停止才上报；主动 stop() 已先解除 callback。
                if (callback !== this) return
                callback = null
                isAdvertising = false
                activeMac = null
                activePowerMode = null
                onAdvertisingChanged(false)
            }
        }

        callback = newCallback
        try {
            advertiser.startAdvertisingSet(parameters, advertiseData, scanResponse, null, null, newCallback)
        } catch (e: SecurityException) {
            failStart(newCallback, "缺少蓝牙广播权限")
        } catch (e: Exception) {
            failStart(newCallback, e.message?.takeIf { it.isNotBlank() } ?: "启动 BLE 广播失败")
        }
    }

    /** 主动停止：不触发 onAdvertisingChanged(false)。 */
    @SuppressLint("MissingPermission") // stopAdvertisingSet 在权限被撤销后会抛异常，下面已 runCatching。
    fun stop() {
        val current = callback
        callback = null
        isAdvertising = false
        activeMac = null
        activePowerMode = null
        if (current != null) {
            runCatching { currentAdvertiser()?.stopAdvertisingSet(current) }
        }
    }

    private fun failStart(failed: AdvertisingSetCallback, message: String) {
        if (callback !== failed) return
        callback = null
        isAdvertising = false
        activeMac = null
        activePowerMode = null
        onError(message)
    }

    private fun describeError(status: Int): String = when (status) {
        AdvertisingSetCallback.ADVERTISE_FAILED_DATA_TOO_LARGE -> "广播数据超过 31 字节限制"
        AdvertisingSetCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "系统广播实例已满，请关闭其他正在广播的应用"
        AdvertisingSetCallback.ADVERTISE_FAILED_ALREADY_STARTED -> "广播已经在运行"
        AdvertisingSetCallback.ADVERTISE_FAILED_INTERNAL_ERROR -> "蓝牙协议栈内部错误"
        AdvertisingSetCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "此设备不支持 BLE 广播"
        else -> "广播启动失败（错误码 $status）"
    }
}

private fun PowerMode.toInterval(): Int = when (this) {
    PowerMode.LOW_POWER -> AdvertisingSetParameters.INTERVAL_LOW
    PowerMode.BALANCED -> AdvertisingSetParameters.INTERVAL_MEDIUM
    PowerMode.LOW_LATENCY -> AdvertisingSetParameters.INTERVAL_HIGH
}

private fun PowerMode.toTxPowerLevel(): Int = when (this) {
    PowerMode.LOW_POWER -> AdvertisingSetParameters.TX_POWER_LOW
    PowerMode.BALANCED -> AdvertisingSetParameters.TX_POWER_MEDIUM
    PowerMode.LOW_LATENCY -> AdvertisingSetParameters.TX_POWER_HIGH
}
