package app.ultron.assistant.core.hub

import app.ultron.assistant.core.action.LocalizedText
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Switcher devices on the home Wi-Fi, without internet and without an account. Switcher has no public
 * documentation: the messages follow the open library aioswitcher by Tomer Figenblat (Apache 2.0).
 */
@Singleton
class Switcher @Inject constructor(private val net: HomeNet, private val store: HubStore) : HubRoute {
    override val source = HubSource.SWITCHER
    private var last = mapOf<String, Pair<Seen, Long>>()

    override fun connected() = store.now.switcher

    override suspend fun devices(): List<HubDevice> {
        val heard = net.listen(PORTS, 6_000).mapNotNull { read(it.bytes, it.from) }
        val now = System.currentTimeMillis()
        last = last + heard.associate { it.id to (it to now) }
        return last.values.map { (seen, time) -> seen.device(reachable = now - time < 60_000) }
    }

    override suspend fun run(device: HubDevice, order: Order) {
        val seen = last[device.address]?.first ?: throw HubException(HubProblem.UNREACHABLE)
        val time = little((System.currentTimeMillis() / 1000).toInt())
        val first = if (seen.model.second) loginNew(time, seen.id) else loginOld(time, seen.key)
        var step = 0
        net.talk(seen.host, if (seen.model.second) 10_000 else 9_957, signed(first)) { answer ->
            if (step++ > 0) return@talk null
            val session = answer.hex().padEnd(24, '0').substring(16, 24)
            signed(
                when (order.feature) {
                    // "on:30" turns it on for 30 minutes.
                    Feature.POWER -> power(session, time, seen.id, order.value != "off", order.value.substringAfter(':', "0").toInt())
                    Feature.POSITION -> position(session, time, seen.id, order.value.toDouble().toInt())
                    Feature.OPEN -> when (order.value) { "open" -> position(session, time, seen.id, 100); "close" -> position(session, time, seen.id, 0); else -> stop(session, time, seen.id) }
                    else -> throw HubException(HubProblem.UNSUPPORTED)
                },
            )
        }
    }

    /** [second] is the newer kind of message. [token] devices need a personal token from Switcher's website. */
    internal enum class Model(val code: String, val kind: DeviceKind, val second: Boolean, val token: Boolean = false) {
        MINI("030f", DeviceKind.BOILER, false), PLUG("01a8", DeviceKind.PLUG, false), TOUCH("030b", DeviceKind.BOILER, false),
        V2_ESP("01a7", DeviceKind.BOILER, false), V2_QCA("01a1", DeviceKind.BOILER, false), V4("0317", DeviceKind.BOILER, false),
        BREEZE("0e01", DeviceKind.CLIMATE, true), RUNNER("0c01", DeviceKind.COVER, true), RUNNER_MINI("0c02", DeviceKind.COVER, true),
        S11("0f01", DeviceKind.COVER, true, true), S12("0f02", DeviceKind.COVER, true, true), SL01("0f04", DeviceKind.LIGHT, true, true), SL01_MINI("0f07", DeviceKind.LIGHT, true, true),
        SL02("0f05", DeviceKind.LIGHT, true, true), SL02_MINI("0f08", DeviceKind.LIGHT, true, true), SL03("0f06", DeviceKind.LIGHT, true, true), HEATER("031f", DeviceKind.BOILER, true, true),
    }

    internal data class Seen(
        val model: Model, val id: String, val key: String, val host: String, val name: String, val on: Boolean?, val watts: Int?, val left: Int?, val position: Int?, val temperature: Double?, val target: Int?,
    ) {
        fun device(reachable: Boolean): HubDevice {
            val controls = if (model.token || model == Model.BREEZE) emptySet() else if (model.kind == DeviceKind.COVER) setOf(Feature.OPEN, Feature.POSITION) else setOf(Feature.POWER)
            return HubDevice(
                HubSource.SWITCHER, id, name, model.kind, on = on.takeIf { reachable },
                status = if (!reachable) LocalizedText("לא זמין", "Unavailable") else position?.let { LocalizedText("פתוח $it%", "$it% open") } ?: onOff(on),
                features = if (reachable) controls else emptySet(), values = position?.let { mapOf(Feature.POSITION to it.toString()) }.orEmpty(), reachable = reachable,
                facts = listOfNotNull(
                    watts?.let { watts(it.toDouble()) }, left?.takeIf { it > 0 && on == true }?.let { LocalizedText("עוד ${(it + 59) / 60} דקות", "${(it + 59) / 60} more minutes") },
                    temperature?.let { LocalizedText("עכשיו $it°", "Now $it°") }, target?.let { LocalizedText("יעד $it°", "Target $it°") },
                ),
                limit = when {
                    model.token -> LocalizedText("המכשיר הזה דורש טוקן אישי מסוויצ'ר. אפשר לחבר אותו דרך Home Assistant או להשתמש באפליקציה של סוויצ'ר.", "This model needs a personal token from Switcher. Connect it through Home Assistant or use the Switcher app.")
                    model == Model.BREEZE -> LocalizedText("כאן רואים רק את המצב. לשליטה במזגן: Home Assistant או האפליקציה של סוויצ'ר.", "Only the status is shown here. To control it, use Home Assistant or the Switcher app.")
                    else -> null
                },
            )
        }
    }

    internal companion object {
        val PORTS = listOf(20_002, 10_002, 20_003, 10_003)
        private val SIZES = setOf(165, 168, 159, 203, 207, 171)
        private const val END = "00000000000000000000f0fe"
        private val ZEROS = "0".repeat(72)

        fun read(message: ByteArray, host: String): Seen? {
            if (message.size !in SIZES || message[0] != 0xfe.toByte() || message[1] != 0xf0.toByte()) return null
            fun byte(i: Int) = message[i].toInt() and 0xff
            fun number(i: Int, size: Int) = (0 until size).sumOf { byte(i + it) shl (8 * it) }
            val model = Model.entries.find { it.code == message.copyOfRange(74, 76).hex() } ?: return null
            val name = String(message, 42, 32).trimEnd('\u0000')
            val old = !model.second
            return Seen(
                model, message.copyOfRange(18, 21).hex(), "%02x".format(byte(40)), host, name,
                on = when { old -> byte(133) == 1; model == Model.BREEZE -> byte(137) == 1; model == Model.HEATER -> byte(135) == 1; else -> null },
                watts = if (old) number(135, 2) else null, left = if (old && model != Model.PLUG) number(147, 4) else null,
                position = if (model == Model.RUNNER || model == Model.RUNNER_MINI) number(135, 2).coerceIn(0, 100) else null,
                temperature = if (model == Model.BREEZE) number(135, 2) / 10.0 else null, target = if (model == Model.BREEZE) byte(139) else null,
            )
        }

        fun loginOld(time: String, key: String) = "fef052000232a10000000000340001000000000000000000$time$END$key${ZEROS}00"
        fun loginNew(time: String, id: String) = "fef030000305a60000000000ff0301000000000000000000$time$END${id}00"
        fun power(session: String, time: String, id: String, on: Boolean, minutes: Int) =
            "fef05d0002320102${session}340001000000000000000000$time$END$id${ZEROS}000106000${if (on) 1 else 0}00${little(minutes * 60)}"
        fun position(session: String, time: String, id: String, percent: Int) =
            "fef0580003050102${session}290401000000000000000000$time$END$id${ZEROS}37010100%02x".format(percent.coerceIn(0, 100))
        fun stop(session: String, time: String, id: String) = "fef0590003050102${session}232301000000000000000000$time$END$id${ZEROS}370202000000"

        fun little(value: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array().hex()
        fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
        private fun bytes(hex: String) = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

        /** Writes the length, then two checksums. */
        fun signed(packet: String): ByteArray {
            val size = packet.length / 2 + 4
            val body = bytes("fef0" + "%02x%02x".format(size and 0xff, size shr 8) + packet.drop(8))
            val first = checksum(body)
            val ends = byteArrayOf(first.toByte(), (first shr 8).toByte())
            val second = checksum(ends + ByteArray(32) { 0x30 })
            return body + ends + byteArrayOf(second.toByte(), (second shr 8).toByte())
        }

        private fun checksum(data: ByteArray): Int {
            var crc = 0x1021
            for (one in data) {
                crc = crc xor ((one.toInt() and 0xff) shl 8)
                repeat(8) { crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1 }
                crc = crc and 0xffff
            }
            return crc
        }
    }
}
