package com.liaocl.unlockphone.service

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertisingSet
import android.bluetooth.le.AdvertisingSetCallback
import android.bluetooth.le.AdvertisingSetParameters
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import com.liaocl.unlockphone.core.BroadcastTuning
import com.liaocl.unlockphone.core.PhoneBeaconProtocol
import com.liaocl.unlockphone.core.PowerMode

/**
 * 对 Android BluetoothLeAdvertiser 的薄封装：只做不可连接的 legacy BLE 广播。
 * 主广播仅包含 Manufacturer Data（Company ID + 22 字节 USP2 时间片载荷），
 * scan response 仅包含 Manufacturer Data（Company ID + USPN 设备名），不包含旧版 v1 虚拟地址。
 * 载荷/设备名变化时优先在原 AdvertisingSet 上调用 setAdvertisingData/setScanResponseData 就地更新，
 * 保持 BLE 广播地址稳定，避免电脑端因地址轮换累积重复设备。
 */
class PhoneAdvertiser(
    context: Context,
    private val onAdvertisingChanged: (Boolean) -> Unit,
    private val onError: (String) -> Unit,
) {
    private val appContext = context.applicationContext

    private var callback: AdvertisingSetCallback? = null
    private var activeSet: AdvertisingSet? = null
    private var activePayload: ByteArray? = null
    private var activeNamePayload: ByteArray? = null
    private var activePowerMode: PowerMode? = null
    private var activeSlot: Long? = null

    /**
     * 每次现取广播器：Android 在蓝牙关闭时会让 getBluetoothLeAdvertiser() 返回 null，
     * 且蓝牙重新打开后旧引用不能复用；因此绝不能在构造时缓存。
     */
    private fun currentAdvertiser(): BluetoothLeAdvertiser? = runCatching {
        appContext.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeAdvertiser
    }.getOrNull()

    var isAdvertising: Boolean = false
        private set

    /** 当前是否正以与载荷、设备名、功耗档位、时间片完全一致的广播运行。 */
    fun isAdvertisingFor(payload: ByteArray, deviceName: String, powerMode: PowerMode, slot: Long): Boolean =
        isAdvertising &&
            activePowerMode == powerMode &&
            activeSlot == slot &&
            activePayload?.contentEquals(payload) == true &&
            activeNamePayload?.contentEquals(PhoneBeaconProtocol.deviceNamePayload(deviceName)) == true

    @SuppressLint("MissingPermission") // 调用方 BleBroadcastService 已检查 BLUETOOTH_ADVERTISE / CONNECT。
    fun start(payload: ByteArray, deviceName: String, powerMode: PowerMode, slot: Long) {
        if (!isValidPayload(payload)) {
            onError("广播载荷无效")
            return
        }
        val namePayload = PhoneBeaconProtocol.deviceNamePayload(deviceName)
        val advertiseData = buildAdvertiseData(payload)
        val scanResponse = buildScanResponse(namePayload)
        val currentSet = activeSet
        if (isAdvertising && currentSet != null && activePowerMode == powerMode) {
            try {
                // 仅载荷/名称/时间片变化时就地更新，避免 stop/start 改变 BLE 广播地址。
                // Android 这两个方法返回 void（无失败返回值），抛异常时回退到停止后重启广播。
                currentSet.setAdvertisingData(advertiseData)
                currentSet.setScanResponseData(scanResponse)
                activePayload = payload.copyOf()
                activeNamePayload = namePayload
                activeSlot = slot
                return
            } catch (e: Exception) {
                // 就地更新失败时回退到停止后重启广播。
            }
        }

        val advertiser = currentAdvertiser()
        if (advertiser == null) {
            onError("无法获取 BLE 广播器，请确认蓝牙已开启且设备支持广播")
            return
        }
        stop()

        val parameters = AdvertisingSetParameters.Builder()
            .setLegacyMode(true)
            .setConnectable(false)
            .setScannable(true)
            .setIncludeTxPower(false)
            .setInterval(BroadcastTuning.intervalUnits(powerMode))
            .setTxPowerLevel(BroadcastTuning.txPowerLevel(powerMode))
            .build()

        val payloadSnapshot = payload.copyOf()
        val newCallback = object : AdvertisingSetCallback() {
            override fun onAdvertisingSetStarted(advertisingSet: AdvertisingSet?, txPower: Int, status: Int) {
                if (callback !== this) return
                if (status == AdvertisingSetCallback.ADVERTISE_SUCCESS) {
                    isAdvertising = true
                    activeSet = advertisingSet
                    activePayload = payloadSnapshot
                    activeNamePayload = namePayload
                    activePowerMode = powerMode
                    activeSlot = slot
                    onAdvertisingChanged(true)
                } else {
                    callback = null
                    clearActive()
                    onError(describeError(status))
                    onAdvertisingChanged(false)
                }
            }

            override fun onAdvertisingSetStopped(advertisingSet: AdvertisingSet?) {
                // 只有当前实例的意外停止才上报；主动 stop() 已先解除 callback。
                if (callback !== this) return
                callback = null
                clearActive()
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

    private fun buildAdvertiseData(payload: ByteArray): AdvertiseData =
        AdvertiseData.Builder()
            .addManufacturerData(PhoneBeaconProtocol.COMPANY_ID, payload)
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .build()

    private fun buildScanResponse(namePayload: ByteArray): AdvertiseData =
        AdvertiseData.Builder()
            .addManufacturerData(PhoneBeaconProtocol.COMPANY_ID, namePayload)
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .build()

    /** 主动停止：不触发 onAdvertisingChanged(false)。 */
    @SuppressLint("MissingPermission") // stopAdvertisingSet 在权限被撤销后会抛异常，下面已 runCatching。
    fun stop() {
        val current = callback
        callback = null
        clearActive()
        if (current != null) {
            runCatching { currentAdvertiser()?.stopAdvertisingSet(current) }
        }
    }

    private fun clearActive() {
        isAdvertising = false
        activeSet = null
        activePayload = null
        activeNamePayload = null
        activePowerMode = null
        activeSlot = null
    }

    private fun isValidPayload(payload: ByteArray): Boolean =
        payload.size == PhoneBeaconProtocol.PAYLOAD_LENGTH &&
            payload.copyOfRange(0, PhoneBeaconProtocol.MAGIC.size).contentEquals(PhoneBeaconProtocol.MAGIC)

    private fun failStart(failed: AdvertisingSetCallback, message: String) {
        if (callback !== failed) return
        callback = null
        clearActive()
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
