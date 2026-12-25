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
 * @param list id of one of the user's own groups, in whose order the entries come, or 0
 * @param recent only what was watched lately, starting with the last
 * @param shelf one of the lists of films and series
 * @param order only for films and series that are in no list of their own
 * @param groupsOf only for {@link IptvKind#GROUP}: what the groups contain
 */
record IptvFilter(
        IptvKind kind,
        long source,
        long group,
        String text,
        boolean favorites,
        boolean hidden,
        long list,
        boolean recent,
        IptvShelf shelf,
        IptvOrder order,
        Group.Kind groupsOf) {
    static IptvFilter of(IptvKind kind) {
        return new IptvFilter(kind, 0, 0, "", false, false, 0, false, IptvShelf.NONE, IptvOrder.PROVIDER, null);
    }

    static IptvFilter groups(Group.Kind of) {
        return new IptvFilter(IptvKind.GROUP, 0, 0, "", false, false, 0, false, IptvShelf.NONE, IptvOrder.PROVIDER, of);
    }

    IptvFilter in(long source) {
        return new IptvFilter(
                kind, source, group, text, favorites, hidden, list, recent, shelf, order, groupsOf);
    }

    IptvFilter group(long group) {
        return new IptvFilter(
                kind, source, group, text, favorites, hidden, list, recent, shelf, order, groupsOf);
    }

    IptvFilter search(String text) {
        return new IptvFilter(
                kind, source, group, text, favorites, hidden, list, recent, shelf, order, groupsOf);
    }

    IptvFilter onlyFavorites() {
        return new IptvFilter(kind, source, group, text, true, hidden, list, recent, shelf, order, groupsOf);
    }

    IptvFilter withHidden() {
        return withHidden(true);
    }

    IptvFilter withHidden(boolean hidden) {
        return new IptvFilter(
                kind, source, group, text, favorites, hidden, list, recent, shelf, order, groupsOf);
    }

    IptvFilter list(long list) {
        return new IptvFilter(
                kind, source, group, text, favorites, hidden, list, recent, shelf, order, groupsOf);
    }

    IptvFilter watched() {
        return new IptvFilter(kind, source, group, text, favorites, hidden, list, true, shelf, order, groupsOf);
    }

    IptvFilter shelf(IptvShelf shelf) {
        return new IptvFilter(
                kind, source, group, text, favorites, hidden, list, recent, shelf, order, groupsOf);
    }

    IptvFilter sorted(IptvOrder order) {
        return new IptvFilter(
                kind, source, group, text, favorites, hidden, list, recent, shelf, order, groupsOf);
    }
}
