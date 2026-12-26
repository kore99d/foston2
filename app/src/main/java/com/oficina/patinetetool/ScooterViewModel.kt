package com.oficina.patinetetool

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import com.oficina.patinetetool.ble.BleManager
import com.oficina.patinetetool.data.*

class ScooterViewModel(context: Context) : ViewModel() {

    val ble = BleManager(context)
    private val customStore = CustomProfileStore(context)

    val profiles = mutableStateListOf<ScooterProtocolProfile>().apply {
        addAll(ScooterProtocols.allProfiles(customStore))
    }
    val selectedProfile = mutableStateOf(profiles.first())
    val speedKmh = mutableStateOf(25)
    val currentAmps = mutableStateOf(10.0)
    val wheelLocked = mutableStateOf(false)

    // modo de tela: perfil conhecido x explorador genérico
    val explorationMode = mutableStateOf(false)

    fun reloadProfiles() {
        profiles.clear()
        profiles.addAll(ScooterProtocols.allProfiles(customStore))
    }

    fun selectProfile(profile: ScooterProtocolProfile) {
        selectedProfile.value = profile
        speedKmh.value = profile.maxSpeedKmhHardware
    }

    fun applySpeed(kmh: Int) {
        val profile = selectedProfile.value
        if (!profile.commandsVerified) return
        val safe = kmh.coerceIn(0, profile.maxSpeedKmhHardware)
        speedKmh.value = safe
        ble.sendCommand(profile.commands.setSpeedLimit(safe))
    }

    fun applyCurrentLimit(amps: Double) {
        if (!selectedProfile.value.commandsVerified) return
        currentAmps.value = amps.coerceIn(0.1, 100.0)
        ble.sendCommand(selectedProfile.value.commands.setCurrentLimitAmps(currentAmps.value))
    }

    fun toggleWheelLock(locked: Boolean) {
        if (!selectedProfile.value.commandsVerified) return
        wheelLocked.value = locked
        ble.sendCommand(selectedProfile.value.commands.setWheelLock(locked))
    }

    fun requestStatus() {
        if (!selectedProfile.value.commandsVerified) return
        ble.sendCommand(selectedProfile.value.commands.requestStatus())
    }

    fun saveCustomProfile(data: CustomProfileData) {
        customStore.save(data)
        reloadProfiles()
    }

    fun deleteCustomProfile(name: String) {
        customStore.delete(name)
        reloadProfiles()
    }
}
