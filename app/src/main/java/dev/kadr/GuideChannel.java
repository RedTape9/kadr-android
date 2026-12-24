package dev.kadr;

/**
 * A channel of a programme guide. Guide and key stay the same after an update.
 *
 * @param stored whether programmes are kept; assigning another channel requires an update first
 */
record GuideChannel(long guide, String key, String name, boolean stored) {}
