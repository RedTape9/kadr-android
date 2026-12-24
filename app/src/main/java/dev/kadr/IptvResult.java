package dev.kadr;

/** What an update has brought. */
record IptvResult(long source, int channels, int movies, int series, int skipped) {}
