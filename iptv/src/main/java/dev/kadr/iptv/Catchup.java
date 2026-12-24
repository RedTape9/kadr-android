package dev.kadr.iptv;

/**
 * How to reach past programmes, as the provider describes it.
 *
 * @param mode lower case, such as default, append, shift, flussonic or xc
 * @param source address template, or empty
 * @param days how far back recordings reach, or 0 if unknown
 */
public record Catchup(String mode, String source, int days) {}
