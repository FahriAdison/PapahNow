package com.papahchan.papahnow.input

import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.papahchan.papahnow.webrtc.GfnPeerConnection
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/**
 * Controller managing physical gamepad events and debug gamepad triggers,
 * packing states into 54-byte GFN packets and delivering them to GfnPeerConnection.
 */
class GfnGamepadController(
    private val peerConnectionProvider: () -> GfnPeerConnection?
) {
    companion object {
        private const val TAG = "GfnGamepadController"
        private const val STICK_DEADZONE = 0.05f

        fun bytesToHex(bytes: ByteArray): String =
            bytes.joinToString(" ") { "%02x".format(it) }
    }

    @Volatile
    var currentState: GamepadState = GamepadState()
        private set

    @Volatile
    private var axisTriggerModeLt: Boolean = false
    @Volatile
    private var axisTriggerModeRt: Boolean = false
    @Volatile
    private var lastDeviceId: Int = -1

    fun resetTriggerLatch() {
        axisTriggerModeLt = false
        axisTriggerModeRt = false
        currentState = currentState.copy(buttons = currentState.buttons and
            (GfnGamepadPacket.BUTTON_LT or GfnGamepadPacket.BUTTON_RT).inv())
    }

    private fun maybeResetForDevice(deviceId: Int) {
        if (deviceId != lastDeviceId) {
            lastDeviceId = deviceId
            resetTriggerLatch()
        }
    }

    private var sequence: Byte = 0
    val totalPacketsSent = AtomicInteger(0)

    /**
     * Read-modify-write of the gamepad state must be atomic with the send,
     * otherwise physical input events and the debug sequence overwrite each
     * other's state mid-flight. Both sendCurrentState() and this helper take
     * the same monitor, so the pair is reentrant-safe.
     */
    @Synchronized
    private fun updateStateAndSend(transform: (GamepadState) -> GamepadState): Boolean {
        val previous = currentState
        currentState = transform(previous)
        val sent = sendCurrentState()
        if (!sent) currentState = previous
        return sent
    }

    /**
     * Sends the current gamepad state to the server via input_channel_partially_reliable.
     * Buttons and analog axes are independent: release packets carry the last analog position,
     * and stick movements preserve currently pressed buttons.
     */
    @Synchronized
    fun sendCurrentState(): Boolean {
        val pc = peerConnectionProvider()
        if (pc == null || !pc.isGamepadChannelOpen()) {
            Log.w(TAG, "Cannot send gamepad packet: input_channel_partially_reliable is not OPEN")
            return false
        }

        val seq = sequence++
        val packet = GfnGamepadPacket.build(currentState, seq)
        val sent = pc.sendGamepadPacket(packet)
        if (sent) {
            totalPacketsSent.incrementAndGet()
            // Hex-formatted packet strings allocated on every send jank frames;
            // only build them when verbose logging is actually enabled.
            if (Log.isLoggable(TAG, Log.VERBOSE)) {
                Log.v(TAG, "Sent gamepad packet [seq=$seq, buttons=0x${Integer.toHexString(currentState.buttons)}, " +
                    "L=(${currentState.leftStickX}, ${currentState.leftStickY}), " +
                    "R=(${currentState.rightStickX}, ${currentState.rightStickY})]: ${bytesToHex(packet)}")
            }
        } else {
            Log.w(TAG, "Failed to send gamepad packet to WebRTC DataChannel")
        }
        return sent
    }

    /**
     * Handles hardware gamepad button events from onKeyDown / onKeyUp.
     * Returns true if the key was recognized and handled as a gamepad button.
     */
    fun handleKeyEvent(event: KeyEvent): Boolean {
        val source = event.source
        val isGamepadDevice = (source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        if (!isGamepadDevice) return false

        val buttonBit = mapKeyCodeToButtonBit(event.keyCode) ?: return false

        maybeResetForDevice(event.device?.id ?: -1)

        val pc = peerConnectionProvider()
        if (pc == null || !pc.isGamepadChannelOpen()) {
            return false
        }

        val isDown = event.action == KeyEvent.ACTION_DOWN
        val currentButtons = currentState.buttons

        val newButtons = if (isDown) {
            currentButtons or buttonBit
        } else {
            currentButtons and buttonBit.inv()
        }

        // Only transmit if the button state actually changed (or first event)
        if (newButtons != currentButtons || event.repeatCount == 0) {
            if (!updateStateAndSend { it.copy(buttons = newButtons) }) {
                return false
            }
        }
        return true
    }

    /**
     * Handles hardware joystick / analog motion events from onGenericMotionEvent.
     * Returns true if the motion event was from a joystick/gamepad device.
     */
    fun handleGenericMotionEvent(event: MotionEvent): Boolean {
        val source = event.source
        val isJoystick = (source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
            (source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD

        if (!isJoystick) return false

        val deviceId = event.device?.id ?: -1
        maybeResetForDevice(deviceId)

        val pc = peerConnectionProvider()
        if (pc == null || !pc.isGamepadChannelOpen()) {
            return false
        }

        // Left analog stick
        val rawLx = event.getAxisValue(MotionEvent.AXIS_X)
        val rawLy = event.getAxisValue(MotionEvent.AXIS_Y)
        val lx = if (abs(rawLx) > STICK_DEADZONE) rawLx else 0f
        val ly = if (abs(rawLy) > STICK_DEADZONE) rawLy else 0f

        // Right analog stick (AXIS_Z / AXIS_RZ or fallback AXIS_RX / AXIS_RY)
        var rawRx = event.getAxisValue(MotionEvent.AXIS_Z)
        if (rawRx == 0f) rawRx = event.getAxisValue(MotionEvent.AXIS_RX)
        var rawRy = event.getAxisValue(MotionEvent.AXIS_RZ)
        if (rawRy == 0f) rawRy = event.getAxisValue(MotionEvent.AXIS_RY)
        val rx = if (abs(rawRx) > STICK_DEADZONE) rawRx else 0f
        val ry = if (abs(rawRy) > STICK_DEADZONE) rawRy else 0f

        // D-Pad Hat axes (on some controllers D-pad is reported via AXIS_HAT_X / AXIS_HAT_Y)
        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        // Analog triggers (L2/R2) reported as axes on some controllers.
        val ltAxis = event.getAxisValue(MotionEvent.AXIS_LTRIGGER)
        val rtAxis = event.getAxisValue(MotionEvent.AXIS_RTRIGGER)
        // Some controllers expose triggers via AXIS_BRAKE / AXIS_GAS.
        val ltVal = if (ltAxis != 0f) ltAxis else event.getAxisValue(MotionEvent.AXIS_BRAKE)
        val rtVal = if (rtAxis != 0f) rtAxis else event.getAxisValue(MotionEvent.AXIS_GAS)

        var buttons = currentState.buttons and
            (GfnGamepadPacket.DPAD_UP or GfnGamepadPacket.DPAD_DOWN or
                GfnGamepadPacket.DPAD_LEFT or GfnGamepadPacket.DPAD_RIGHT).inv()

        if (hatY < -0.5f) buttons = buttons or GfnGamepadPacket.DPAD_UP
        if (hatY > 0.5f) buttons = buttons or GfnGamepadPacket.DPAD_DOWN
        if (hatX < -0.5f) buttons = buttons or GfnGamepadPacket.DPAD_LEFT
        if (hatX > 0.5f) buttons = buttons or GfnGamepadPacket.DPAD_RIGHT

        if (ltVal > 0.5f) axisTriggerModeLt = true
        if (rtVal > 0.5f) axisTriggerModeRt = true
        if (axisTriggerModeLt) {
            buttons = buttons and GfnGamepadPacket.BUTTON_LT.inv()
            if (ltVal > 0.5f) buttons = buttons or GfnGamepadPacket.BUTTON_LT
        }
        if (axisTriggerModeRt) {
            buttons = buttons and GfnGamepadPacket.BUTTON_RT.inv()
            if (rtVal > 0.5f) buttons = buttons or GfnGamepadPacket.BUTTON_RT
        }

        updateStateAndSend { it.copy(
            buttons = buttons,
            leftStickX = lx,
            leftStickY = ly,
            rightStickX = rx,
            rightStickY = ry
        ) }
        return true
    }

    /**
     * Executes an automated test sequence of gamepad packets:
     * 1. Neutral packet (all 0)
     * 2. Press Button A (0x10)
     * 3. Release Button A
     * 4. Move Left Stick Right (+1.0) & Up (-1.0, negated to positive in packet)
     * 5. Move Right Stick Right (+1.0)
     * 6. Return all controls to neutral
     */
    suspend fun runDebugSequence(onStep: (String) -> Unit): Boolean {
        val pc = peerConnectionProvider()
        if (pc == null || !pc.isGamepadChannelOpen()) {
            val msg = "ERROR: Gamepad channel is not OPEN (diagnostics: ${pc?.dataChannelDiagnostics() ?: "pc=null"})"
            Log.e(TAG, msg)
            onStep(msg)
            return false
        }

        try {
            onStep("Starting debug gamepad sequence...")
            delay(100)

            // Step 1: Neutral
            updateStateAndSend { GamepadState() }
            onStep("Step 1/5: Sent neutral state (all 0)")
            delay(300)

            // Step 2: Press Button A
            updateStateAndSend { it.copy(buttons = GfnGamepadPacket.BUTTON_A) }
            onStep("Step 2/5: Pressed Button A (bitmask 0x10)")
            delay(500)

            // Step 3: Release Button A
            updateStateAndSend { it.copy(buttons = 0) }
            onStep("Step 3/5: Released Button A")
            delay(300)

            // Step 4: Move Left Stick Right (+1.0) and Up (-1.0)
            updateStateAndSend { it.copy(leftStickX = 1.0f, leftStickY = -1.0f) }
            onStep("Step 4/5: Moved Left Stick (X=+1.0, Y=-1.0/Up)")
            delay(500)

            // Step 5: Move Right Stick Right (+1.0)
            updateStateAndSend { it.copy(leftStickX = 0.0f, leftStickY = 0.0f, rightStickX = 1.0f, rightStickY = 0.0f) }
            onStep("Step 5/5: Moved Right Stick (X=+1.0)")
            delay(500)

            // Step 6: Return to neutral
            updateStateAndSend { GamepadState() }
            onStep("Complete: Gamepad reset to neutral. Total sent: ${totalPacketsSent.get()}")
            return true
        } finally {
            updateStateAndSend { GamepadState() }
        }
    }

    private fun mapKeyCodeToButtonBit(keyCode: Int): Int? = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> GfnGamepadPacket.BUTTON_A
        KeyEvent.KEYCODE_BUTTON_B -> GfnGamepadPacket.BUTTON_B
        KeyEvent.KEYCODE_BUTTON_X -> GfnGamepadPacket.BUTTON_X
        KeyEvent.KEYCODE_BUTTON_Y -> GfnGamepadPacket.BUTTON_Y
        KeyEvent.KEYCODE_BUTTON_L1 -> GfnGamepadPacket.BUTTON_LB
        KeyEvent.KEYCODE_BUTTON_R1 -> GfnGamepadPacket.BUTTON_RB
        KeyEvent.KEYCODE_BUTTON_L2 -> GfnGamepadPacket.BUTTON_LT
        KeyEvent.KEYCODE_BUTTON_R2 -> GfnGamepadPacket.BUTTON_RT
        KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BACK -> GfnGamepadPacket.BUTTON_SELECT
        KeyEvent.KEYCODE_BUTTON_START -> GfnGamepadPacket.BUTTON_START
        KeyEvent.KEYCODE_BUTTON_THUMBL -> GfnGamepadPacket.BUTTON_L3
        KeyEvent.KEYCODE_BUTTON_THUMBR -> GfnGamepadPacket.BUTTON_R3
        KeyEvent.KEYCODE_DPAD_UP -> GfnGamepadPacket.DPAD_UP
        KeyEvent.KEYCODE_DPAD_DOWN -> GfnGamepadPacket.DPAD_DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> GfnGamepadPacket.DPAD_LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> GfnGamepadPacket.DPAD_RIGHT
        else -> null
    }
}
