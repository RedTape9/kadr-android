package dev.kadr;

import dev.kadr.iptv.NameRules;

import java.util.*;

/** Preferences that apply to all TV sources. */
final class IptvPreferences {
    private IptvPreferences() {}

    private static final List<Integer> LINES = List.of(0, 576, 720, 1080, 2160);

    /** Most lines of the picture, or 0 for the best quality. */
    static final Setting.Choice<Integer> LIMIT = Setting.choice("iptv.limit", LINES, 0);

    /** The same for connections that may cost money. */
    static final Setting.Choice<Integer> LIMIT_METERED =
            Setting.choice("iptv.limit.metered", LINES, 0);

    /** In milliseconds, or 0 to leave it to the engine. */
    static final Setting.Choice<Integer> BUFFER =
            Setting.choice("iptv.buffer", List.of(0, 500, 1000, 2000, 5000, 10_000), 0);

    /** Whether live TV starts with the channel seen last. */
    static final Setting<Boolean> RESUME = Setting.toggle("iptv.resume", false);

    /** Whether the whole app starts with it. */
    static final Setting<Boolean> START = Setting.toggle("iptv.start", false);

    /** Whether the app opens with it when the device starts, as far as Android allows that. */
    static final Setting<Boolean> BOOT = Setting.toggle("iptv.boot", false);

    /** Minutes to add around programmes from the archive. */
    static final Setting.Range BEFORE = Setting.range("iptv.replay.before", 0, 30, 5, 0);

    static final Setting.Range AFTER = Setting.range("iptv.replay.after", 0, 60, 5, 0);

    /** Minutes between a reminder and the start of the programme. */
    static final Setting.Choice<Integer> LEAD =
            Setting.choice("iptv.remind.lead", List.of(0, 2, 5, 10, 15, 30, 60), 5);

    /** Whether the player changes to the channel at the start. */
    static final Setting<Boolean> SWITCH = Setting.toggle("iptv.remind.switch", false);

    /** Minutes to record around a programme, because hardly any starts on time. */
    static final Setting.Choice<Integer> RECORD_BEFORE =
            Setting.choice("iptv.record.before", List.of(0, 1, 2, 5, 10, 15, 30), 2);

    static final Setting.Choice<Integer> RECORD_AFTER =
            Setting.choice("iptv.record.after", List.of(0, 5, 10, 15, 30, 45, 60, 90), 10);

    /** Address of a folder chosen by the user, or empty for that of the app. */
    static final Setting<String> RECORD_FOLDER = Setting.text("iptv.record.folder", "", 4000);

    static final Setting.Choice<IptvOrder> ORDER =
            Setting.choice("iptv.films.order", List.of(IptvOrder.values()), IptvOrder.PROVIDER);

    /** Whether an episode is followed by the next one. */
    static final Setting<Boolean> NEXT = Setting.toggle("iptv.films.next", true);

    static final Setting<Boolean> PREFIX = Setting.toggle("iptv.names.prefix", false);
    static final Setting<Boolean> QUALITY = Setting.toggle("iptv.names.quality", false);
    static final Setting<Boolean> BRACKETS = Setting.toggle("iptv.names.brackets", false);

    /** Further texts to remove from names, separated by commas. */
    static final Setting<String> WORDS = Setting.text("iptv.names.words", "", 500);

    static NameRules rules(Settings settings) {
        return new NameRules(
                settings.get(PREFIX),
                settings.get(QUALITY),
                settings.get(BRACKETS),
                Arrays.asList(settings.get(WORDS).split(",")));
    }
}
