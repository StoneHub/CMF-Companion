package dev.cmfopen.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ButtonFunctionTest {
    @Test fun setPayloadUsesSceneOffsetsAndLittleEndian() {
        val p = Payloads.buttonFunctionsSet(listOf(
            Payloads.ButtonFunction(Payloads.Button.SHAKE, Payloads.Scene.NORMAL, Payloads.Action.START_SPORT, param = 0x0102),
            Payloads.ButtonFunction(Payloads.Button.SHAKE, Payloads.Scene.CAMERA, Payloads.Action.TAKE_PHOTO),
        ))
        assertEquals("01" + "3400050002010000" + "3404010000000000", Bytes.hex(p))
    }

    @Test fun getPayloadNamesTheButton() = assertEquals("0012", Bytes.hex(Payloads.buttonFunctionsGet(Payloads.Button.CROWN)))

    @Test fun parsesGetReplyAndIgnoresShortAck() {
        val reply = Bytes.fromHex("01" + "1200010000000000" + "1202010000000000")
        assertEquals(
            listOf(
                Payloads.ButtonFunction(Payloads.Button.CROWN, Payloads.Scene.NORMAL, Payloads.Action.AI_RECORDING),
                Payloads.ButtonFunction(Payloads.Button.CROWN, Payloads.Scene.MUSIC, Payloads.Action.PLAY_PAUSE),
            ),
            Payloads.parseButtonFunctions(reply),
        )
        assertEquals(emptyList(), Payloads.parseButtonFunctions(byteArrayOf(1)))
    }

    @Test fun rejectsActionFromAnotherScene() {
        assertFailsWith<IllegalArgumentException> {
            Payloads.buttonFunctionsSet(listOf(Payloads.ButtonFunction(Payloads.Button.CROWN, Payloads.Scene.MUSIC, Payloads.Action.STOPWATCH)))
        }
    }
}
