package com.noop.ble

import android.Manifest
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothProfile
import android.os.Looper
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import java.util.UUID

/**
 * A run of short links with no bond pauses auto-reconnect and parks ONE standing connect. When that
 * connect is itself a short link, the pause must still try again by itself: with the app in the
 * background nothing else does, and the strap stays lost until someone opens NOOP.
 *
 * The bond watchdog is a second way in: it pauses BEFORE its own disconnect lands, so the park it asks
 * for finds the old client still there and is dropped.
 *
 * Drives the real client through its GATT callback, so the trip, the park and the drop are the
 * production ones. Only the wall clock is moved, by back-dating the pause stamp.
 */
@RunWith(RobolectricTestRunner::class)
class PausedReconnectRetryTest {

    private val floor = WhoopBleClient.BOND_LOOP_SALVAGE_FLOOR_MS

    private val app = RuntimeEnvironment.getApplication().also {
        shadowOf(it).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
    }
    private val client = WhoopBleClient(app)
    private val looper get() = shadowOf(Looper.getMainLooper())

    private fun field(name: String) =
        WhoopBleClient::class.java.getDeclaredField(name).apply { isAccessible = true }

    private val gatt get() = field("gatt").get(client) as BluetoothGatt?

    /** A link that comes up and times out (status 8) before any bond. */
    private fun shortLink() {
        val callback = field("gattCallback").get(client) as BluetoothGattCallback
        val g = gatt!!
        callback.onConnectionStateChange(g, BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED)
        callback.onConnectionStateChange(g, 8, BluetoothProfile.STATE_DISCONNECTED)
        looper.idle()
    }

    /** A link the OS keeps up but that never bonds, until NOOP's own bond watchdog ends it. */
    private fun watchdogExpires() {
        val callback = field("gattCallback").get(client) as BluetoothGattCallback
        val g = gatt!!
        callback.onConnectionStateChange(g, BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_CONNECTED)
        field("cmdCharacteristic").set(client, BluetoothGattCharacteristic(UUID.randomUUID(), 0, 0))
        looper.idleFor(Duration.ofSeconds(20)) // settle delay plus the widest window
        // 0x16 is what Android reports for a disconnect the app asked for, after the call has returned.
        if (gatt === g) callback.onConnectionStateChange(g, 0x16, BluetoothProfile.STATE_DISCONNECTED)
        looper.idle()
    }

    private fun floorElapses() {
        field("bondLoopPausedAtMs").set(client, System.currentTimeMillis() - floor)
        looper.idleFor(Duration.ofMillis(floor))
    }

    @Test
    fun aBondWatchdogPauseThatParkedNothingStillTriesAgain() {
        client.reconnectToAddress("00:11:22:33:44:55", WhoopModel.WHOOP4)
        looper.idle()
        // Self-drop, watchdog, self-drop, watchdog: the fourth gives up.
        shortLink()
        looper.idleFor(Duration.ofSeconds(4))
        watchdogExpires()
        looper.idleFor(Duration.ofSeconds(7))
        shortLink()
        looper.idleFor(Duration.ofSeconds(13))
        assertNotNull("ordinary backoff reconnects", gatt)
        watchdogExpires()
        assertNull("the park asked for before the disconnect landed is dropped", gatt)

        floorElapses()
        assertNotNull("a paused strap must be tried again once the floor has passed", gatt)
    }

    @Test
    fun aPauseWhoseParkedConnectDroppedTriesAgainOncePerFloor() {
        client.reconnectToAddress("00:11:22:33:44:55", WhoopModel.WHOOP4)
        looper.idle()
        // Three short links: the ordinary backoff brings NOOP back each time.
        repeat(3) {
            shortLink()
            looper.idleFor(Duration.ofSeconds(4))
            assertNotNull("ordinary backoff reconnects", gatt)
        }
        shortLink() // the fourth gives up and parks one standing connect
        assertNotNull("the give-up parks a standing connect", gatt)

        repeat(2) {
            shortLink() // the parked connect drops too
            looper.idleFor(Duration.ofMillis(floor - 60_000L))
            assertNull("no attempt inside the floor", gatt)
            floorElapses()
            assertNotNull("a paused strap must be tried again once the floor has passed", gatt)
        }
    }
}
