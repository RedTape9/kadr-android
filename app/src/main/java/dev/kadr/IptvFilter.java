package dev.kadr;

import dev.kadr.iptv.Group;

/**
 * Which entries to list. Combine freely, for example {@code
 * IptvFilter.of(IptvKind.CHANNEL).in(source).search("sport")}.
 *
 * @param source 0 for all sources
 * @param group id of a group, or 0 for all
 * @param text words that all have to occur in the name, or empty
 * @param favorites only favourites
 * @param hidden also entries the user has hidden, to be able to show them again
 * @param groupsOf only for {@link IptvKind#GROUP}: what the groups contain
 */
record IptvFilter(
        IptvKind kind,
        long source,
        long group,
        String text,
        boolean favorites,
        boolean hidden,
        Group.Kind groupsOf) {
    static IptvFilter of(IptvKind kind) {
        return new IptvFilter(kind, 0, 0, "", false, false, null);
    }

    static IptvFilter groups(Group.Kind of) {
        return new IptvFilter(IptvKind.GROUP, 0, 0, "", false, false, of);
    }

    IptvFilter in(long source) {
        return new IptvFilter(kind, source, group, text, favorites, hidden, groupsOf);
    }

    IptvFilter group(long group) {
        return new IptvFilter(kind, source, group, text, favorites, hidden, groupsOf);
    }

    IptvFilter search(String text) {
        return new IptvFilter(kind, source, group, text, favorites, hidden, groupsOf);
    }

    IptvFilter onlyFavorites() {
        return new IptvFilter(kind, source, group, text, true, hidden, groupsOf);
    }

    IptvFilter withHidden() {
        return new IptvFilter(kind, source, group, text, favorites, true, groupsOf);
    }
}
