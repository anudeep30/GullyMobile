package com.gully.mobile;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.CommandSender;

/** Small helpers for '&' colour-coded text (same codes the Skript used). */
final class Text {

    static final String OK = "&bɢᴜʟʟʏ ᴍᴏʙɪʟᴇ ";
    static final String ERR = "&cɢᴜʟʟʏ ᴍᴏʙɪʟᴇ ";

    private static final LegacyComponentSerializer AMP = LegacyComponentSerializer.legacyAmpersand();
    private static final LegacyComponentSerializer SECTION = LegacyComponentSerializer.legacySection();

    private Text() {
    }

    static Component of(String ampersandText) {
        return AMP.deserialize(ampersandText);
    }

    /** Item names / lore: non-italic, like Skript's coloured names. */
    static Component item(String ampersandText) {
        return AMP.deserialize(ampersandText).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    static String plain(Component component) {
        return component == null ? "" : PlainTextComponentSerializer.plainText().serialize(component);
    }

    static String legacy(Component component) {
        return component == null ? "" : SECTION.serialize(component);
    }

    static void send(CommandSender to, String ampersandText) {
        to.sendMessage(of(ampersandText));
    }
}
