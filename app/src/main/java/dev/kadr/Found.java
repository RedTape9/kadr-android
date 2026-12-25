package dev.kadr;

import dev.kadr.sources.ServerKind;

/** A server that has made itself known in the network. */
record Found(ServerKind kind, String name, String address) {}
