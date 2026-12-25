package dev.kadr.iptv;

import java.util.StringJoiner;
import java.util.regex.Pattern;

/** Words that make a channel, film or group unsuitable. Only whole words count. */
public final class LockWords {
    private final Pattern words;

    /**
     * @param list separated by commas
     */
    public LockWords(String list) {
        StringJoiner any = new StringJoiner("|");
        for (String word : list.split(",")) {
            String search = Names.search(word);
            if (!search.isEmpty()) any.add(Pattern.quote(search));
        }
        words =
                any.length() == 0
                        ? null
                        : Pattern.compile("(?<![\\p{L}\\p{N}])(?:" + any + ")(?![\\p{L}\\p{N}])");
    }

    public boolean empty() {
        return words == null;
    }

    /**
     * @param search a name after {@link Names#search}
     */
    public boolean in(String search) {
        return words != null && words.matcher(search).find();
    }
}
