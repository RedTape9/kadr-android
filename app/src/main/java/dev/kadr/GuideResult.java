package dev.kadr;

/** What an update of a programme guide has brought. */
record GuideResult(long guide, int channels, int programmes, int skipped) {}
