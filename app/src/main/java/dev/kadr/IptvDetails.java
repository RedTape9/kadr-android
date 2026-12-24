package dev.kadr;

/**
 * @param year 0 if unknown
 * @param rating as the provider writes it, or empty
 * @param duration in milliseconds, or 0
 */
record IptvDetails(int year, String rating, String plot, long duration) {}
