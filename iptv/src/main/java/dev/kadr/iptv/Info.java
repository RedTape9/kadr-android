package dev.kadr.iptv;

import java.util.List;

/**
 * What a provider tells about one film or series.
 *
 * @param details null if there are none
 * @param episodes empty for films
 */
public record Info(Details details, List<Episode> episodes) {}
