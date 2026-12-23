package net.momirealms.craftengine.bedrock.geyser.entity.display.text;

import java.util.BitSet;

enum BedrockTextFont {
    UNSET, BITMAP, UNICODE;

    private static final BitSet BITMAP_CHARACTERS = new BitSet();

    static {
        String characters =
              "¡£§©ª«¬®°±²·º»¼½¿ÀÁÂÄÅÆÇÈÉÊËÍÑÓÔÕÖ×ØÚÜßàáâãäåæçè"
            + "éêëìíîïñòóôõö÷øùúûüÿğİıŒœŞşŴŵžƒȇΓΘΣΦΩαβδμπστ–—‘’"
            + "“”ⁿ™∅∈∙√∞∩≈≡≤≥⌠⌡─│┌┐└┘├┤┬┴┼═║╒╓╔╕╖╗╘╙╚╛╜╝╞╟╠╡╢╣╤"
            + "╥╦╧╨╩╪╫╬▀▄█▌▐░▒▓■"
            + "ÃÏÝýĄąĆćČčĎďĘęĚěĞĹĺĽľŁłŃńŇňŐőŔŕŘřŚśŠšŤťŮůŰűŹźŻżŽ"
            + "ΆΈΉΊΌΎΏΐΑΒΔΕΖΗΙΚΛΜΝΞΟΠΡΤΥΧΨΪΫάέήίΰγεζηθικλνξορςυ"
            + "φχψωϊϋόύώЁЄІЇАБВГДЕЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯабв"
            + "гдежзийклмнопрстуфхцчшщъыьэюяёєіїҐґ„…";
        BITMAP_CHARACTERS.set(' ', '~' + 1);
        for (int index = 0; index < characters.length(); index++) {
            BITMAP_CHARACTERS.set(characters.charAt(index));
        }
    }

    static BedrockTextFont of(int codepoint) {
        if (codepoint == ' ') {
            return UNSET;
        }
        return BITMAP_CHARACTERS.get(codepoint) ? BITMAP : UNICODE;
    }

    boolean breaksBefore(BedrockTextFont next) {
        return this != UNSET && next != UNSET && this != next;
    }

    BedrockTextFont include(BedrockTextFont next) {
        return this == UNSET || next == UNICODE ? next : this;
    }

    float shadowOffset() {
        return this == UNICODE ? 0.5f : 1f;
    }
}
