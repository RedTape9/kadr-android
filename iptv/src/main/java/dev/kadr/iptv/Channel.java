package dev.kadr.iptv;

import java.util.List;

/**
 * @param key unique within the source and the same after an update, see {@link StableKeys}
 * @param groups keys of its {@link Group}s, the main one first; may be empty
 * @param logo web address, or empty
 * @param number the provider's channel number, or 0
 * @param guideId identifier in the programme guide, or empty
 * @param guideName name to look for in the programme guide if the identifier is unknown
 * @param shiftMinutes to be added to the times of the programme guide
 * @param catchup may be null
 * @param streams variants of the same channel, the preferred one first
 */
public record Channel(
        String key,
        String name,
        List<String> groups,
        String logo,
        int number,
        boolean radio,
        String guideId,
        String guideName,
        int shiftMinutes,
        Catchup catchup,
        List<Stream> streams) {}
